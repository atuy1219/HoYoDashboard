package com.atuy.hoyodashboard.api

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class BadgeSession {
    private val mutex = Mutex()
    private val cache = mutableMapOf<String, Pair<Long, String>>()

    suspend fun cookieFor(cookie: String, account: ApiAccount, language: String): String {
        require(account.game == ApiGame.ZZZ || account.game == ApiGame.STARRAIL)
        require(account.region == ApiRegion.OVERSEAS) {
            "Chinese-region badge login requires separate authentication handling."
        }
        val key = account.game.name + ":" + account.uid + ":" + cookie.hashCode()
        val now = System.currentTimeMillis()
        val tokens = mutex.withLock {
            cache[key]?.takeIf { it.first > now }?.second ?: login(cookie, account, language).also {
                cache[key] = (now + 24L * 60 * 60 * 1000) to it
            }
        }
        return cookie + "; " + tokens
    }

    suspend fun invalidate(account: ApiAccount) = mutex.withLock {
        val prefix = account.game.name + ":" + account.uid + ":"
        cache.keys.filter { it.startsWith(prefix) }.forEach(cache::remove)
    }

    private suspend fun login(cookie: String, account: ApiAccount, language: String): String {
        val gameBiz = when (account.game) {
            ApiGame.ZZZ -> "nap_global"
            ApiGame.STARRAIL -> "hkrpg_global"
            else -> throw IllegalArgumentException("Badge login unsupported for the selected game")
        }
        val body = JSONObject()
            .put("game_biz", gameBiz)
            .put("lang", language)
            .put("region", account.server)
            .put("uid", account.uid)
        val response = HttpEngine.execute(
            url = "https://sg-act-public-api.hoyolab.com/common/badge/v1/login/account",
            method = "POST",
            headers = mapOf(
                "Cookie" to cookie,
                "Referer" to "https://www.hoyolab.com/",
                "x-rpc-language" to language,
                "x-rpc-lang" to language,
                "User-Agent" to HttpEngine.USER_AGENT
            ),
            jsonBody = body
        )
        if (response.code !in 200..299) throw HoYoApiException("Badge login HTTP ${response.code}")
        val parsed = JSONObject(response.body)
        if (parsed.optInt("retcode") != 0) {
            throw HoYoApiException("Badge login: ${parsed.optString("message")}")
        }
        val accepted = setOf(
            "e_nap_token", "e_hkrpg_token", "e_lrsag", "SERVERID", "SERVERCORSID"
        )
        val setCookies = response.setCookies
            .map { it.substringBefore(';').trim() }
            .filter { part -> part.substringBefore('=') in accepted && part.contains('=') }
        val name = if (account.game == ApiGame.ZZZ) "e_nap_token" else "e_hkrpg_token"
        if (setCookies.none { it.startsWith("$name=") }) {
            throw HoYoApiException("Badge token was not returned.")
        }
        return setCookies.joinToString("; ")
    }
}
