package com.shiguangdao.shared.reminders

/**
 * 提醒规则接口骨架（T1.4.5）：四类触发函数签名，实现在 M3（T4.3.2）。
 * 引擎每日 07:00 对每个空间跑一遍，产出提醒：类型、事实字段、按钮去处、过期时间、去重键。
 */
object ReminderKeys {

    /** 天气：weather:{点}:{日期} */
    fun weather(spotId: Long, date: String) = "weather:$spotId:$date"

    /** 对方新存：partner:{点} */
    fun partner(spotId: Long) = "partner:$spotId"

    /** 存档：archive:{行程} */
    fun archive(tripId: Long) = "archive:$tripId"

    /** 出发前核对（待确认 + 笔记超 12 个月合并一条）：check:{行程} */
    fun preCheck(tripId: Long) = "check:$tripId"
}

/** 天气触发输入（命中点最佳时段；雪/雪后/雾凇/晴/雾规则表见 SolverConfig 与技术文档 7.2） */
data class WeatherInput(
    val spotId: Long,
    val bestWeather: String?,
    val forecast: List<DailyForecast>,
)

data class DailyForecast(val date: String, val dayCode: Int, val nightCode: Int, val minTempC: Double)

/** 触发产出：命中时返回提醒事实，未命中返回 null */
fun interface WeatherTrigger {
    fun check(input: WeatherInput): String?
}

/** 对方新存触发：对方 24 小时内新存且与我存的点同城步行 15 分钟内 */
fun interface PartnerNewTrigger {
    fun check(partnerSpotId: Long, myNearbySpotId: Long?): String?
}

/** 存档触发：行程结束第二天起没存档，最多再提醒 1 次 */
fun interface ArchiveTrigger {
    fun check(tripId: Long, endedDaysAgo: Int, remindedCount: Int): String?
}

/** 出发前核对触发：待确认点 + 已排行程里来源笔记发布/存入超 12 个月的点 */
fun interface PreCheckTrigger {
    fun check(tripId: Long, pendingSpots: List<Long>, staleSpots: List<Long>): String?
}