package com.atuy.hoyodashboard.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

class HoYoClient(
    private val onCookieUpdate: ((String) -> Unit)? = null,
    private val language: String = "ja-jp"
) {
    suspend fun dashboard(cookie: String): List<DashboardItem> = coroutineScope {
        accounts(cookie).map { role ->
            async { dashboardItem(cookie, role) }
        }.awaitAll()
    }

    suspend fun dashboardItem(cookie: String, role: Role): DashboardItem = try {
        if (role.game == Game.TOT) DashboardItem(role, null, "リアルタイムノートはありません")
        else DashboardItem(role, notes(cookie, role), null)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        DashboardItem(role, null, japaneseApiError(error))
    }

    fun dashboardUpdates(cookie: String, knownRoles: List<Role>? = null): Flow<DashboardItem> = channelFlow {
        if (knownRoles != null) {
            knownRoles.forEach { role -> launch { send(dashboardItem(cookie, role)) } }
        } else {
            val seen = hashSetOf<Triple<Game, String, ApiRegion>>()
            val mutex = Mutex()
            ApiRegion.entries.forEach { region ->
                launch {
                    val roles = try {
                        accounts(cookie, region)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        emptyList()
                    }
                    roles.forEach { role ->
                        if (mutex.withLock { seen.add(Triple(role.game, role.uid, role.region)) }) {
                            launch { send(dashboardItem(cookie, role)) }
                        }
                    }
                }
            }
        }
    }

    /**
     * Streams dashboard updates as soon as each game's note responds.
     * When [cachedRoles] is provided, note requests fire immediately in parallel
     * with role synchronization, cutting sequential round-trips from 2 down to 1.
     */
    fun dashboardStream(
        cookie: String,
        cachedRoles: List<Role> = emptyList()
    ): Flow<DashboardEvent> = channelFlow {
        val startedKeys = mutableSetOf<Triple<Game, String, ApiRegion>>()
        if (cachedRoles.isNotEmpty()) {
            cachedRoles.forEach { role ->
                startedKeys += Triple(role.game, role.uid, role.region)
                launch {
                    send(DashboardEvent.ItemUpdated(dashboardItem(cookie, role)))
                }
            }
            val latestRoles = accounts(cookie)
            send(DashboardEvent.RolesSynced(latestRoles))
            latestRoles
                .filter { Triple(it.game, it.uid, it.region) !in startedKeys }
                .forEach { role ->
                    launch {
                        send(DashboardEvent.ItemUpdated(dashboardItem(cookie, role)))
                    }
                }
        } else {
            val latestRoles = accounts(cookie)
            send(DashboardEvent.RolesSynced(latestRoles))
            latestRoles.forEach { role ->
                launch {
                    send(DashboardEvent.ItemUpdated(dashboardItem(cookie, role)))
                }
            }
        }
    }

    suspend fun accounts(cookie: String): List<Role> = coroutineScope {
        listOf(ApiRegion.OVERSEAS, ApiRegion.CHINESE).map { region ->
            async {
                try {
                    accounts(cookie, region)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }.awaitAll().flatten()
            .distinctBy { Triple(it.game, it.uid, it.region) }
            .sortedWith(compareBy<Role> { it.game.ordinal }.thenByDescending { it.level })
    }

    private suspend fun accounts(cookie: String, region: ApiRegion): List<Role> {
        val host = if (region == ApiRegion.CHINESE) {
            "https://api-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie"
        } else "https://api-os-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie"
        val data = fetch(host, cookie, region)
        val roles = data.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (i in 0 until roles.length()) {
                val value = roles.optJSONObject(i) ?: continue
                val gameBiz = value.optString("game_biz").lowercase()
                val game = when {
                    gameBiz.startsWith("hk4e_") -> Game.GENSHIN
                    gameBiz.startsWith("hkrpg_") -> Game.STAR_RAIL
                    gameBiz.startsWith("nap_") -> Game.ZZZ
                    gameBiz.startsWith("bh3_") -> Game.HONKAI
                    gameBiz.startsWith("nxx_") -> Game.TOT
                    else -> null
                } ?: continue
                val uid = value.optString("game_uid")
                val accountRegion = when {
                    gameBiz.endsWith("_cn") -> ApiRegion.CHINESE
                    gameBiz.endsWith("_global") -> ApiRegion.OVERSEAS
                    else -> region
                }
                val server = value.optString("region").ifBlank {
                    serverFor(game, uid, accountRegion)
                }
                if (uid.isNotBlank() && server.isNotBlank() &&
                    none { it.game == game && it.uid == uid && it.region == accountRegion }
                ) {
                    add(
                        Role(
                            game = game,
                            uid = uid,
                            nickname = value.optString("nickname"),
                            server = server,
                            region = accountRegion,
                            level = value.optInt("level", 0)
                        )
                    )
                }
            }
        }
    }

    suspend fun notes(cookie: String, role: Role): DailyNote {
        val endpoint = when (role.game) {
            Game.GENSHIN -> if (role.region == ApiRegion.CHINESE) {
                "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/dailyNote"
            } else "https://sg-public-api.hoyolab.com/event/game_record/genshin/api/dailyNote"
            Game.STAR_RAIL -> if (role.region == ApiRegion.CHINESE) {
                "https://api-takumi-record.mihoyo.com/game_record/app/hkrpg/api/note"
            } else "https://bbs-api-os.hoyolab.com/game_record/hkrpg/api/note"
            Game.ZZZ -> if (role.region == ApiRegion.CHINESE) {
                "https://api-takumi-record.mihoyo.com/event/game_record_zzz/api/zzz/note"
            } else "https://sg-act-public-api.hoyolab.com/event/game_record_zzz/api/zzz/note"
            Game.HONKAI -> if (role.region == ApiRegion.CHINESE) {
                "https://api-takumi-record.mihoyo.com/game_record/app/honkai3rd/api/note"
            } else "https://bbs-api-os.hoyolab.com/game_record/honkai3rd/api/note"
            Game.TOT -> throw UnsupportedOperationException("未定事件簿にはリアルタイムノートAPIがありません")
        }
        val data = fetch(
            endpoint,
            cookie,
            role.region,
            mapOf("role_id" to role.uid, "server" to role.server)
        )
        return parseNote(role.game, data, System.currentTimeMillis())
    }

    internal fun parseNote(game: Game, data: JSONObject, fetchedAtEpochMs: Long): DailyNote {
        val note = when (game) {
            Game.GENSHIN -> {
                val tasks = data.optJSONObject("daily_task")
                val done = tasks?.let { daily ->
                    when {
                        daily.has("finished_num") -> daily.optInt("finished_num")
                        daily.has("completed_tasks") -> daily.optInt("completed_tasks")
                        else -> null
                    }
                } ?: data.int("finished_task_num", "completed_commissions")
                val total = (tasks?.let { daily ->
                    when {
                        daily.has("total_num") -> daily.optInt("total_num")
                        daily.has("max_tasks") -> daily.optInt("max_tasks")
                        else -> null
                    }
                } ?: data.int("total_task_num", "max_commissions")).takeIf { it > 0 } ?: 4
                val claimed = tasks?.let { daily ->
                    when {
                        daily.has("is_extra_task_reward_received") ->
                            daily.optBoolean("is_extra_task_reward_received")
                        daily.has("claimed_commission_reward") ->
                            daily.optBoolean("claimed_commission_reward")
                        else -> null
                    }
                } ?: (data.optBoolean("is_extra_task_reward_received") ||
                    data.optBoolean("claimed_commission_reward"))

                val details = buildList {
                    add(
                        Detail(
                            "洞天宝銭",
                            value(data, "current_home_coin", "current_realm_currency") + " / " +
                                value(data, "max_home_coin", "max_realm_currency")
                        )
                    )
                    val expCurrent = data.int("current_expedition_num")
                    val expMax = data.int("max_expedition_num", "max_expeditions")
                    val expeditions = data.optJSONArray("expeditions")
                    var expDone = 0
                    if (expeditions != null) {
                        for (i in 0 until expeditions.length()) {
                            if (expeditions.optJSONObject(i)?.optString("status").equals("Finished", ignoreCase = true)) {
                                expDone++
                            }
                        }
                    }
                    add(Detail("探索派遣", if (expDone > 0) "$expCurrent / $expMax (完了 $expDone)" else "$expCurrent / $expMax"))

                    val discountLimit = data.int("resin_discount_num_limit")
                    if (discountLimit > 0) {
                        add(Detail("週ボス割引", "残 ${data.int("remain_resin_discount_num")} / $discountLimit"))
                    }
                    val transformer = data.optJSONObject("transformer")
                    if (transformer != null && transformer.optBoolean("obtained")) {
                        val rt = transformer.optJSONObject("recovery_time")
                        val status = if (rt?.optBoolean("reached") == true) {
                            "使用可能"
                        } else {
                            val d = rt?.optInt("Day", 0) ?: 0
                            val h = rt?.optInt("Hour", 0) ?: 0
                            if (d > 0) "あと${d}日${h}時間" else "あと${h}時間"
                        }
                        add(Detail("参量物質変化器", status))
                    }
                }

                DailyNote(
                    Progress(data.int("current_resin"), data.int("max_resin")),
                    data.long("resin_recovery_time", "remaining_resin_recovery_time"),
                    Progress(done, total),
                    done >= total && claimed,
                    details,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
            Game.STAR_RAIL -> {
                val train = data.int("current_train_score")
                val maxTrain = data.int("max_train_score")
                val details = buildList {
                    add(Detail("予備開拓力", data.int("current_reserve_stamina").toString()))
                    val expMax = data.int("total_expedition_num")
                    if (expMax > 0) {
                        val expCur = data.int("accepted_epedition_num", "accepted_expedition_num")
                        val expeditions = data.optJSONArray("expeditions")
                        var expDone = 0
                        if (expeditions != null) {
                            for (i in 0 until expeditions.length()) {
                                if (expeditions.optJSONObject(i)?.optString("status").equals("Finished", ignoreCase = true)) {
                                    expDone++
                                }
                            }
                        }
                        add(Detail("依頼派遣", if (expDone > 0) "$expCur / $expMax (完了 $expDone)" else "$expCur / $expMax"))
                    }
                    val rogueMax = data.int("max_rogue_score")
                    if (rogueMax > 0) add(Detail("模擬宇宙", "${data.int("current_rogue_score")} / $rogueMax"))
                    val weeklyMax = data.int("weekly_cocoon_limit")
                    if (weeklyMax > 0) add(Detail("歴戦余韻", "残 ${data.int("weekly_cocoon_cnt")} / $weeklyMax"))
                }
                DailyNote(
                    Progress(data.int("current_stamina"), data.int("max_stamina")),
                    data.long("stamina_recover_time"),
                    Progress(train, maxTrain),
                    maxTrain > 0 && train >= maxTrain,
                    details,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
            Game.ZZZ -> {
                val battery = data.optJSONObject("energy") ?: data.optJSONObject("battery_charge") ?: JSONObject()
                val progress = battery.optJSONObject("progress") ?: battery
                val engagement = data.optJSONObject("vitality") ?: data.optJSONObject("engagement") ?: JSONObject()
                val score = engagement.int("current")
                val maxScore = engagement.int("max")
                val scratch = data.opt("card_sign")
                val scratched = when (scratch) {
                    is String -> scratch == "CardSignDone"
                    is JSONObject -> scratch.optString("card_sign_state") == "CardSignDone"
                    else -> data.optBoolean("scratch_card_completed")
                }
                val store = data.optString("video_store_state").ifBlank {
                    data.optJSONObject("vhs_sale")?.optString("sale_state").orEmpty()
                }
                val details = buildList {
                    add(Detail("スクラッチ", if (scratched) "完了" else "未完了"))
                    add(
                        Detail(
                            "ビデオ屋",
                            when (store) {
                                "SaleStateDone" -> "決算可能"
                                "SaleStateNo" -> "開店前"
                                "SaleStateDoing" -> "営業中"
                                else -> "状況不明"
                            }
                        )
                    )
                    data.optJSONObject("weekly_task")?.let { wt ->
                        val max = wt.int("max_point")
                        if (max > 0) add(Detail("リドゥ週報", "${wt.int("cur_point")} / $max"))
                    }
                    data.optJSONObject("bounty_commission")?.let { bc ->
                        val total = bc.int("total")
                        if (total > 0) add(Detail("懸賞依頼", "${bc.int("num")} / $total"))
                    }
                }
                DailyNote(
                    Progress(progress.int("current"), progress.int("max")),
                    battery.long("restore", "seconds_till_full") ?: progress.long("restore", "seconds_till_full"),
                    Progress(score, maxScore),
                    maxScore > 0 && score >= maxScore,
                    details,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
            Game.HONKAI -> {
                val greedy = data.optJSONObject("greedy_endless") ?: JSONObject()
                val ultra = data.optJSONObject("ultra_endless") ?: JSONObject()
                val arena = data.optJSONObject("battle_field") ?: JSONObject()
                val godWar = data.optJSONObject("god_war") ?: JSONObject()
                DailyNote(
                    Progress(data.int("current_stamina"), data.int("max_stamina")),
                    data.long("stamina_recover_time"),
                    null,
                    null,
                    listOf(
                        Detail("訓練スコア", data.int("current_train_score").toString()),
                        Detail("量子多様体", greedy.int("cur_reward").toString() + " / " + greedy.int("max_reward")),
                        Detail("超弦空間", ultra.int("group_level").toString() + " · " + ultra.int("challenge_score")),
                        Detail("記憶戦場", arena.int("cur_reward").toString() + " / " + arena.int("max_reward")),
                        Detail("往世楽土", godWar.int("cur_reward").toString() + " / " + godWar.int("max_reward"))
                    ),
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
            Game.TOT -> error("unsupported")
        }
        return note.copy(rawFields = flatten(data))
    }

    private fun flatten(value: JSONObject, prefix: String = ""): List<Detail> = buildList {
        val keys = value.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val path = if (prefix.isEmpty()) key else "$prefix.$key"
            addAll(flattenValue(value.opt(key), path))
        }
    }

    private fun flattenValue(value: Any?, path: String): List<Detail> = when (value) {
        is JSONObject -> flatten(value, path)
        is JSONArray -> buildList {
            for (index in 0 until value.length()) {
                addAll(flattenValue(value.opt(index), "$path[$index]"))
            }
        }
        null, JSONObject.NULL -> emptyList()
        else -> listOf(Detail(path, value.toString()))
    }

    private suspend fun fetch(
        baseUrl: String,
        cookie: String,
        region: ApiRegion,
        params: Map<String, String> = emptyMap()
    ): JSONObject {
        val url = ApiUrlComposer.compose(baseUrl, "", params)
        val ds = if (region == ApiRegion.OVERSEAS) {
            HttpEngine.overseasDynamicSecret()
        } else {
            HttpEngine.chineseDynamicSecret("", params)
        }
        val response = HttpEngine.execute(
            url = url.toString(),
            method = "GET",
            headers = mapOf(
                "Cookie" to cookie,
                "User-Agent" to HttpEngine.USER_AGENT,
                "Referer" to if (region == ApiRegion.CHINESE) "https://bbs.mihoyo.com/" else "https://www.hoyolab.com/",
                "Accept" to "application/json",
                "x-rpc-language" to language,
                "x-rpc-lang" to language,
                "x-rpc-client_type" to "5",
                "x-rpc-app_version" to if (region == ApiRegion.CHINESE) "2.11.1" else "1.5.0",
                "DS" to ds
            )
        )
        if (response.code !in 200..299) throw HoYoApiException("HTTP ${response.code}", httpStatus = response.code)
        val root = JSONObject(response.body)
        mergeSetCookies(cookie, response.headers)
        val code = root.optInt("retcode", root.optInt("code", 0))
        if (code != 0) {
            throw HoYoApiException(
                root.optString("message").ifBlank { "通信エラー" } + " ($code)", code
            )
        }
        return root.optJSONObject("data") ?: JSONObject()
    }

    private fun mergeSetCookies(cookie: String, headers: Map<String?, List<String>>?) {
        val accepted = setOf(
            "ltuid", "ltoken", "ltuid_v2", "ltoken_v2", "ltmid_v2",
            "account_id", "account_id_v2", "account_mid_v2", "cookie_token",
            "cookie_token_v2", "stoken", "stoken_v2", "login_ticket",
            "login_ticket_token", "e_nap_token", "e_hkrpg_token", "e_lrsag"
        )
        val merged = linkedMapOf<String, String>()
        cookie.split(';').forEach { part ->
            val index = part.indexOf('=')
            if (index > 0) {
                val name = part.substring(0, index).trim()
                val value = part.substring(index + 1).trim()
                if (name in accepted && value.isNotEmpty()) merged[name] = value
            }
        }
        headers.orEmpty().filterKeys { it.equals("set-cookie", ignoreCase = true) }
            .values.flatten().forEach { header ->
                val part = header.substringBefore(';').trim()
                val index = part.indexOf('=')
                if (index > 0) {
                    val name = part.substring(0, index).trim()
                    val value = part.substring(index + 1).trim()
                    if (name in accepted) {
                        if (value.isEmpty()) merged.remove(name) else merged[name] = value
                    }
                }
            }
        val updated = merged.entries.joinToString("; ") { it.key + "=" + it.value }
        if (updated.isNotBlank() && updated != cookie) onCookieUpdate?.invoke(updated)
    }

    private fun dynamicSecret(region: ApiRegion, params: Map<String, String>): String {
        val timestamp = System.currentTimeMillis() / 1000
        val random = SecureRandom()
        val nonce: String
        val seed: String
        if (region == ApiRegion.OVERSEAS) {
            val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
            nonce = buildString { repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) } }
            seed = "salt=6s25p5ox5y14umn1p61aqyyvbvvl3lrt&t=$timestamp&r=$nonce"
        } else {
            nonce = (100001 + random.nextInt(100000)).toString()
            val query = params.toSortedMap().entries.joinToString("&") { it.key + "=" + it.value }
            seed = "salt=xV8v4Qu54lUKrEYFZkJhB8cuOh9Asafs&t=$timestamp&r=$nonce&b=&q=$query"
        }
        val hash = MessageDigest.getInstance("MD5").digest(seed.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return "$timestamp,$nonce,$hash"
    }

    private fun serverFor(game: Game, uid: String, region: ApiRegion): String {
        val prefix = uid.firstOrNull()
        return when (game) {
            Game.GENSHIN -> if (region == ApiRegion.CHINESE) {
                when (prefix) {
                    '5' -> "cn_qd01"
                    '1', '2', '3' -> "cn_gf01"
                    else -> ""
                }
            } else when (prefix) {
                '6' -> "os_usa"
                '7' -> "os_euro"
                '8', '1' -> "os_asia"
                '9' -> "os_cht"
                else -> ""
            }
            Game.STAR_RAIL -> if (region == ApiRegion.CHINESE) {
                when (prefix) {
                    '5' -> "prod_qd_cn"
                    '1', '2' -> "prod_gf_cn"
                    else -> ""
                }
            } else when (prefix) {
                '6' -> "prod_official_usa"
                '7' -> "prod_official_eur"
                '8' -> "prod_official_asia"
                '9' -> "prod_official_cht"
                else -> ""
            }
            Game.ZZZ -> if (region == ApiRegion.CHINESE) {
                if (uid.length == 8) "prod_gf_cn" else ""
            } else when {
                uid.startsWith("10") -> "prod_gf_us"
                uid.startsWith("13") -> "prod_gf_jp"
                uid.startsWith("15") -> "prod_gf_eu"
                uid.startsWith("17") -> "prod_gf_sg"
                else -> ""
            }
            Game.HONKAI -> if (region == ApiRegion.CHINESE) "cn01" else "overseas01"
            Game.TOT -> if (region == ApiRegion.CHINESE) "prod_gf_cn" else "prod_official"
        }
    }

    private fun value(o: JSONObject, vararg keys: String): String = keys.firstNotNullOfOrNull {
        o.opt(it)?.takeUnless { raw -> raw == JSONObject.NULL }?.toString()
    } ?: "—"

    private fun JSONObject.int(vararg keys: String): Int = keys.firstNotNullOfOrNull {
        opt(it)?.toString()?.toIntOrNull()
    } ?: 0

    private fun JSONObject.long(vararg keys: String): Long? = keys.firstNotNullOfOrNull {
        opt(it)?.toString()?.toLongOrNull()
    }
}
