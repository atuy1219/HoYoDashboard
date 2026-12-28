package com.atuy.hoyodashboard.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GachaClientTest {
    @Test
    fun extractsAndDecodesAuthkeyFromFullUrlAndRawKey() {
        val url = "https://public-operation-hk4e-sg.hoyoverse.com/gacha_info/api/getGachaLog?" +
            "authkey_ver=1&sign_type=2&authkey=abc%2Bdef%2F123%3D%3D&lang=ja#/log"
        assertEquals("abc+def/123==", GachaUrlParser.extractAuthkey(url))
        assertEquals("abc+def/123==", GachaUrlParser.extractAuthkey("abc%2Bdef%2F123%3D%3D"))
        assertEquals("abc+def/123==", GachaUrlParser.extractAuthkey("abc+def/123=="))
        assertNull(GachaUrlParser.extractAuthkey("   "))
    }

    @Test
    fun computesCurrentPityAndFiveStarPullCounts() {
        val client = GachaClient()
        val banner = client.bannersFor(Game.GENSHIN).first()
        // Newest-first: 2 pulls after 5-star #2, then 5-star #2 (took 3 pulls), then 5-star #1 (took 2 pulls)
        val newestFirst = listOf(
            GachaRecord("7", "Item7", "武器", 3, "2026-12-28 12:06"),
            GachaRecord("6", "Item6", "武器", 4, "2026-12-28 12:05"),
            GachaRecord("5", "FiveStar2", "キャラ", 5, "2026-12-28 12:04"),
            GachaRecord("4", "Item4", "武器", 3, "2026-12-28 12:03"),
            GachaRecord("3", "Item3", "武器", 3, "2026-12-28 12:02"),
            GachaRecord("2", "FiveStar1", "キャラ", 5, "2026-12-28 12:01"),
            GachaRecord("1", "Item1", "武器", 3, "2026-12-28 12:00")
        )
        val result = client.computePityStats(banner, newestFirst, 5, "テスト")
        assertEquals(2, result.currentPity)
        assertEquals(7, result.totalPulls)
        val fiveStars = result.records.filter { it.rarity == 5 }
        assertEquals(2, fiveStars.size)
        assertEquals("FiveStar2", fiveStars[0].name)
        assertEquals(3, fiveStars[0].pityCount)
        assertEquals("FiveStar1", fiveStars[1].name)
        assertEquals(2, fiveStars[1].pityCount)
    }

    @Test
    fun parsesZzzChronicleAndGachaLogRarities() {
        val client = GachaClient()
        val chronicleObj = JSONObject()
            .put("id", "1001")
            .put("item_name", "星見雅")
            .put("item_type", "エージェント")
            .put("rarity", "S")
            .put(
                "date",
                JSONObject()
                    .put("year", 2026).put("month", 12).put("day", 28)
                    .put("hour", 9).put("minute", 5).put("second", 0)
            )
        val chronicleRec = client.parseZzzChronicleRecord(chronicleObj)
        assertEquals(5, chronicleRec.rarity)
        assertEquals("星見雅", chronicleRec.name)
        assertEquals("2026-12-28 09:05", chronicleRec.time)

        val logObj = JSONObject()
            .put("id", "1002")
            .put("name", "エレン")
            .put("item_type", "エージェント")
            .put("rank_type", "4")
            .put("time", "2026-12-28 10:00:00")
        val logRec = client.parseGachaLogRecord(Game.ZZZ, logObj)
        assertEquals(5, logRec.rarity)
    }
}
