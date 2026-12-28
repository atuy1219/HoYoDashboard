package com.atuy.hoyodashboard.api

enum class ApiRegion { OVERSEAS, CHINESE }

enum class Game(
    val label: String,
    val resource: String,
    val shortLabel: String = label,
    val recoverySecondsPerPoint: Int = 0
) {
    GENSHIN("原神", "天然樹脂", "原神", 480),
    STAR_RAIL("崩壊：スターレイル", "開拓力", "スタレ", 360),
    ZZZ("ゼンレスゾーンゼロ", "バッテリー", "ゼンゼロ", 360),
    HONKAI("崩壊3rd", "体力", "崩壊3rd", 360),
    TOT("未定事件簿", "—", "未定", 0)
}

data class Role(
    val game: Game,
    val uid: String,
    val nickname: String,
    val server: String,
    val region: ApiRegion = ApiRegion.OVERSEAS,
    val level: Int = 0
) {
    val serverLabel: String
        get() = when (server) {
            "os_asia", "prod_official_asia" -> "Asia"
            "os_usa", "prod_official_usa", "prod_gf_us" -> "America"
            "os_euro", "prod_official_eur", "prod_gf_eu" -> "Europe"
            "os_cht", "prod_official_cht" -> "TW/HK/MO"
            "prod_gf_jp" -> "Asia / JP"
            "prod_gf_sg" -> "TW/HK/MO"
            "cn_gf01", "prod_gf_cn", "cn01" -> "中国(官服)"
            "cn_qd01", "prod_qd_cn" -> "中国(B服)"
            "overseas01" -> "Overseas"
            else -> server
        }
}

data class Progress(val current: Int, val maximum: Int) {
    val fraction: Float get() = if (maximum > 0) (current.toFloat() / maximum).coerceIn(0f, 1f) else 0f
}

data class Detail(val name: String, val value: String)

data class DailyNote(
    val resource: Progress,
    val secondsUntilFull: Long?,
    val daily: Progress?,
    val dailyCompleted: Boolean?,
    val details: List<Detail> = emptyList(),
    val rawFields: List<Detail> = emptyList(),
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
) {
    /**
     * Estimates the live resource value and remaining recovery time at [nowEpochMs]
     * using the game's fixed stamina recovery interval, enabling instant accurate display
     * from cached data before network refresh completes.
     */
    fun estimatedAt(nowEpochMs: Long, recoverySecondsPerPoint: Int): DailyNote {
        val remaining = secondsUntilFull ?: return this
        val elapsedSeconds = ((nowEpochMs - fetchedAtEpochMs) / 1000L).coerceAtLeast(0L)
        if (elapsedSeconds == 0L) return this
        val newRemaining = (remaining - elapsedSeconds).coerceAtLeast(0L)
        val estimatedCurrent = if (recoverySecondsPerPoint > 0 && resource.maximum > 0) {
            if (newRemaining == 0L) {
                maxOf(resource.current, resource.maximum)
            } else {
                val pointsLeft = ((newRemaining + recoverySecondsPerPoint - 1) / recoverySecondsPerPoint).toInt()
                (resource.maximum - pointsLeft).coerceIn(resource.current, maxOf(resource.current, resource.maximum))
            }
        } else {
            resource.current
        }
        return copy(
            resource = resource.copy(current = estimatedCurrent),
            secondsUntilFull = newRemaining
        )
    }

    fun fullAtEpochMs(nowEpochMs: Long = fetchedAtEpochMs): Long? {
        val remaining = secondsUntilFull ?: return null
        if (remaining <= 0L) return null
        return nowEpochMs + remaining * 1000L
    }
}

data class DashboardItem(
    val role: Role,
    val note: DailyNote?,
    val error: String?,
    val isRefreshing: Boolean = false
) {
    fun estimatedAt(nowEpochMs: Long): DashboardItem {
        val currentNote = note ?: return this
        return copy(note = currentNote.estimatedAt(nowEpochMs, role.game.recoverySecondsPerPoint))
    }
}

sealed interface DashboardEvent {
    data class RolesSynced(val roles: List<Role>) : DashboardEvent
    data class ItemUpdated(val item: DashboardItem) : DashboardEvent
}

class HoYoApiException(
    message: String,
    val code: Int? = null,
    val httpStatus: Int? = null
) : Exception(message)
