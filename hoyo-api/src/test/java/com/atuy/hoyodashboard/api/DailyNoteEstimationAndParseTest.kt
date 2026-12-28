package com.atuy.hoyodashboard.api

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyNoteEstimationAndParseTest {
    @Test
    fun estimatesGenshinResinRecoveryAccurately() {
        val t0 = 1_700_000_000_000L
        val note = DailyNote(
            resource = Progress(current = 198, maximum = 200),
            secondsUntilFull = 780L, // 13 min = 1 full 8-min cycle + 5 min
            daily = Progress(4, 4),
            dailyCompleted = true,
            fetchedAtEpochMs = t0
        )

        val after5Min = note.estimatedAt(t0 + 300_000L, Game.GENSHIN.recoverySecondsPerPoint)
        assertEquals(199, after5Min.resource.current)
        assertEquals(480L, after5Min.secondsUntilFull)

        val after13Min = note.estimatedAt(t0 + 780_000L, Game.GENSHIN.recoverySecondsPerPoint)
        assertEquals(200, after13Min.resource.current)
        assertEquals(0L, after13Min.secondsUntilFull)

        val after1Hour = note.estimatedAt(t0 + 3_600_000L, Game.GENSHIN.recoverySecondsPerPoint)
        assertEquals(200, after1Hour.resource.current)
        assertEquals(0L, after1Hour.secondsUntilFull)
    }

    @Test
    fun preservesOverflowResourceValue() {
        val t0 = 1_700_000_000_000L
        val note = DailyNote(
            resource = Progress(current = 280, maximum = 240),
            secondsUntilFull = 0L,
            daily = Progress(400, 400),
            dailyCompleted = true,
            fetchedAtEpochMs = t0
        )
        val later = note.estimatedAt(t0 + 600_000L, Game.ZZZ.recoverySecondsPerPoint)
        assertEquals(280, later.resource.current)
        assertEquals(0L, later.secondsUntilFull)
    }

    @Test
    fun parsesZzzAndGenshinNotesWithRichDetails() {
        val client = HoYoClient()
        val zzzJson = JSONObject()
            .put("battery_charge", JSONObject().put("current", 180).put("max", 240).put("seconds_till_full", 21600))
            .put("engagement", JSONObject().put("current", 400).put("max", 400))
            .put("scratch_card_completed", true)
            .put("video_store_state", "SaleStateDoing")

        val zzzNote = client.parseNote(Game.ZZZ, zzzJson, 1234L)
        assertEquals(180, zzzNote.resource.current)
        assertEquals(240, zzzNote.resource.maximum)
        assertEquals(true, zzzNote.dailyCompleted)
        assertTrue(zzzNote.details.any { it.name == "ビデオ屋" && it.value == "営業中" })
        assertTrue(zzzNote.details.any { it.name == "スクラッチ" && it.value == "完了" })

        val genshinJson = JSONObject()
            .put("current_resin", 120)
            .put("max_resin", 200)
            .put("resin_recovery_time", "38400")
            .put("finished_task_num", 4)
            .put("total_task_num", 4)
            .put("is_extra_task_reward_received", true)
            .put("current_home_coin", 1200)
            .put("max_home_coin", 2400)
            .put("current_expedition_num", 5)
            .put("max_expedition_num", 5)
            .put("expeditions", JSONArray().put(JSONObject().put("status", "Finished")))
            .put("remain_resin_discount_num", 2)
            .put("resin_discount_num_limit", 3)

        val genshinNote = client.parseNote(Game.GENSHIN, genshinJson, 5678L)
        assertEquals(120, genshinNote.resource.current)
        assertTrue(genshinNote.details.any { it.name == "探索派遣" && it.value.contains("完了 1") })
        assertTrue(genshinNote.details.any { it.name == "週ボス割引" && it.value == "残 2 / 3" })
    }
}
