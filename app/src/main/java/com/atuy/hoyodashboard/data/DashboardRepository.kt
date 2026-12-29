package com.atuy.hoyodashboard.data

import android.content.Context
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.api.ApiAccount
import com.atuy.hoyodashboard.api.ApiRegion
import com.atuy.hoyodashboard.api.DashboardEvent
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.GachaClient
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.HoYoClient
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.api.UpstreamActions
import com.atuy.hoyodashboard.api.UpstreamApiClient
import com.atuy.hoyodashboard.api.japaneseApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class DashboardState(
    val linked: Boolean = false,
    val items: List<DashboardItem> = emptyList(),
    val isRefreshing: Boolean = false,
    val isInitialLoad: Boolean = false,
    val lastUpdatedEpochMs: Long? = null,
    val error: String? = null,
    val checkInMessage: String? = null,
    val isCheckingIn: Boolean = false
)

object DashboardRepository {
    @Volatile
    private var appContextRef: Context? = null

    private val cookieUpdater: (String) -> Unit = { updated ->
        appContextRef?.let { SecureCookieStore.save(it, updated) }
    }

    val hoyoClient: HoYoClient = HoYoClient(onCookieUpdate = cookieUpdater)
    val upstreamClient: UpstreamApiClient = UpstreamApiClient(onCookieUpdate = cookieUpdater)
    val upstreamActions: UpstreamActions = UpstreamActions(api = upstreamClient)
    val gachaClient: GachaClient = GachaClient(upstreamClient = upstreamClient)

    private val refreshMutex = Mutex()
    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    @Volatile
    private var widgetNotifier: ((Context) -> Unit)? = null

    fun registerWidgetNotifier(notifier: (Context) -> Unit) {
        widgetNotifier = notifier
    }

    fun hydrate(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        val linked = SecureCookieStore.isLinked(appContext)
        if (!linked) {
            _state.value = DashboardState(linked = false)
            return
        }
        if (_state.value.items.isNotEmpty() && _state.value.linked) return
        val cached = DashboardCache.read(appContext)
        _state.value = DashboardState(
            linked = true,
            items = cached?.items.orEmpty(),
            lastUpdatedEpochMs = cached?.updatedAtEpochMs?.takeIf { it > 0L },
            isInitialLoad = cached == null || cached.items.isEmpty()
        )
    }

    suspend fun refresh(context: Context, force: Boolean = true): List<DashboardItem> {
        val appContext = context.applicationContext
        appContextRef = appContext
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(appContext) }
        if (cookie.isNullOrBlank()) {
            _state.value = DashboardState(linked = false)
            widgetNotifier?.invoke(appContext)
            return emptyList()
        }

        if (!refreshMutex.tryLock()) {
            refreshMutex.lock()
            refreshMutex.unlock()
            return _state.value.items
        }
        try {
            if (_state.value.items.isEmpty()) {
                val cached = withContext(Dispatchers.IO) { DashboardCache.read(appContext) }
                if (cached != null && cached.items.isNotEmpty()) {
                    _state.update {
                        it.copy(
                            linked = true,
                            items = cached.items,
                            lastUpdatedEpochMs = cached.updatedAtEpochMs.takeIf { ts -> ts > 0L }
                        )
                    }
                }
            }

            val currentItems = _state.value.items
            val cachedRoles = currentItems.map { it.role }
            val byKey = linkedMapOf<Triple<Game, String, ApiRegion>, DashboardItem>()
            currentItems.forEach {
                byKey[Triple(it.role.game, it.role.uid, it.role.region)] = it.copy(isRefreshing = true)
            }

            _state.update {
                it.copy(
                    linked = true,
                    items = sortItems(byKey.values),
                    isRefreshing = true,
                    isInitialLoad = currentItems.isEmpty(),
                    error = null
                )
            }

            hoyoClient.dashboardStream(cookie, cachedRoles).collect { event ->
                when (event) {
                    is DashboardEvent.RolesSynced -> {
                        if (event.roles.isEmpty() && byKey.isNotEmpty()) {
                            return@collect
                        }
                        val syncedMap = linkedMapOf<Triple<Game, String, ApiRegion>, DashboardItem>()
                        event.roles.forEach { role ->
                            val key = Triple(role.game, role.uid, role.region)
                            val existing = byKey[key]
                            syncedMap[key] = existing?.copy(role = role)
                                ?: DashboardItem(role = role, note = null, error = null, isRefreshing = true)
                        }
                        byKey.clear()
                        byKey.putAll(syncedMap)
                        _state.update {
                            it.copy(
                                items = sortItems(byKey.values),
                                isInitialLoad = false
                            )
                        }
                    }
                    is DashboardEvent.ItemUpdated -> {
                        val key = Triple(event.item.role.game, event.item.role.uid, event.item.role.region)
                        val previous = byKey[key]
                        val merged = if (event.item.note == null && previous?.note != null) {
                            event.item.copy(note = previous.note, isRefreshing = false)
                        } else {
                            event.item.copy(isRefreshing = false)
                        }
                        byKey[key] = merged
                        val now = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                items = sortItems(byKey.values),
                                lastUpdatedEpochMs = now,
                                isInitialLoad = false
                            )
                        }
                    }
                }
            }

            val finalItems = sortItems(byKey.values.map { it.copy(isRefreshing = false) })
            val anySucceeded = finalItems.any { it.error == null && it.note != null }
            val finishedAt = if (anySucceeded || _state.value.lastUpdatedEpochMs == null) {
                System.currentTimeMillis()
            } else {
                _state.value.lastUpdatedEpochMs ?: System.currentTimeMillis()
            }
            if (finalItems.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    DashboardCache.save(appContext, finalItems, finishedAt)
                }
            }
            _state.update {
                it.copy(
                    items = finalItems,
                    isRefreshing = false,
                    isInitialLoad = false,
                    lastUpdatedEpochMs = finishedAt,
                    error = null
                )
            }
            widgetNotifier?.invoke(appContext)
            return finalItems
        } catch (ce: CancellationException) {
            throw ce
        } catch (exception: Exception) {
            _state.update {
                it.copy(
                    items = it.items.map { item -> item.copy(isRefreshing = false) },
                    isRefreshing = false,
                    isInitialLoad = false,
                    error = japaneseApiError(exception)
                )
            }
            return _state.value.items
        } finally {
            refreshMutex.unlock()
        }
    }

    suspend fun claimDailyCheckIn(context: Context, roles: List<Role>): String {
        val appContext = context.applicationContext
        appContextRef = appContext
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(appContext) }
            ?: return "HoYoLABにログインしてください"
        _state.update { it.copy(isCheckingIn = true, checkInMessage = null) }
        return try {
            val uniqueGames = roles.distinctBy { it.game to it.region }
            val results = coroutineScope {
                uniqueGames.map { role ->
                    async {
                        val label = role.game.shortLabel
                        try {
                            val res = upstreamActions.claimDailyReward(cookie, ApiAccount.from(role))
                            val gt = res.optString("gt")
                            if (gt.isNotBlank() || res.optInt("is_risk", 0) == 1) {
                                "$label: 認証が必要"
                            } else {
                                "$label: 受取完了"
                            }
                        } catch (e: Exception) {
                            val msg = e.message.orEmpty()
                            when {
                                msg.contains("-5003") -> "$label: 受取済"
                                else -> "$label: 失敗"
                            }
                        }
                    }
                }.awaitAll()
            }
            val summary = results.joinToString(" / ")
            _state.update { it.copy(isCheckingIn = false, checkInMessage = summary) }
            summary
        } finally {
            _state.update { it.copy(isCheckingIn = false) }
        }
    }

    fun clearCheckInMessage() {
        _state.update { it.copy(checkInMessage = null) }
    }

    suspend fun unlink(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            SecureCookieStore.clear(appContext)
            DashboardCache.clear(appContext)
        }
        gachaClient.clearCache()
        _state.value = DashboardState(linked = false)
        widgetNotifier?.invoke(appContext)
    }

    private fun sortItems(items: Collection<DashboardItem>): List<DashboardItem> =
        items.sortedWith(compareBy<DashboardItem> { it.role.game.ordinal }.thenByDescending { it.role.level })
}
