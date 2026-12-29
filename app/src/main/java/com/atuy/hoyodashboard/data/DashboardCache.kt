package com.atuy.hoyodashboard.data

import android.content.Context
import com.atuy.hoyodashboard.api.ApiRegion
import com.atuy.hoyodashboard.api.DailyNote
import com.atuy.hoyodashboard.api.DashboardItem
import com.atuy.hoyodashboard.api.Detail
import com.atuy.hoyodashboard.api.Game
import com.atuy.hoyodashboard.api.Progress
import com.atuy.hoyodashboard.api.Role
import org.json.JSONArray
import org.json.JSONObject

data class CachedDashboard(
    val items: List<DashboardItem>,
    val updatedAtEpochMs: Long
)

object DashboardCache {
    private const val PREF_NAME = "dashboard_cache_v1"
    private const val KEY_PAYLOAD = "payload"

    fun read(context: Context): CachedDashboard? {
        val raw = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PAYLOAD, null) ?: return null
        return runCatching { decode(raw) }.getOrNull()
    }

    fun save(context: Context, items: List<DashboardItem>, updatedAtEpochMs: Long = System.currentTimeMillis()) {
        val encoded = encode(CachedDashboard(items, updatedAtEpochMs))
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PAYLOAD, encoded)
            .commit()
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    internal fun encode(snapshot: CachedDashboard): String {
        val root = JSONObject()
        root.put("updatedAt", snapshot.updatedAtEpochMs)
        val array = JSONArray()
        snapshot.items.forEach { item ->
            val obj = JSONObject()
            obj.put("game", item.role.game.name)
            obj.put("uid", item.role.uid)
            obj.put("nickname", item.role.nickname)
            obj.put("server", item.role.server)
            obj.put("region", item.role.region.name)
            obj.put("level", item.role.level)
            if (item.error != null) obj.put("error", item.error)
            item.note?.let { note ->
                val noteObj = JSONObject()
                noteObj.put("resCur", note.resource.current)
                noteObj.put("resMax", note.resource.maximum)
                if (note.secondsUntilFull != null) noteObj.put("secFull", note.secondsUntilFull)
                note.daily?.let { d ->
                    noteObj.put("dailyCur", d.current)
                    noteObj.put("dailyMax", d.maximum)
                }
                if (note.dailyCompleted != null) noteObj.put("dailyDone", note.dailyCompleted)
                noteObj.put("fetchedAt", note.fetchedAtEpochMs)
                val detailsArr = JSONArray()
                note.details.forEach { detail ->
                    detailsArr.put(JSONObject().put("n", detail.name).put("v", detail.value))
                }
                noteObj.put("details", detailsArr)
                obj.put("note", noteObj)
            }
            array.put(obj)
        }
        root.put("items", array)
        return root.toString()
    }

    internal fun decode(raw: String): CachedDashboard {
        val root = JSONObject(raw)
        val updatedAt = root.optLong("updatedAt", 0L)
        val array = root.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val game = runCatching { Game.valueOf(obj.optString("game")) }.getOrNull() ?: continue
                val region = runCatching { ApiRegion.valueOf(obj.optString("region")) }
                    .getOrDefault(ApiRegion.OVERSEAS)
                val role = Role(
                    game = game,
                    uid = obj.optString("uid"),
                    nickname = obj.optString("nickname"),
                    server = obj.optString("server"),
                    region = region,
                    level = obj.optInt("level", 0)
                )
                val error = if (obj.has("error") && !obj.isNull("error")) obj.optString("error") else null
                val noteObj = obj.optJSONObject("note")
                val note = noteObj?.let { n ->
                    val detailsArr = n.optJSONArray("details") ?: JSONArray()
                    val details = buildList {
                        for (j in 0 until detailsArr.length()) {
                            val d = detailsArr.optJSONObject(j) ?: continue
                            add(Detail(d.optString("n"), d.optString("v")))
                        }
                    }
                    val daily = if (n.has("dailyCur") && n.has("dailyMax")) {
                        Progress(n.optInt("dailyCur"), n.optInt("dailyMax"))
                    } else null
                    val dailyDone = if (n.has("dailyDone") && !n.isNull("dailyDone")) {
                        n.optBoolean("dailyDone")
                    } else null
                    val secFull = if (n.has("secFull") && !n.isNull("secFull")) {
                        n.optLong("secFull")
                    } else null
                    DailyNote(
                        resource = Progress(n.optInt("resCur"), n.optInt("resMax")),
                        secondsUntilFull = secFull,
                        daily = daily,
                        dailyCompleted = dailyDone,
                        details = details,
                        rawFields = emptyList(),
                        fetchedAtEpochMs = n.optLong("fetchedAt", updatedAt)
                    )
                }
                add(DashboardItem(role = role, note = note, error = error))
            }
        }
        return CachedDashboard(items = items, updatedAtEpochMs = updatedAt)
    }
}
