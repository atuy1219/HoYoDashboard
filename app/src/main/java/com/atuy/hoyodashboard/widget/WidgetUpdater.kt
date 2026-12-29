package com.atuy.hoyodashboard.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import com.atuy.hoyodashboard.MainActivity
import com.atuy.hoyodashboard.R
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.data.DashboardCache
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.ui.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

enum class WidgetSyncStatus {
    IDLE,
    SYNCING,
    ERROR
}

object WidgetUpdater {
    const val ACTION_REFRESH_WIDGETS = "com.atuy.hoyodashboard.action.REFRESH_WIDGETS"
    const val EXTRA_GAME = "extra_game"
    const val EXTRA_UID = "extra_uid"

    private const val PREF_NAME = "hoyo_widget_prefs"
    private const val KEY_GAME_PREFIX = "single_game_"
    private const val BROADCAST_REFRESH_TIMEOUT_MS = 20_000L

    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshInFlight = AtomicBoolean(false)

    fun saveGameForWidget(context: Context, appWidgetId: Int, game: Game) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GAME_PREFIX + appWidgetId, game.name)
            .apply()
    }

    fun getGameForWidget(context: Context, appWidgetId: Int): Game {
        val raw = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GAME_PREFIX + appWidgetId, null)
        return raw?.let { runCatching { Game.valueOf(it) }.getOrNull() } ?: Game.GENSHIN
    }

    fun deleteWidgetConfig(context: Context, appWidgetId: Int) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_GAME_PREFIX + appWidgetId)
            .apply()
    }

    fun hasAnyWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        val allIds = manager.getAppWidgetIds(ComponentName(context, HoYoAllGamesWidgetProvider::class.java))
        val singleIds = manager.getAppWidgetIds(ComponentName(context, HoYoSingleGameWidgetProvider::class.java))
        return allIds.isNotEmpty() || singleIds.isNotEmpty()
    }

    fun canPinWidget(context: Context): Boolean {
        return AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
    }

    fun requestPinAllGamesWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, HoYoAllGamesWidgetProvider::class.java)
        return manager.requestPinAppWidget(provider, null, null)
    }

    fun requestPinSingleGameWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, HoYoSingleGameWidgetProvider::class.java)
        return manager.requestPinAppWidget(provider, null, null)
    }

    /**
     * Handles a user tap on a widget's refresh button immediately inside the broadcast's
     * goAsync() window instead of deferring to WorkManager/JobScheduler, which Android
     * frequently delays or quota-throttles while the app is in the background.
     */
    fun refreshFromBroadcast(context: Context, pendingResult: BroadcastReceiver.PendingResult) {
        val appContext = context.applicationContext
        if (!refreshInFlight.compareAndSet(false, true)) {
            updateAll(appContext, status = WidgetSyncStatus.SYNCING)
            pendingResult.finish()
            return
        }

        updateAll(appContext, status = WidgetSyncStatus.SYNCING)
        widgetScope.launch {
            var finalStatus = WidgetSyncStatus.IDLE
            try {
                if (SecureCookieStore.isLinked(appContext)) {
                    val items = withTimeout(BROADCAST_REFRESH_TIMEOUT_MS) {
                        DashboardRepository.refresh(appContext, force = true)
                    }
                    val allFailed = items.isNotEmpty() && items.all { it.error != null }
                    if (allFailed || DashboardRepository.state.value.error != null) {
                        finalStatus = WidgetSyncStatus.ERROR
                    }
                }
            } catch (_: Exception) {
                finalStatus = WidgetSyncStatus.ERROR
            } finally {
                refreshInFlight.set(false)
                updateAll(appContext, status = finalStatus)
                pendingResult.finish()
            }
        }
    }

    fun updateAll(
        context: Context,
        syncing: Boolean = false,
        status: WidgetSyncStatus = if (syncing) WidgetSyncStatus.SYNCING else WidgetSyncStatus.IDLE
    ) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)

        val allIds = manager.getAppWidgetIds(ComponentName(appContext, HoYoAllGamesWidgetProvider::class.java))
        if (allIds.isNotEmpty()) {
            updateAllGamesWidgets(appContext, manager, allIds, status = status)
        }

        val singleIds = manager.getAppWidgetIds(ComponentName(appContext, HoYoSingleGameWidgetProvider::class.java))
        if (singleIds.isNotEmpty()) {
            updateSingleGameWidgets(appContext, manager, singleIds, status = status)
        }
    }

    fun updateAllGamesWidgets(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray,
        syncing: Boolean = false,
        status: WidgetSyncStatus = if (syncing) WidgetSyncStatus.SYNCING else WidgetSyncStatus.IDLE
    ) {
        val nowMs = System.currentTimeMillis()
        val linked = SecureCookieStore.isLinked(context)
        val cached = if (linked) DashboardCache.read(context) else null
        val items = cached?.items?.map { it.estimatedAt(nowMs) }.orEmpty()

        val slotIds = listOf(
            SlotIds(R.id.slot_1, R.id.slot_1_game, R.id.slot_1_daily, R.id.slot_1_eta, R.id.slot_1_value, R.id.slot_1_progress),
            SlotIds(R.id.slot_2, R.id.slot_2_game, R.id.slot_2_daily, R.id.slot_2_eta, R.id.slot_2_value, R.id.slot_2_progress),
            SlotIds(R.id.slot_3, R.id.slot_3_game, R.id.slot_3_daily, R.id.slot_3_eta, R.id.slot_3_value, R.id.slot_3_progress)
        )

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_all_games)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context, widgetId * 10, null, null))
            views.setOnClickPendingIntent(
                R.id.widget_refresh_btn,
                refreshPendingIntent(context, HoYoAllGamesWidgetProvider::class.java, widgetId)
            )
            views.setTextViewText(
                R.id.widget_updated,
                when (status) {
                    WidgetSyncStatus.SYNCING -> "同期中..."
                    WidgetSyncStatus.ERROR -> "更新失敗"
                    WidgetSyncStatus.IDLE -> TimeFormatters.formatShortClock(cached?.updatedAtEpochMs)
                }
            )
            views.setThemedTextColor(
                context,
                R.id.widget_updated,
                when (status) {
                    WidgetSyncStatus.SYNCING -> R.color.widget_primary
                    WidgetSyncStatus.ERROR -> R.color.widget_error
                    WidgetSyncStatus.IDLE -> R.color.widget_on_surface_variant
                }
            )

            if (!linked || items.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty_text, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_empty_text,
                    if (!linked) "タップしてHoYoLABにログイン"
                    else if (status == WidgetSyncStatus.SYNCING) "データを取得中..."
                    else "タップしてデータを更新"
                )
                slotIds.forEach { views.setViewVisibility(it.container, View.GONE) }
            } else {
                views.setViewVisibility(R.id.widget_empty_text, View.GONE)
                slotIds.forEachIndexed { index, slot ->
                    val item = items.getOrNull(index)
                    if (item == null) {
                        views.setViewVisibility(slot.container, View.GONE)
                    } else {
                        views.setViewVisibility(slot.container, View.VISIBLE)
                        bindSlot(context, views, slot, item, nowMs, widgetId * 10 + index + 1)
                    }
                }
            }
            manager.updateAppWidget(widgetId, views)
        }
    }

    fun updateSingleGameWidgets(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray,
        syncing: Boolean = false,
        status: WidgetSyncStatus = if (syncing) WidgetSyncStatus.SYNCING else WidgetSyncStatus.IDLE
    ) {
        val nowMs = System.currentTimeMillis()
        val linked = SecureCookieStore.isLinked(context)
        val cached = if (linked) DashboardCache.read(context) else null
        val items = cached?.items?.map { it.estimatedAt(nowMs) }.orEmpty()

        appWidgetIds.forEach { widgetId ->
            val targetGame = getGameForWidget(context, widgetId)
            val item = items.firstOrNull { it.role.game == targetGame }
            val views = RemoteViews(context.packageName, R.layout.widget_single_game)

            views.setOnClickPendingIntent(
                R.id.single_widget_root,
                openAppPendingIntent(context, 10000 + widgetId, targetGame, item?.role?.uid)
            )
            views.setOnClickPendingIntent(
                R.id.single_refresh_btn,
                refreshPendingIntent(context, HoYoSingleGameWidgetProvider::class.java, 20000 + widgetId)
            )
            views.setTextViewText(R.id.single_game_title, targetGame.label)
            views.setThemedTextColor(context, R.id.single_game_title, gameAccentColorRes(targetGame))
            views.setTextViewText(R.id.single_resource_label, targetGame.resource)
            views.setTextViewText(
                R.id.single_footer_right,
                when (status) {
                    WidgetSyncStatus.SYNCING -> "同期中"
                    WidgetSyncStatus.ERROR -> "失敗"
                    WidgetSyncStatus.IDLE -> TimeFormatters.formatShortClock(cached?.updatedAtEpochMs)
                }
            )
            views.setThemedTextColor(
                context,
                R.id.single_footer_right,
                when (status) {
                    WidgetSyncStatus.SYNCING -> R.color.widget_primary
                    WidgetSyncStatus.ERROR -> R.color.widget_error
                    WidgetSyncStatus.IDLE -> R.color.widget_on_surface_variant
                }
            )

            val note = item?.note
            if (!linked) {
                views.setTextViewText(R.id.single_value_current, "--")
                views.setThemedTextColor(context, R.id.single_value_current, R.color.widget_on_surface)
                views.setTextViewText(R.id.single_value_max, "")
                views.setProgressBar(R.id.single_progress, 100, 0, false)
                views.setTextViewText(R.id.single_eta, "タップしてログイン")
                views.setThemedTextColor(context, R.id.single_eta, R.color.widget_on_surface_variant)
                views.setTextViewText(R.id.single_footer_left, "未連携")
                views.setThemedTextColor(context, R.id.single_footer_left, R.color.widget_on_surface_variant)
            } else if (note == null) {
                views.setTextViewText(R.id.single_value_current, "--")
                views.setThemedTextColor(context, R.id.single_value_current, R.color.widget_on_surface)
                views.setTextViewText(R.id.single_value_max, "")
                views.setProgressBar(R.id.single_progress, 100, 0, false)
                views.setTextViewText(R.id.single_eta, item?.error ?: "データ未取得")
                views.setThemedTextColor(context, R.id.single_eta, R.color.widget_on_surface_variant)
                views.setTextViewText(R.id.single_footer_left, "タップして更新")
                views.setThemedTextColor(context, R.id.single_footer_left, R.color.widget_on_surface_variant)
            } else {
                val isFull = note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
                val isNear = !isFull && note.resource.fraction >= 0.85f
                views.setTextViewText(R.id.single_value_current, note.resource.current.toString())
                views.setThemedTextColor(
                    context,
                    R.id.single_value_current,
                    when {
                        isFull -> R.color.widget_error
                        isNear -> R.color.widget_tertiary
                        else -> R.color.widget_on_surface
                    }
                )
                views.setTextViewText(R.id.single_value_max, "/ ${note.resource.maximum}")
                views.setProgressBar(R.id.single_progress, 100, (note.resource.fraction * 100f).roundToInt(), false)

                val remaining = note.secondsUntilFull
                val etaText = when {
                    isFull || (remaining != null && remaining <= 0L) -> "満タン"
                    remaining != null -> {
                        val fullAt = note.fullAtEpochMs(nowMs)
                        val dur = "残 ${TimeFormatters.formatRemainingDuration(remaining)}"
                        if (fullAt != null) "$dur · ${TimeFormatters.formatFullClockTime(fullAt, nowMs)}" else dur
                    }
                    else -> ""
                }
                views.setTextViewText(R.id.single_eta, etaText)
                views.setThemedTextColor(
                    context,
                    R.id.single_eta,
                    if (isFull) R.color.widget_error else R.color.widget_on_surface_variant
                )

                val dailyText = note.daily?.let { d ->
                    if (note.dailyCompleted == true) "デイリー ${d.current}/${d.maximum} ✓"
                    else "デイリー ${d.current}/${d.maximum}"
                } ?: note.details.firstOrNull()?.let { "${it.name} ${it.value}" } ?: ""
                views.setTextViewText(R.id.single_footer_left, dailyText)
                views.setThemedTextColor(
                    context,
                    R.id.single_footer_left,
                    if (note.dailyCompleted == true) R.color.widget_primary else R.color.widget_on_surface
                )
            }

            manager.updateAppWidget(widgetId, views)
        }
    }

    private fun bindSlot(
        context: Context,
        views: RemoteViews,
        slot: SlotIds,
        item: DashboardItem,
        nowMs: Long,
        requestCode: Int
    ) {
        val game = item.role.game
        views.setOnClickPendingIntent(
            slot.container,
            openAppPendingIntent(context, requestCode, game, item.role.uid)
        )
        views.setTextViewText(slot.game, game.shortLabel)
        views.setThemedTextColor(context, slot.game, gameAccentColorRes(game))

        val note = item.note
        if (note == null) {
            views.setTextViewText(slot.daily, "")
            views.setTextViewText(slot.eta, item.error ?: "取得失敗")
            views.setThemedTextColor(context, slot.eta, R.color.widget_on_surface_variant)
            views.setTextViewText(slot.value, "--")
            views.setThemedTextColor(context, slot.value, R.color.widget_on_surface)
            views.setProgressBar(slot.progress, 100, 0, false)
            return
        }

        val isFull = note.resource.maximum > 0 && note.resource.current >= note.resource.maximum
        val isNear = !isFull && note.resource.fraction >= 0.85f

        val dailyText = note.daily?.let { d ->
            if (note.dailyCompleted == true) "✓ 完了" else "${d.current}/${d.maximum}"
        } ?: ""
        views.setTextViewText(slot.daily, dailyText)
        views.setThemedTextColor(
            context,
            slot.daily,
            if (note.dailyCompleted == true) R.color.widget_primary else R.color.widget_on_surface_variant
        )

        val remaining = note.secondsUntilFull
        val etaText = when {
            isFull || (remaining != null && remaining <= 0L) -> "満タン"
            remaining != null -> "残 ${TimeFormatters.formatRemainingDuration(remaining)}"
            else -> ""
        }
        views.setTextViewText(slot.eta, etaText)
        views.setThemedTextColor(
            context,
            slot.eta,
            when {
                isFull -> R.color.widget_error
                isNear -> R.color.widget_tertiary
                else -> R.color.widget_on_surface_variant
            }
        )

        views.setTextViewText(slot.value, "${note.resource.current}/${note.resource.maximum}")
        views.setThemedTextColor(
            context,
            slot.value,
            when {
                isFull -> R.color.widget_error
                isNear -> R.color.widget_tertiary
                else -> R.color.widget_on_surface
            }
        )
        views.setProgressBar(slot.progress, 100, (note.resource.fraction * 100f).roundToInt(), false)
    }

    private fun RemoteViews.setThemedTextColor(context: Context, viewId: Int, @ColorRes colorRes: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setColor(viewId, "setTextColor", colorRes)
        } else {
            setTextColor(viewId, context.getColor(colorRes))
        }
    }

    private fun openAppPendingIntent(
        context: Context,
        requestCode: Int,
        game: Game?,
        uid: String?
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (game != null) putExtra(EXTRA_GAME, game.name)
            if (uid != null) putExtra(EXTRA_UID, uid)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun refreshPendingIntent(
        context: Context,
        receiverClass: Class<*>,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            action = ACTION_REFRESH_WIDGETS
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @ColorRes
    private fun gameAccentColorRes(game: Game): Int = when (game) {
        Game.GENSHIN -> R.color.widget_primary
        Game.STAR_RAIL -> R.color.widget_secondary
        Game.ZZZ -> R.color.widget_tertiary
        Game.HONKAI -> R.color.widget_primary
        Game.TOT -> R.color.widget_tertiary
    }

    private data class SlotIds(
        val container: Int,
        val game: Int,
        val daily: Int,
        val eta: Int,
        val value: Int,
        val progress: Int
    )
}
