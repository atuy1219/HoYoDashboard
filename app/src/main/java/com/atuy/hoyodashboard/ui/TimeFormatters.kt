package com.atuy.hoyodashboard.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeFormatters {
    fun formatRemainingDuration(seconds: Long): String {
        if (seconds <= 0L) return "満タン"
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}時間${minutes}分"
            hours > 0L -> "${hours}時間"
            minutes > 0L -> "${minutes}分"
            else -> "1分未満"
        }
    }

    fun formatFullClockTime(fullAtEpochMs: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowEpochMs }
        val targetCal = Calendar.getInstance().apply { timeInMillis = fullAtEpochMs }
        val timeText = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(fullAtEpochMs))

        val sameYear = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR)
        val dayDiff = if (sameYear) {
            targetCal.get(Calendar.DAY_OF_YEAR) - nowCal.get(Calendar.DAY_OF_YEAR)
        } else {
            val tomorrow = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
            if (tomorrow.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
                tomorrow.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
            ) 1 else 2
        }

        return when (dayDiff) {
            0 -> "本日 $timeText"
            1 -> "明日 $timeText"
            else -> SimpleDateFormat("M/d HH:mm", Locale.JAPAN).format(Date(fullAtEpochMs))
        }
    }

    fun formatRelativeUpdated(updatedAtEpochMs: Long?, nowEpochMs: Long = System.currentTimeMillis()): String {
        if (updatedAtEpochMs == null || updatedAtEpochMs <= 0L) return "未取得"
        val diffSec = ((nowEpochMs - updatedAtEpochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 45L -> "たった今更新"
            diffSec < 3600L -> "${diffSec / 60L}分前更新"
            diffSec < 24 * 3600L -> SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(updatedAtEpochMs)) + " 更新"
            else -> SimpleDateFormat("M/d HH:mm", Locale.JAPAN).format(Date(updatedAtEpochMs)) + " 更新"
        }
    }

    fun formatShortClock(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0L) return "--:--"
        return SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date(epochMs))
    }

    /**
     * Computes upcoming recovery milestones (e.g., 40, 80, 120, 160, max) with their
     * estimated completion timestamps.
     */
    fun upcomingMilestones(
        current: Int,
        maximum: Int,
        secondsUntilFull: Long?,
        recoverySecondsPerPoint: Int,
        nowEpochMs: Long
    ): List<Pair<Int, Long>> {
        if (secondsUntilFull == null || secondsUntilFull <= 0L || maximum <= 0 || recoverySecondsPerPoint <= 0) {
            return emptyList()
        }
        val candidates = listOf(40, 60, 80, 120, 160, 180, 200, 240, maximum)
            .filter { it in (current + 1)..maximum }
            .distinct()
            .sorted()
        val fullAtSec = (nowEpochMs / 1000L) + secondsUntilFull
        return candidates.take(4).map { target ->
            val pointsBeforeFull = (maximum - target).coerceAtLeast(0)
            val targetEpochMs = (fullAtSec - pointsBeforeFull.toLong() * recoverySecondsPerPoint) * 1000L
            target to targetEpochMs
        }
    }
}
