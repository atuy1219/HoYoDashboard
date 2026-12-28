package com.atuy.hoyodashboard.data

import com.atuy.hoyodashboard.api.DailyNote
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.Detail
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.Progress
import com.atuy.hoyodashboard.api.Role
import com.atuy.hoyodashboard.ui.TimeFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardCacheAndFormatterTest {
    @Test
    fun roundTripsCachedDashboardSnapshot() {
        val snapshot = CachedDashboard(
            items = listOf(
                DashboardItem(
                    role = Role(Game.GENSHIN, "800123456", "旅人", "os_asia"),
                    note = DailyNote(
                        resource = Progress(150, 200),
                        secondsUntilFull = 24000L,
                        daily = Progress(4, 4),
                        dailyCompleted = true,
                        details = listOf(Detail("洞天宝銭", "1800 / 2400")),
                        fetchedAtEpochMs = 1_700_000_000_000L
                    ),
                    error = null
                )
            ),
            updatedAtEpochMs = 1_700_000_000_000L
        )
        val encoded = DashboardCache.encode(snapshot)
        val decoded = DashboardCache.decode(encoded)
        assertEquals(snapshot.updatedAtEpochMs, decoded.updatedAtEpochMs)
        assertEquals(1, decoded.items.size)
        val item = decoded.items.first()
        assertEquals(Game.GENSHIN, item.role.game)
        assertEquals("800123456", item.role.uid)
        assertEquals(150, item.note?.resource?.current)
        assertEquals(24000L, item.note?.secondsUntilFull)
        assertEquals(true, item.note?.dailyCompleted)
        assertEquals("1800 / 2400", item.note?.details?.first()?.value)
    }

    @Test
    fun formatsRemainingDurationAndMilestones() {
        assertEquals("満タン", TimeFormatters.formatRemainingDuration(0L))
        assertEquals("45分", TimeFormatters.formatRemainingDuration(2700L))
        assertEquals("2時間15分", TimeFormatters.formatRemainingDuration(8100L))

        val now = 1_700_000_000_000L
        val milestones = TimeFormatters.upcomingMilestones(
            current = 110,
            maximum = 200,
            secondsUntilFull = 90L * 480L,
            recoverySecondsPerPoint = 480,
            nowEpochMs = now
        )
        assertTrue(milestones.isNotEmpty())
        assertEquals(120, milestones.first().first)
        assertEquals(now + 10L * 480_000L, milestones.first().second)
    }
}
