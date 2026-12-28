package com.atuy.hoyodashboard.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

data class GachaBanner(
    val id: String,
    val chronicleType: String?,
    val label: String,
    val hardPity: Int,
    val softPity: Int,
    val endpoint: String = "getGachaLog"
)

data class GachaLogEntry(
    val id: String,
    val name: String,
    val itemType: String,
    val rarity: Int,
    val time: String,
    val pityCount: Int? = null,
    val isUp: Boolean? = null
)

data class GachaBannerResult(
    val banner: GachaBanner,
    val records: List<GachaLogEntry>,
    val currentPity: Int,
    val totalPulls: Int,
    val isFiveStarOnly: Boolean,
    val sourceLabel: String
)

object GachaUrlParser {
    /**
     * Extracts and decodes an `authkey` from either a full HoYoverse gacha URL
     * or a raw (possibly percent-encoded) authkey string.
     */
    fun extractAuthkey(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val candidate = if (trimmed.contains("authkey=")) {
            val queryPart = runCatching { URI(trimmed).rawQuery }.getOrNull()
                ?: trimmed.substringAfter('?').substringBefore('#')
            queryPart.split('&')
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null
                    else part.substring(0, idx) to part.substring(idx + 1)
                }
                .firstOrNull { it.first == "authkey" }
                ?.second
                ?: return null
        } else {
            trimmed
        }

        val cleaned = candidate.trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.contains('%')) {
            runCatching { URLDecoder.decode(cleaned, "UTF-8") }.getOrDefault(cleaned)
        } else {
            cleaned
        }
    }
}

class GachaClient(
    private val upstreamClient: UpstreamApiClient = UpstreamApiClient()
) {
    private val cacheMutex = Mutex()
    private val bannerCache = mutableMapOf<String, Pair<Long, GachaBannerResult>>()

    fun bannersFor(game: Game): List<GachaBanner> = when (game) {
        Game.GENSHIN -> listOf(
            GachaBanner("301", null, "イベント祈願・キャラ", 90, 74),
            GachaBanner("302", null, "イベント祈願・武器", 80, 63),
            GachaBanner("200", null, "通常祈願", 90, 74),
            GachaBanner("500", null, "集録祈願", 90, 74)
        )
        Game.STAR_RAIL -> listOf(
            GachaBanner("11", "GachaType_AvatarUp", "イベント跳躍・キャラ", 90, 74),
            GachaBanner("12", "GachaType_EquipmentUp", "イベント跳躍・光円錐", 80, 63),
            GachaBanner("1", "GachaType_Standard", "群星跳躍（恒常）", 90, 74),
            GachaBanner("21", "GachaType_CollabAvatarUp", "コラボ・キャラ", 90, 74, endpoint = "getLdGachaLog"),
            GachaBanner("22", "GachaType_CollabEquipmentUp", "コラボ・光円錐", 80, 63, endpoint = "getLdGachaLog")
        )
        Game.ZZZ -> listOf(
            GachaBanner("2", "GACHA_TYPE_CHARACTER_UP", "独占チャンネル", 90, 74),
            GachaBanner("3", "GACHA_TYPE_WEAPON_UP", "音動機チャンネル", 80, 63),
            GachaBanner("1", "GACHA_TYPE_PERMANENT", "常設チャンネル", 90, 74),
            GachaBanner("5", "GACHA_TYPE_BANGBOO", "ボンプチャンネル", 80, 63),
            GachaBanner("102", "GACHA_TYPE_CHARACTER_RETURN", "限定復刻", 90, 74)
        )
        Game.HONKAI, Game.TOT -> emptyList()
    }

    suspend fun clearCache() {
        cacheMutex.withLock { bannerCache.clear() }
    }

    suspend fun fetchBannerHistory(
        cookie: String,
        role: Role,
        banner: GachaBanner,
        manualAuthkey: String? = null,
        maxPages: Int = 15,
        forceRefresh: Boolean = false
    ): GachaBannerResult {
        val parsedManual = manualAuthkey?.let { GachaUrlParser.extractAuthkey(it) }
        val cacheKey = "${role.game}:${role.uid}:${role.region}:${banner.id}:${parsedManual.hashCode()}:$maxPages"
        if (!forceRefresh) {
            val now = System.currentTimeMillis()
            cacheMutex.withLock {
                bannerCache[cacheKey]?.takeIf { it.first > now }?.second?.let { return it }
            }
        }

        val account = ApiAccount.from(role)
        var primaryError: Exception? = null

        // 1. Star Rail: prefer HoYoLAB Battle Chronicle Warp Records (no authkey required!) unless manual authkey is provided
        if (role.game == Game.STAR_RAIL && parsedManual == null && banner.chronicleType != null) {
            try {
                return fetchStarRailFiveStarWarps(cookie, account, banner).also { saveCache(cacheKey, it) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                primaryError = e
            }
        }

        // 2. ZZZ: prefer HoYoLAB Battle Chronicle Signal History (no authkey required!) unless manual authkey is provided
        if (role.game == Game.ZZZ && parsedManual == null && banner.chronicleType != null) {
            try {
                return fetchZzzChronicleSignals(cookie, account, banner, maxPages).also { saveCache(cacheKey, it) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                primaryError = e
            }
        }

        // 3. Universal getGachaLog via manual authkey or auto-generated authkey (with CookieSessionManager refresh!)
        val authkey = try {
            parsedManual ?: upstreamClient.fetchAuthKey(cookie, account, AuthKeyPurpose.GACHA)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val fallbackMsg = japaneseApiError(e)
            val detail = primaryError?.let {
                "${japaneseApiError(it)} / 自動authkey取得失敗: $fallbackMsg"
            } ?: fallbackMsg
            throw HoYoApiException(detail)
        }

        return fetchGachaLogPages(cookie, account, role.game, banner, authkey, maxPages)
            .also { saveCache(cacheKey, it) }
    }

    private suspend fun saveCache(key: String, result: GachaBannerResult) {
        cacheMutex.withLock {
            bannerCache[key] = (System.currentTimeMillis() + 3L * 60 * 1000) to result
        }
    }

    private suspend fun fetchStarRailFiveStarWarps(
        cookie: String,
        account: ApiAccount,
        banner: GachaBanner
    ): GachaBannerResult {
        val gachaType = banner.chronicleType ?: error("Missing HSR chronicle type")
        val allRows = mutableListOf<JSONObject>()
        var versionId: String? = null
        var maxId: String? = null
        var pages = 0

        while (pages < 20) {
            val args = buildMap {
                put("gacha_type", gachaType)
                versionId?.takeIf { it.isNotBlank() }?.let { put("version_id", it) }
                maxId?.takeIf { it.isNotBlank() }?.let { put("max_id", it) }
            }
            val data = upstreamClient.call(
                cookie = cookie,
                account = account,
                name = "get_starrail_five_star_warps",
                arguments = args
            )
            val list = data.optJSONArray("list") ?: JSONArray()
            for (i in 0 until list.length()) {
                list.optJSONObject(i)?.let { allRows.add(it) }
            }
            pages++
            if (!data.optBoolean("has_more", false)) break
            versionId = data.optString("version_id")
            maxId = data.optString("next_max_id")
            if (maxId.isNullOrBlank()) break
            delay(180)
        }

        val currentPity = allRows.firstOrNull { !it.optBoolean("got_item", true) }?.optInt("gacha_count", 0) ?: 0
        val fiveStars = allRows
            .filter { it.optBoolean("got_item", false) }
            .map { row ->
                val item = row.optJSONObject("item") ?: JSONObject()
                GachaLogEntry(
                    id = row.optString("id").ifBlank { row.optString("uuid") },
                    name = item.optString("name", "不明"),
                    itemType = item.optString("item_type", ""),
                    rarity = item.optInt("rarity", 5),
                    time = "",
                    pityCount = row.optInt("gacha_count", 0),
                    isUp = if (row.has("is_up")) row.optBoolean("is_up") else null
                )
            }
        val totalPulls = currentPity + fiveStars.sumOf { it.pityCount ?: 0 }
        return GachaBannerResult(
            banner = banner,
            records = fiveStars,
            currentPity = currentPity,
            totalPulls = totalPulls,
            isFiveStarOnly = true,
            sourceLabel = "HoYoLAB 跳躍戦績"
        )
    }

    private suspend fun fetchZzzChronicleSignals(
        cookie: String,
        account: ApiAccount,
        banner: GachaBanner,
        maxPages: Int
    ): GachaBannerResult {
        val gachaType = banner.chronicleType ?: error("Missing ZZZ chronicle type")
        val rawRecords = mutableListOf<GachaLogEntry>()
        var endId = "0"
        var page = 0
        val baseMethod = UpstreamCatalog.find("chronicle_signal_history")
            ?: throw IllegalStateException("Missing chronicle_signal_history")
        // Call single-page endpoint directly to avoid multi-banner aggregation inside UpstreamApiClient
        val pageMethod = baseMethod.copy(name = "chronicle_signal_history_page", required = setOf("gacha_type"))

        while (page < maxPages) {
            val data = upstreamClient.call(
                cookie = cookie,
                account = account,
                method = pageMethod,
                arguments = mapOf("gacha_type" to gachaType, "end_id" to endId)
            )
            val list = data.optJSONArray("gacha_item_list") ?: JSONArray()
            if (list.length() == 0) break
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                rawRecords.add(parseZzzChronicleRecord(obj))
            }
            val lastId = list.optJSONObject(list.length() - 1)?.optString("id").orEmpty()
            if (lastId.isBlank() || lastId == endId) break
            endId = lastId
            page++
            if (list.length() < 20) break
            delay(180)
        }

        return computePityStats(
            banner = banner,
            recordsNewestFirst = rawRecords,
            highRarity = 5,
            sourceLabel = "HoYoLAB 変調記録"
        )
    }

    private suspend fun fetchGachaLogPages(
        cookie: String,
        account: ApiAccount,
        game: Game,
        banner: GachaBanner,
        authkey: String,
        maxPages: Int
    ): GachaBannerResult {
        val baseMethodName = when (game) {
            Game.GENSHIN -> "wish_history"
            Game.STAR_RAIL -> "warp_history"
            Game.ZZZ -> "signal_history"
            else -> throw UnsupportedOperationException("ガチャ履歴に対応していないタイトルです")
        }
        val baseMethod = UpstreamCatalog.find(baseMethodName)
            ?: throw IllegalStateException("Missing gacha method: $baseMethodName")
        val pageMethod = baseMethod.copy(
            name = "${baseMethodName}_page",
            endpoint = banner.endpoint,
            required = setOf("gacha_type")
        )

        val rawRecords = mutableListOf<GachaLogEntry>()
        var endId = "0"
        var page = 1

        while (page <= maxPages) {
            val data = upstreamClient.call(
                cookie = cookie,
                account = account,
                method = pageMethod,
                arguments = mapOf(
                    "authkey" to authkey,
                    "gacha_type" to banner.id,
                    "real_gacha_type" to banner.id,
                    "size" to "20",
                    "page" to page.toString(),
                    "end_id" to endId
                )
            )
            val list = data.optJSONArray("list") ?: JSONArray()
            if (list.length() == 0) break
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                rawRecords.add(parseGachaLogRecord(game, obj))
            }
            val lastId = list.optJSONObject(list.length() - 1)?.optString("id").orEmpty()
            if (lastId.isBlank() || lastId == endId) break
            endId = lastId
            page++
            if (list.length() < 20) break
            delay(220)
        }

        return computePityStats(
            banner = banner,
            recordsNewestFirst = rawRecords,
            highRarity = 5,
            sourceLabel = "公式ガチャ履歴"
        )
    }

    internal fun parseZzzChronicleRecord(obj: JSONObject): GachaLogEntry {
        val rarity = when (obj.optString("rarity").uppercase()) {
            "S", "4" -> 5
            "A", "3" -> 4
            else -> 3
        }
        val dateObj = obj.optJSONObject("date")
        val time = if (dateObj != null) {
            "%04d-%02d-%02d %02d:%02d".format(
                dateObj.optInt("year"),
                dateObj.optInt("month"),
                dateObj.optInt("day"),
                dateObj.optInt("hour"),
                dateObj.optInt("minute")
            )
        } else {
            obj.optString("time", "")
        }
        return GachaLogEntry(
            id = obj.optString("id"),
            name = obj.optString("item_name", obj.optString("name", "不明")),
            itemType = obj.optString("item_type", ""),
            rarity = rarity,
            time = time
        )
    }

    internal fun parseGachaLogRecord(game: Game, obj: JSONObject): GachaLogEntry {
        val rawRank = obj.optString("rank_type").toIntOrNull() ?: obj.optInt("rank_type", 3)
        val rarity = if (game == Game.ZZZ) {
            when (rawRank) {
                4 -> 5
                3 -> 4
                else -> 3
            }
        } else {
            rawRank
        }
        return GachaLogEntry(
            id = obj.optString("id"),
            name = obj.optString("name", obj.optString("item_name", "不明")),
            itemType = obj.optString("item_type", ""),
            rarity = rarity,
            time = obj.optString("time", "")
        )
    }

    internal fun computePityStats(
        banner: GachaBanner,
        recordsNewestFirst: List<GachaLogEntry>,
        highRarity: Int,
        sourceLabel: String
    ): GachaBannerResult {
        if (recordsNewestFirst.isEmpty()) {
            return GachaBannerResult(
                banner = banner,
                records = emptyList(),
                currentPity = 0,
                totalPulls = 0,
                isFiveStarOnly = false,
                sourceLabel = sourceLabel
            )
        }
        val oldestFirst = recordsNewestFirst.asReversed()
        val withPity = ArrayList<GachaLogEntry>(oldestFirst.size)
        var counter = 0
        for (record in oldestFirst) {
            counter++
            if (record.rarity >= highRarity) {
                withPity.add(record.copy(pityCount = counter))
                counter = 0
            } else {
                withPity.add(record)
            }
        }
        return GachaBannerResult(
            banner = banner,
            records = withPity.asReversed(),
            currentPity = counter,
            totalPulls = recordsNewestFirst.size,
            isFiveStarOnly = false,
            sourceLabel = sourceLabel
        )
    }
}
