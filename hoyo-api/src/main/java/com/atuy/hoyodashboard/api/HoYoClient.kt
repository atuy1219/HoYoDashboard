package com.atuy.hoyodashboard.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class HoYoClient {
    suspend fun dashboard(cookie: String): List<DashboardItem> = coroutineScope {
        accounts(cookie).map { role ->
            async {
                try {
                    DashboardItem(role, notes(cookie, role), null)
                } catch (error: Exception) {
                    DashboardItem(role, null, error.message ?: "取得失敗")
                }
            }
        }.awaitAll()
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
        val startedKeys = mutableSetOf<Pair<Game, String>>()
        if (cachedRoles.isNotEmpty()) {
            cachedRoles.forEach { role ->
                startedKeys += role.game to role.uid
                launch {
                    val item = fetchItem(cookie, role)
                    send(DashboardEvent.ItemUpdated(item))
                }
            }
            val latestRoles = accounts(cookie)
            send(DashboardEvent.RolesSynced(latestRoles))
            latestRoles
                .filter { (it.game to it.uid) !in startedKeys }
                .forEach { role ->
                    launch {
                        val item = fetchItem(cookie, role)
                        send(DashboardEvent.ItemUpdated(item))
                    }
                }
        } else {
            val latestRoles = accounts(cookie)
            send(DashboardEvent.RolesSynced(latestRoles))
            latestRoles.forEach { role ->
                launch {
                    val item = fetchItem(cookie, role)
                    send(DashboardEvent.ItemUpdated(item))
                }
            }
        }
    }

    private suspend fun fetchItem(cookie: String, role: Role): DashboardItem = try {
        DashboardItem(role, notes(cookie, role), null)
    } catch (error: Exception) {
        DashboardItem(role, null, error.message ?: "取得失敗")
    }

    suspend fun accounts(cookie: String): List<Role> {
        val data = fetch("https://api-os-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie", cookie)
        val roles = data.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (i in 0 until roles.length()) {
                val value = roles.optJSONObject(i) ?: continue
                val game = when {
                    value.optString("game_biz").startsWith("hk4e_") -> Game.GENSHIN
                    value.optString("game_biz").startsWith("hkrpg_") -> Game.STAR_RAIL
                    value.optString("game_biz").startsWith("nap_") -> Game.ZZZ
                    else -> null
                } ?: continue
                val uid = value.optString("game_uid")
                val server = value.optString("region").ifBlank { serverFor(game, uid) }
                if (uid.isNotBlank() && server.isNotBlank() && none { it.game == game && it.uid == uid }) {
                    add(Role(game, uid, value.optString("nickname"), server))
                }
            }
        }
    }

    suspend fun notes(cookie: String, role: Role): DailyNote {
        val endpoint = when (role.game) {
            Game.GENSHIN -> "https://sg-public-api.hoyolab.com/event/game_record/genshin/api/dailyNote"
            Game.STAR_RAIL -> "https://bbs-api-os.hoyolab.com/game_record/hkrpg/api/note"
            Game.ZZZ -> "https://sg-act-public-api.hoyolab.com/event/game_record_zzz/api/zzz/note"
        }
        val url = endpoint + "?role_id=" + encode(role.uid) + "&server=" + encode(role.server)
        val data = fetch(url, cookie)
        return parseNote(role.game, data, System.currentTimeMillis())
    }

    internal fun parseNote(game: Game, data: JSONObject, fetchedAtEpochMs: Long): DailyNote {
        val note = when (game) {
            Game.GENSHIN -> {
                val tasks = data.optJSONObject("daily_task")
                val done = tasks?.int("completed_tasks") ?: data.int("finished_task_num", "completed_commissions")
                val total = (tasks?.int("max_tasks") ?: data.int("total_task_num", "max_commissions")).takeIf { it > 0 } ?: 4
                val claimed = data.optBoolean("is_extra_task_reward_received") || data.optBoolean("claimed_commission_reward")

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
                    val expDone = if (expeditions != null) {
                        var count = 0
                        for (i in 0 until expeditions.length()) {
                            val st = expeditions.optJSONObject(i)?.optString("status")
                            if (st.equals("Finished", ignoreCase = true)) count++
                        }
                        count
                    } else 0
                    val expText = if (expDone > 0) "$expCurrent / $expMax (完了 $expDone)" else "$expCurrent / $expMax"
                    add(Detail("探索派遣", expText))

                    val discountLimit = data.int("resin_discount_num_limit")
                    if (discountLimit > 0) {
                        val remainDiscount = data.int("remain_resin_discount_num")
                        add(Detail("週ボス割引", "残 $remainDiscount / $discountLimit"))
                    }
                    val transformer = data.optJSONObject("transformer")
                    if (transformer != null && transformer.optBoolean("obtained")) {
                        val rt = transformer.optJSONObject("recovery_time")
                        val ready = rt?.optBoolean("reached") == true
                        val status = if (ready) {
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
                    resource = Progress(data.int("current_resin"), data.int("max_resin")),
                    secondsUntilFull = data.long("resin_recovery_time", "remaining_resin_recovery_time"),
                    daily = Progress(done, total),
                    dailyCompleted = done >= total && claimed,
                    details = details,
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
                                val st = expeditions.optJSONObject(i)?.optString("status")
                                if (st.equals("Finished", ignoreCase = true)) expDone++
                            }
                        }
                        val expText = if (expDone > 0) "$expCur / $expMax (完了 $expDone)" else "$expCur / $expMax"
                        add(Detail("依頼派遣", expText))
                    }
                    val rogueMax = data.int("max_rogue_score")
                    if (rogueMax > 0) {
                        add(Detail("模擬宇宙", "${data.int("current_rogue_score")} / $rogueMax"))
                    }
                    val weeklyMax = data.int("weekly_cocoon_limit")
                    if (weeklyMax > 0) {
                        add(Detail("歴戦余韻", "残 ${data.int("weekly_cocoon_cnt")} / $weeklyMax"))
                    }
                }
                DailyNote(
                    resource = Progress(data.int("current_stamina"), data.int("max_stamina")),
                    secondsUntilFull = data.long("stamina_recover_time"),
                    daily = Progress(train, maxTrain),
                    dailyCompleted = maxTrain > 0 && train >= maxTrain,
                    details = details,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
            Game.ZZZ -> {
                val battery = data.optJSONObject("battery_charge") ?: JSONObject()
                val engagement = data.optJSONObject("engagement") ?: JSONObject()
                val score = engagement.int("current")
                val maxScore = engagement.int("max")
                val rawStoreState = data.optString("video_store_state")
                val storeState = when (rawStoreState) {
                    "SaleStateDoing" -> "営業中"
                    "SaleStateDone" -> "決算可能"
                    "SaleStateNo" -> "休業中"
                    "" -> "—"
                    else -> rawStoreState
                }
                val details = buildList {
                    add(Detail("スクラッチ", if (data.optBoolean("scratch_card_completed")) "完了" else "未完了"))
                    add(Detail("ビデオ屋", storeState))
                    val weeklyTask = data.optJSONObject("weekly_task")
                    if (weeklyTask != null) {
                        val cur = weeklyTask.int("cur_point")
                        val max = weeklyTask.int("max_point")
                        if (max > 0) add(Detail("リドゥ週報", "$cur / $max"))
                    }
                    val bounty = data.optJSONObject("bounty_commission")
                    if (bounty != null) {
                        val total = bounty.int("total")
                        if (total > 0) add(Detail("懸賞依頼", "${bounty.int("num")} / $total"))
                    }
                }
                DailyNote(
                    resource = Progress(battery.int("current"), battery.int("max")),
                    secondsUntilFull = battery.long("seconds_till_full"),
                    daily = Progress(score, maxScore),
                    dailyCompleted = maxScore > 0 && score >= maxScore,
                    details = details,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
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

    private suspend fun fetch(url: String, cookie: String): JSONObject {
        val response = HttpEngine.execute(
            url = url,
            method = "GET",
            headers = mapOf(
                "Cookie" to cookie,
                "User-Agent" to HttpEngine.USER_AGENT,
                "Referer" to "https://www.hoyolab.com/",
                "Accept" to "application/json",
                "x-rpc-language" to "ja-jp",
                "x-rpc-lang" to "ja-jp",
                "x-rpc-client_type" to "5",
                "x-rpc-app_version" to "1.5.0",
                "DS" to HttpEngine.overseasDynamicSecret()
            )
        )
        if (response.code !in 200..299) throw HoYoApiException("HTTP ${response.code}")
        val root = JSONObject(response.body)
        val code = root.optInt("retcode")
        if (code != 0) throw HoYoApiException("${root.optString("message", "API error")} ($code)")
        return root.optJSONObject("data") ?: JSONObject()
    }

    private fun serverFor(game: Game, uid: String): String {
        return when (game) {
            Game.GENSHIN -> when (uid.firstOrNull()) {
                '6' -> "os_usa"
                '7' -> "os_euro"
                '8' -> "os_asia"
                '9' -> "os_cht"
                else -> ""
            }
            Game.STAR_RAIL -> when (uid.firstOrNull()) {
                '6' -> "prod_official_usa"
                '7' -> "prod_official_eur"
                '8' -> "prod_official_asia"
                '9' -> "prod_official_cht"
                else -> ""
            }
            Game.ZZZ -> when {
                uid.startsWith("10") -> "prod_gf_us"
                uid.startsWith("13") -> "prod_gf_jp"
                uid.startsWith("15") -> "prod_gf_eu"
                uid.startsWith("17") -> "prod_gf_sg"
                else -> ""
            }
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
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
