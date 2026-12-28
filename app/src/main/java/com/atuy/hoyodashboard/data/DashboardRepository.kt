package com.atuy.hoyodashboard.data

import android.content.Context
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.api.ApiAccount
import com.atuy.hoyodashboard.api.DashboardEvent
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.GachaClient
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.HoYoClient
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.api.UpstreamActions
import com.atuy.hoyodashboard.api.UpstreamApiClient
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
    val hoyoClient: HoYoClient = HoYoClient()
    val upstreamClient: UpstreamApiClient = UpstreamApiClient()
    val upstreamActions: UpstreamActions = UpstreamActions()
    val gachaClient: GachaClient = GachaClient(upstreamClient = upstreamClient)

    private val refreshMutex = Mutex()
    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    @Volatile
    private var widgetNotifier: ((Context) -> Unit)? = null

    fun registerWidgetNotifier(notifier: (Context) -> Unit) {
        widgetNotifier = notifier
    }

    /**
     * Immediately hydrates state from disk cache so the UI renders in <50ms.
     */
    fun hydrate(context: Context) {
        val appContext = context.applicationContext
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
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(appContext) }
        if (cookie.isNullOrBlank()) {
            _state.value = DashboardState(linked = false)
            widgetNotifier?.invoke(appContext)
            return emptyList()
        }

        if (!refreshMutex.tryLock()) {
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
            val byKey = linkedMapOf<Pair<Game, String>, DashboardItem>()
            currentItems.forEach { byKey[it.role.game to it.role.uid] = it.copy(isRefreshing = true) }

            _state.update {
                it.copy(
                    linked = true,
                    items = byKey.values.toList(),
                    isRefreshing = true,
                    isInitialLoad = currentItems.isEmpty(),
                    error = null
                )
            }

            hoyoClient.dashboardStream(cookie, cachedRoles).collect { event ->
                when (event) {
                    is DashboardEvent.RolesSynced -> {
                        val syncedMap = linkedMapOf<Pair<Game, String>, DashboardItem>()
                        event.roles.forEach { role ->
                            val key = role.game to role.uid
                            val existing = byKey[key]
                            syncedMap[key] = existing?.copy(role = role)
                                ?: DashboardItem(role = role, note = null, error = null, isRefreshing = true)
                        }
                        byKey.clear()
                        byKey.putAll(syncedMap)
                        _state.update {
                            it.copy(
                                items = byKey.values.toList(),
                                isInitialLoad = false
                            )
                        }
                    }
                    is DashboardEvent.ItemUpdated -> {
                        val key = event.item.role.game to event.item.role.uid
                        val previous = byKey[key]
                        // Preserve last known note if transient network error occurs on a single game
                        val merged = if (event.item.note == null && previous?.note != null) {
                            event.item.copy(note = previous.note, isRefreshing = false)
                        } else {
                            event.item.copy(isRefreshing = false)
                        }
                        byKey[key] = merged
                        val updatedList = byKey.values.toList()
                        val now = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                items = updatedList,
                                lastUpdatedEpochMs = now,
                                isInitialLoad = false
                            )
                        }
                    }
                }
            }

            val finalItems = byKey.values.map { it.copy(isRefreshing = false) }
            val finishedAt = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                DashboardCache.save(appContext, finalItems, finishedAt)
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
                    error = exception.message ?: "取得失敗"
                )
            }
            return _state.value.items
        } finally {
            refreshMutex.unlock()
        }
    }

    suspend fun claimDailyCheckIn(context: Context, roles: List<Role>): String {
        val appContext = context.applicationContext
        val cookie = withContext(Dispatchers.IO) { SecureCookieStore.read(appContext) }
            ?: return "HoYoLABにログインしてください"
        _state.update { it.copy(isCheckingIn = true, checkInMessage = null) }
        return try {
            val uniqueGames = roles.distinctBy { it.game }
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
        upstreamClient.clearCache()
        gachaClient.clearCache()
        _state.value = DashboardState(linked = false)
        widgetNotifier?.invoke(appContext)
    }
}
