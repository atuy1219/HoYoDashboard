package com.atuy.hoyodashboard.api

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

data class GachaRecord(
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
    val records: List<GachaRecord>,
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
        // Decode percent-encoded authkeys once so ApiUrlComposer does not double-encode them.
        return if (cleaned.contains('%')) {
            runCatching { URLDecoder.decode(cleaned, "UTF-8") }.getOrDefault(cleaned)
        } else {
            cleaned
        }
    }
}

class GachaClient(
    private val upstreamClient: UpstreamApiClient = UpstreamApiClient(),
    private val transport: ApiTransport = ApiTransport()
) {
    private val authkeyMutex = Mutex()
    private val authkeyCache = mutableMapOf<String, Pair<Long, String>>()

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
    }

    suspend fun clearCache() {
        authkeyMutex.withLock { authkeyCache.clear() }
    }

    /**
     * Generates a webview_gacha authkey directly from HoYoLAB cookies using
     * HoYoverse's `genAuthKeyByCookieToken` endpoint (requires `cookie_token_v2`).
     */
    suspend fun fetchAuthkey(cookie: String, role: Role, forceRefresh: Boolean = false): String {
        val cacheKey = "${role.game.name}:${role.uid}:${cookie.hashCode()}"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            authkeyMutex.withLock {
                authkeyCache[cacheKey]?.takeIf { it.first > now }?.second?.let { return it }
            }
        }
        val gameBiz = when (role.game) {
            Game.GENSHIN -> "hk4e_global"
            Game.STAR_RAIL -> "hkrpg_global"
            Game.ZZZ -> "nap_global"
        }
        val body = JSONObject()
            .put("game_uid", role.uid)
            .put("region", role.server)
            .put("game_biz", gameBiz)
            .put("auth_appid", "webview_gacha")

        val data = transport.send(
            base = "https://api-account-os.hoyoverse.com/binding/api",
            endpoint = "genAuthKeyByCookieToken",
            cookie = cookie,
            region = ApiRegion.OVERSEAS,
            language = "ja-jp",
            verb = "POST",
            params = emptyMap(),
            body = body
        )
        val rawKey = data.optString("authkey")
        if (rawKey.isBlank()) {
            throw HoYoApiException("authkeyを取得できませんでした（cookie_token_v2が必要です）")
        }
        val decoded = GachaUrlParser.extractAuthkey(rawKey) ?: rawKey
        authkeyMutex.withLock {
            authkeyCache[cacheKey] = (System.currentTimeMillis() + 30L * 60 * 1000) to decoded
        }
        return decoded
    }

    suspend fun fetchBannerHistory(
        cookie: String,
        role: Role,
        banner: GachaBanner,
        manualAuthkey: String? = null,
        maxPages: Int = 15,
        forceRefresh: Boolean = false
    ): GachaBannerResult {
        val account = ApiAccount.from(role)
        val parsedManual = manualAuthkey?.let { GachaUrlParser.extractAuthkey(it) }

        // 1. Star Rail: prefer HoYoLAB Battle Chronicle Warp Records (no authkey required!) unless manual authkey is provided
        if (role.game == Game.STAR_RAIL && parsedManual == null && banner.chronicleType != null) {
            val hsrResult = runCatching {
                fetchStarRailFiveStarWarps(cookie, account, banner, forceRefresh)
            }.getOrNull()
            if (hsrResult != null) return hsrResult
        }

        // 2. ZZZ: prefer HoYoLAB Battle Chronicle Signal History (no authkey required!) unless manual authkey is provided
        if (role.game == Game.ZZZ && parsedManual == null && banner.chronicleType != null) {
            val zzzResult = runCatching {
                fetchZzzChronicleSignals(cookie, account, banner, maxPages, forceRefresh)
            }.getOrNull()
            if (zzzResult != null) return zzzResult
        }

        // 3. Universal getGachaLog via manual authkey or auto-generated authkey
        val authkey = parsedManual ?: fetchAuthkey(cookie, role, forceRefresh)
        return fetchGachaLogPages(cookie, account, role.game, banner, authkey, maxPages, forceRefresh)
    }

    private suspend fun fetchStarRailFiveStarWarps(
        cookie: String,
        account: ApiAccount,
        banner: GachaBanner,
        forceRefresh: Boolean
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
                arguments = args,
                forceRefresh = forceRefresh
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
                GachaRecord(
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
        maxPages: Int,
        forceRefresh: Boolean
    ): GachaBannerResult {
        val gachaType = banner.chronicleType ?: error("Missing ZZZ chronicle type")
        val rawRecords = mutableListOf<GachaRecord>()
        var endId = "0"
        var page = 0

        while (page < maxPages) {
            val data = upstreamClient.call(
                cookie = cookie,
                account = account,
                name = "chronicle_signal_history",
                arguments = mapOf("gacha_type" to gachaType, "end_id" to endId),
                forceRefresh = forceRefresh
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
        maxPages: Int,
        forceRefresh: Boolean
    ): GachaBannerResult {
        val baseMethodName = when (game) {
            Game.GENSHIN -> "wish_history"
            Game.STAR_RAIL -> "warp_history"
            Game.ZZZ -> "signal_history"
        }
        val baseMethod = UpstreamCatalog.find(baseMethodName)
            ?: throw IllegalStateException("Missing gacha method: $baseMethodName")
        val method = if (banner.endpoint != baseMethod.endpoint) {
            baseMethod.copy(endpoint = banner.endpoint)
        } else baseMethod

        val rawRecords = mutableListOf<GachaRecord>()
        var endId = "0"
        var page = 1

        while (page <= maxPages) {
            val data = upstreamClient.call(
                cookie = cookie,
                account = account,
                method = method,
                arguments = mapOf(
                    "authkey" to authkey,
                    "gacha_type" to banner.id,
                    "real_gacha_type" to banner.id,
                    "size" to "20",
                    "page" to page.toString(),
                    "end_id" to endId
                ),
                forceRefresh = forceRefresh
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

    internal fun parseZzzChronicleRecord(obj: JSONObject): GachaRecord {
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
        return GachaRecord(
            id = obj.optString("id"),
            name = obj.optString("item_name", obj.optString("name", "不明")),
            itemType = obj.optString("item_type", ""),
            rarity = rarity,
            time = time
        )
    }

    internal fun parseGachaLogRecord(game: Game, obj: JSONObject): GachaRecord {
        val rawRank = obj.optString("rank_type").toIntOrNull() ?: obj.optInt("rank_type", 3)
        // ZZZ getGachaLog uses rank_type 4=S, 3=A, 2=B; normalize to 5/4/3 for uniform UI display
        val rarity = if (game == Game.ZZZ) {
            when (rawRank) {
                4 -> 5
                3 -> 4
                else -> 3
            }
        } else {
            rawRank
        }
        return GachaRecord(
            id = obj.optString("id"),
            name = obj.optString("name", obj.optString("item_name", "不明")),
            itemType = obj.optString("item_type", ""),
            rarity = rarity,
            time = obj.optString("time", "")
        )
    }

    internal fun computePityStats(
        banner: GachaBanner,
        recordsNewestFirst: List<GachaRecord>,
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
        // Traverse oldest -> newest to attach exact pull counts to each 5-star/S-rank record
        val oldestFirst = recordsNewestFirst.asReversed()
        val withPity = ArrayList<GachaRecord>(oldestFirst.size)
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
