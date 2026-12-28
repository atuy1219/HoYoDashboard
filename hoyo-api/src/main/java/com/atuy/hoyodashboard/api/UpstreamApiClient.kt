package com.atuy.hoyodashboard.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class ApiRegion { OVERSEAS, CHINESE }

data class ApiAccount(
    val game: ApiGame,
    val uid: String,
    val server: String,
    val region: ApiRegion = ApiRegion.OVERSEAS
) {
    companion object {
        fun from(role: Role) = ApiAccount(ApiGame.from(role.game), role.uid, role.server)
    }
}

class UpstreamApiClient(
    private val language: String = "ja-jp",
    private val transport: ApiTransport = ApiTransport(),
    private val badges: BadgeSession = BadgeSession(),
    private val cacheTtlMs: Long = 3 * 60 * 1000L
) {
    private val cacheMutex = Mutex()
    private val responseCache = object : LinkedHashMap<String, Pair<Long, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, String>>?): Boolean =
            size > 96
    }

    fun available(game: ApiGame): List<ApiMethod> =
        UpstreamCatalog.methods.filter { it.game == null || it.game == game }

    suspend fun clearCache() {
        cacheMutex.withLock { responseCache.clear() }
    }

    suspend fun getCached(
        cookie: String,
        account: ApiAccount,
        methodName: String,
        arguments: Map<String, String> = emptyMap()
    ): JSONObject? {
        val key = cacheKey(cookie, account, methodName, arguments)
        val now = System.currentTimeMillis()
        val cached = cacheMutex.withLock {
            responseCache[key]?.takeIf { it.first > now }?.second
        }
        return cached?.let { JSONObject(it) }
    }

    suspend fun call(
        cookie: String,
        account: ApiAccount,
        name: String,
        arguments: Map<String, String> = emptyMap(),
        forceRefresh: Boolean = false
    ): JSONObject {
        val method = UpstreamCatalog.find(name)
            ?: throw IllegalArgumentException("Unknown upstream method: $name")
        return call(cookie, account, method, arguments, forceRefresh)
    }

    suspend fun call(
        cookie: String,
        account: ApiAccount,
        method: ApiMethod,
        arguments: Map<String, String> = emptyMap(),
        forceRefresh: Boolean = false
    ): JSONObject {
        require(method.readOnly) { "Write operations require a separate explicit API." }
        require(method.game == null || method.game == account.game) {
            "Endpoint not supported for ${account.game}"
        }

        val key = cacheKey(cookie, account, method.name, arguments)
        if (!forceRefresh && cacheTtlMs > 0L) {
            val now = System.currentTimeMillis()
            val hit = cacheMutex.withLock {
                responseCache[key]?.takeIf { it.first > now }?.second
            }
            if (hit != null) return JSONObject(hit)
        }

        val result = executeCall(cookie, account, method, arguments, forceRefresh)
        if (cacheTtlMs > 0L) {
            val expiresAt = System.currentTimeMillis() + cacheTtlMs
            cacheMutex.withLock {
                responseCache[key] = expiresAt to result.toString()
            }
        }
        return result
    }

    private suspend fun executeCall(
        cookie: String,
        account: ApiAccount,
        method: ApiMethod,
        arguments: Map<String, String>,
        forceRefresh: Boolean
    ): JSONObject {
        if (method.name == "get_genshin_user" || method.name == "get_starrail_user") {
            return coroutineScope {
                val indexDeferred = async {
                    call(cookie, account, method.copy(name = method.name + "_index"), arguments, forceRefresh)
                }
                val other = if (method.name == "get_genshin_user") {
                    "get_genshin_characters"
                } else "get_starrail_basic_info"
                val detailsDeferred = async {
                    call(cookie, account, other, arguments, forceRefresh)
                }
                val index = indexDeferred.await()
                val details = detailsDeferred.await()
                val combined = JSONObject(index.toString())
                val keys = details.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    combined.put(key, details.opt(key))
                }
                combined
            }
        }
        if (method.name == "get_genshin_detailed_characters" &&
            arguments["character_ids"].isNullOrBlank()
        ) {
            val characters = call(cookie, account, "get_genshin_characters", forceRefresh = forceRefresh)
            val rows = characters.optJSONArray("list") ?: JSONArray()
            val ids = JSONArray()
            for (i in 0 until rows.length()) {
                val id = rows.optJSONObject(i)?.optInt("id", 0) ?: 0
                if (id > 0) ids.put(id)
            }
            if (ids.length() == 0) return JSONObject().put("list", JSONArray())
            return call(
                cookie, account, method.copy(name = "get_genshin_character_details_raw"),
                arguments + ("character_ids" to ids.toString()),
                forceRefresh
            )
        }
        if (method.name == "get_zzz_agent_info" && arguments["id_list[]"].isNullOrBlank()) {
            val agents = call(cookie, account, "get_zzz_agents", forceRefresh = forceRefresh)
            val rows = agents.optJSONArray("avatar_list") ?: agents.optJSONArray("list") ?: JSONArray()
            val ids = buildList {
                for (i in 0 until rows.length()) {
                    val id = rows.optJSONObject(i)?.optInt("id", 0) ?: 0
                    if (id > 0) add(id)
                }
            }
            val permits = Semaphore(4)
            val results = coroutineScope {
                ids.map { id ->
                    async {
                        permits.withPermit {
                            val result = call(
                                cookie, account, method.copy(name = "get_zzz_agent_info_raw"),
                                arguments + ("id_list[]" to id.toString()),
                                forceRefresh
                            )
                            result.optJSONArray("avatar_list")?.optJSONObject(0) ?: result
                        }
                    }
                }.awaitAll()
            }
            val details = JSONArray()
            results.forEach { details.put(it) }
            return JSONObject().put("avatar_list", details)
        }
        if (method.name == "get_threshold_simulation" && arguments["void_front_id"].isNullOrBlank()) {
            val brief = call(cookie, account, "get_threshold_simulation_brief", forceRefresh = forceRefresh)
            val id = brief.optString("id").ifBlank { brief.optString("void_front_id") }
            if (id.isBlank()) return brief
            return call(
                cookie, account, method.copy(name = "get_threshold_simulation_raw"),
                arguments + ("void_front_id" to id),
                forceRefresh
            )
        }
        val params = method.defaults.mapValues { (_, value) ->
            value.replace("{uid}", account.uid).replace("{server}", account.server)
        }.toMutableMap()
        params.putAll(arguments)
        val missing = method.required.filter { key ->
            params[key].isNullOrBlank() || params[key]!!.startsWith("{")
        }
        require(missing.isEmpty()) { "Missing parameters: ${missing.joinToString()}" }
        if (method.authKeyRequired && params["authkey"].isNullOrBlank()) {
            throw IllegalArgumentException("A separate gacha authkey is required.")
        }
        val base = route(method.scope, account.game, account.region)
        if (method.scope == ApiScope.RECORD) {
            if (method.useUidParam) {
                params["uid"] = account.uid
                params["region"] = account.server
            } else {
                params["role_id"] = account.uid
                params["server"] = account.server
            }
        }
        if (method.scope == ApiScope.ZZZ_LEDGER || method.scope == ApiScope.CULTIVATE) {
            params["uid"] = account.uid
            params["region"] = account.server
        }
        if (method.scope == ApiScope.REWARD) {
            params["uid"] = account.uid
            params["region"] = account.server
            params["lang"] = language
        }
        if (method.scope == ApiScope.LEDGER) {
            if (account.region == ApiRegion.CHINESE) {
                params["bind_uid"] = account.uid
                params["bind_region"] = account.server
            } else {
                params["uid"] = account.uid
                params["region"] = account.server
            }
            params.putIfAbsent("month", (Calendar.getInstance().get(Calendar.MONTH) + 1).toString())
            params["lang"] = language
        }
        if (method.scope in setOf(ApiScope.LINEUP, ApiScope.CARD_PLAZA, ApiScope.TEAPOT, ApiScope.MIMO)) {
            params.putIfAbsent("lang", language)
        }
        if (method.scope == ApiScope.HSR_WARP) {
            params["uid"] = account.uid
            params["region"] = account.server
            params["game_biz"] = if (account.region == ApiRegion.CHINESE) "hkrpg_cn" else "hkrpg_global"
            params.putIfAbsent("lang", language)
        }
        if (method.scope == ApiScope.GACHA) {
            params["authkey_ver"] = params["authkey_ver"].orEmpty().ifBlank { "1" }
            params["authkey"]?.let { raw ->
                GachaUrlParser.extractAuthkey(raw)?.let { params["authkey"] = it }
            }
            val shortLang = language.substringBefore('-').ifBlank { "ja" }
            params.putIfAbsent("lang", shortLang)
            params.putIfAbsent(
                "game_biz",
                when (account.game) {
                    ApiGame.GENSHIN -> if (account.region == ApiRegion.CHINESE) "hk4e_cn" else "hk4e_global"
                    ApiGame.STARRAIL -> if (account.region == ApiRegion.CHINESE) "hkrpg_cn" else "hkrpg_global"
                    ApiGame.ZZZ -> if (account.region == ApiRegion.CHINESE) "nap_cn" else "nap_global"
                    ApiGame.HONKAI -> if (account.region == ApiRegion.CHINESE) "bh3_cn" else "bh3_global"
                    ApiGame.TOT -> if (account.region == ApiRegion.CHINESE) "nxx_cn" else "nxx_global"
                }
            )
            params["gacha_type"]?.let { params.putIfAbsent("real_gacha_type", it) }
            params.putIfAbsent("size", "20")
            params.putIfAbsent("page", "1")
            params.putIfAbsent("end_id", "0")
        }
        if (method.scope == ApiScope.WIKI) {
            params.putIfAbsent("lang", language)
            params.putIfAbsent("page_num", "1")
            params.putIfAbsent("page_size", "1000")
        }
        val path = if (method.scope == ApiScope.MIMO &&
            (account.game == ApiGame.GENSHIN || params["game_id"] == "2")) {
            "qiuqiu/" + method.endpoint.replace("-", "_")
        } else method.endpoint

        val post = method.verb == "READ_POST"
        val query = if (post) {
            if (method.scope == ApiScope.CULTIVATE) {
                mapOf("uid" to account.uid, "region" to account.server)
            } else emptyMap()
        } else params
        val body = if (post) jsonBody(params) else null
        val headers = when (method.scope) {
            ApiScope.REWARD -> mapOf(
                "x-rpc-signgame" to when (account.game) {
                    ApiGame.GENSHIN -> "hk4e"
                    ApiGame.STARRAIL -> "hkrpg"
                    ApiGame.ZZZ -> "zzz"
                    ApiGame.HONKAI -> "bh3"
                    ApiGame.TOT -> "nxx"
                },
                "Referer" to "https://act.hoyolab.com/"
            )
            ApiScope.CALCULATOR -> mapOf(
                "Referer" to if (account.region == ApiRegion.OVERSEAS) {
                    "https://act.hoyolab.com/"
                } else "https://webstatic.mihoyo.com/"
            )
            else -> emptyMap()
        }
        val activeCookie = if (method.requiresBadge) badges.cookieFor(cookie, account, language) else cookie
        return try {
            transport.send(
                base, path, activeCookie, account.region, language,
                if (post) "POST" else "GET", query, body, headers
            )
        } catch (error: HoYoApiException) {
            if (!method.requiresBadge || !error.message.orEmpty().contains("(-100)")) throw error
            badges.invalidate(account)
            val refreshed = badges.cookieFor(cookie, account, language)
            transport.send(
                base, path, refreshed, account.region, language,
                if (post) "POST" else "GET", query, body, headers
            )
        }
    }

    private fun cacheKey(
        cookie: String,
        account: ApiAccount,
        methodName: String,
        arguments: Map<String, String>
    ): String {
        val sortedArgs = arguments.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        return "${cookie.hashCode()}:${account.game}:${account.uid}:${account.server}:$methodName:$sortedArgs"
    }

    private fun jsonBody(params: Map<String, String>): JSONObject = JSONObject().apply {
        for ((key, value) in params) {
            val parsed = if (key in setOf("avatar_list", "entry_page_ids", "character_ids")) {
                try { JSONArray(value) as Any } catch (_: Exception) { value }
            } else value
            put(key, parsed)
        }
    }

    private fun route(scope: ApiScope, game: ApiGame, region: ApiRegion): String {
        val cn = region == ApiRegion.CHINESE
        return when (scope) {
            ApiScope.RECORD -> {
                val prefix = "https://api-takumi-record.mihoyo.com"
                when (game) {
                    ApiGame.GENSHIN -> if (cn) prefix + "/game_record/app/genshin/api"
                        else "https://sg-public-api.hoyolab.com/event/game_record/genshin/api"
                    ApiGame.STARRAIL -> if (cn) prefix + "/game_record/app/hkrpg/api"
                        else "https://bbs-api-os.hoyolab.com/game_record/hkrpg/api"
                    ApiGame.ZZZ -> if (cn) prefix + "/event/game_record_zzz/api/zzz"
                        else "https://sg-act-public-api.hoyolab.com/event/game_record_zzz/api/zzz"
                    ApiGame.HONKAI -> if (cn) prefix + "/game_record/app/honkai3rd/api"
                        else "https://bbs-api-os.hoyolab.com/game_record/honkai3rd/api"
                    ApiGame.TOT -> throw UnsupportedOperationException("No Battle Chronicle route for Tears of Themis.")
                }
            }
            ApiScope.CARD -> if (cn) "https://api-takumi-record.mihoyo.com/game_record/app/card/wapi"
                else "https://bbs-api-os.hoyolab.com/game_record/card/wapi"
            ApiScope.LEDGER -> when (game) {
                ApiGame.GENSHIN -> if (cn) "https://hk4e-api.mihoyo.com/event/ys_ledger"
                    else "https://sg-hk4e-api.hoyolab.com/event/ysledgeros"
                ApiGame.STARRAIL -> if (cn) "https://api-takumi.mihoyo.com/event/srledger"
                    else "https://sg-public-api.hoyolab.com/event/srledger"
                else -> throw UnsupportedOperationException("Ledger unsupported for $game")
            }
            ApiScope.ZZZ_LEDGER -> "https://sg-public-api.hoyolab.com/event/nap_ledger"
            ApiScope.CULTIVATE -> if (cn) "https://api-takumi.mihoyo.com/event/nap_cultivate_tool"
                else "https://sg-act-public-api.hoyolab.com/event/nap_cultivate_tool"
            ApiScope.REWARD -> if (cn) {
                when (game) {
                    ApiGame.GENSHIN -> "https://api-takumi.mihoyo.com/event/luna/hk4e?act_id=e202311201442471"
                    ApiGame.HONKAI -> "https://api-takumi.mihoyo.com/event/luna/bh3?act_id=e202306201626331"
                    ApiGame.STARRAIL -> "https://api-takumi.mihoyo.com/event/luna/hkrpg?act_id=e202304121516551"
                    ApiGame.ZZZ -> "https://api-takumi.mihoyo.com/event/luna/zzz?act_id=e202406242138391"
                    ApiGame.TOT -> "https://api-takumi.mihoyo.com/event/luna/nxx?act_id=e202202251749321"
                }
            } else {
                when (game) {
                    ApiGame.GENSHIN -> "https://sg-hk4e-api.hoyolab.com/event/sol?act_id=e202102251931481"
                    ApiGame.HONKAI -> "https://sg-public-api.hoyolab.com/event/mani?act_id=e202110291205111"
                    ApiGame.STARRAIL -> "https://sg-public-api.hoyolab.com/event/luna/hkrpg/os?act_id=e202303301540311"
                    ApiGame.ZZZ -> "https://sg-public-api.hoyolab.com/event/luna/zzz/os?act_id=e202406031448091"
                    ApiGame.TOT -> "https://sg-public-api.hoyolab.com/event/luna/nxx/os?act_id=e202202281857121"
                }
            }
            ApiScope.CALCULATOR -> if (cn) "https://api-takumi.mihoyo.com/event/e20200928calculate"
                else "https://sg-public-api.hoyolab.com/event/e20200928calculate"
            ApiScope.LINEUP -> if (cn) "https://api-takumi.mihoyo.com/event/platsimulator"
                else "https://sg-public-api.hoyoverse.com/event/simulatoros"
            ApiScope.HSR_LINEUP -> "https://sg-public-api.hoyolab.com/event/rpgsimulator"
            ApiScope.HSR_WARP -> if (cn) "https://api-takumi.mihoyo.com/event/rpg_gacha_record"
                else "https://sg-act-public-api.hoyolab.com/event/rpg_gacha_record"
            ApiScope.CARD_PLAZA -> "https://sg-act-public-api.hoyolab.com/event/cardsquare"
            ApiScope.TEAPOT -> if (cn) throw UnsupportedOperationException("Teapot has no Chinese route.")
                else "https://sg-hk4e-api.hoyolab.com/event/e20221121ugcos"
            ApiScope.WIKI -> "https://sg-wiki-api.hoyolab.com/hoyowiki/wapi"
            ApiScope.GACHA -> when (game) {
                ApiGame.GENSHIN -> if (cn) "https://public-operation-hk4e.mihoyo.com/gacha_info/api"
                    else "https://public-operation-hk4e-sg.hoyoverse.com/gacha_info/api"
                ApiGame.STARRAIL -> if (cn) "https://public-operation-hkrpg.mihoyo.com/common/gacha_record/api"
                    else "https://public-operation-hkrpg-sg.hoyoverse.com/common/gacha_record/api"
                ApiGame.ZZZ -> if (cn) "https://public-operation-nap.mihoyo.com/common/gacha_record/api"
                    else "https://public-operation-nap-sg.hoyoverse.com/common/gacha_record/api"
                else -> throw UnsupportedOperationException("Gacha unsupported for $game")
            }
            ApiScope.TRANSACTION -> if (cn) "https://hk4e-api.mihoyo.com/common/hk4e_self_help_query/User"
                else "https://hk4e-api-os.hoyoverse.com/common/hk4e_self_help_query/User"
            ApiScope.BBS -> if (cn) "https://bbs-api.mihoyo.com"
                else "https://bbs-api-os.hoyolab.com"
            ApiScope.MIMO -> "https://sg-public-api.hoyolab.com/event/e2023mimotravel"
            ApiScope.WEBSTATIC -> if (cn) "https://operation-webstatic.mihoyo.com"
                else "https://operation-webstatic.hoyoverse.com"
            ApiScope.ANNOUNCEMENT -> when (game) {
                ApiGame.GENSHIN -> "https://sg-hk4e-api.hoyoverse.com/common/hk4e_global"
                ApiGame.STARRAIL -> "https://sg-hkrpg-api.hoyoverse.com/common/hkrpg_global"
                ApiGame.ZZZ -> "https://sg-announcement-static.hoyoverse.com/common/nap_global"
                else -> throw UnsupportedOperationException("No announcements for $game")
            }
        }
    }
}

class ApiTransport {
    suspend fun send(
        base: String,
        endpoint: String,
        cookie: String,
        region: ApiRegion,
        language: String,
        verb: String,
        params: Map<String, String>,
        body: JSONObject?,
        headers: Map<String, String> = emptyMap()
    ): JSONObject {
        require(verb == "GET" || verb == "POST")
        val url = ApiUrlComposer.compose(base, endpoint, params)
        val ds = if (region == ApiRegion.OVERSEAS) {
            HttpEngine.overseasDynamicSecret()
        } else {
            HttpEngine.chineseDynamicSecret(body, params)
        }
        val requestHeaders = buildMap {
            put("Cookie", cookie)
            put("User-Agent", HttpEngine.USER_AGENT)
            put("Referer", if (region == ApiRegion.CHINESE) "https://bbs.mihoyo.com/" else "https://www.hoyolab.com/")
            put("Accept", "application/json")
            put("x-rpc-language", language)
            put("x-rpc-lang", language)
            put("x-rpc-app_version", if (region == ApiRegion.CHINESE) "2.11.1" else "1.5.0")
            put("x-rpc-client_type", "5")
            put("DS", ds)
            putAll(headers)
        }
        val response = HttpEngine.execute(
            url = url.toString(),
            method = verb,
            headers = requestHeaders,
            jsonBody = body
        )
        if (response.code !in 200..299) throw HoYoApiException("HTTP ${response.code}")
        val json = JSONObject(response.body)
        val code = json.optInt("retcode", json.optInt("code", 0))
        if (code != 0) {
            throw HoYoApiException("${json.optString("message").ifBlank { "API error $code" }} ($code)")
        }
        return when (val result = json.opt("data")) {
            is JSONObject -> result
            is JSONArray -> JSONObject().put("list", result)
            else -> json
        }
    }
}
