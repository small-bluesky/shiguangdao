package com.shiguangdao.server.mvp

import com.shiguangdao.shared.MemoryKind
import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.config.SolverConfig

/** 记忆在规则层的最小视图 */
data class MemFact(val id: Long, val kind: MemoryKind, val value: String?)

/** 记忆转出的排程参数；usedIds 只含真正改变了参数的记忆 */
data class MemoryParams(val stepCap: Int?, val dayStartMinutes: Int?, val usedIds: List<Long>, val pace: Pace? = null)

/**
 * 规则层（纯函数，单测覆盖）：大模型只抽取和改写，取值全在这里定。
 */
object Rules {

    /**
     * 记忆 → solver 参数：
     * - STEP_CAP：多条取最严（最小）；比节奏默认档还严才算用上；
     * - START_TIME：多条取最晚；晚于节奏默认起点才算用上。
     */
    fun memoryParams(memories: List<MemFact>, pace: Pace): MemoryParams {
        val used = mutableListOf<Long>()
        val caps = memories.filter { it.kind == MemoryKind.STEP_CAP }
            .mapNotNull { m -> m.value?.toIntOrNull()?.let { m to it } }
        val defaultCap = SolverConfig.STEP_CAP_DEFAULT.getValue(pace)
        val tightest = caps.minByOrNull { it.second }
        val stepCap = tightest?.takeIf { it.second < defaultCap }?.also { used += it.first.id }?.second

        val starts = memories.filter { it.kind == MemoryKind.START_TIME }
            .mapNotNull { m -> m.value?.let { parseHhmm(it) }?.let { m to it } }
        val budgetStart = SolverConfig.DAY_BUDGET.getValue(pace).first
        val latest = starts.maxByOrNull { it.second }
        val dayStart = latest?.takeIf { it.second > budgetStart }?.also { used += it.first.id }?.second
        // “逛到中午容易累，下午留空”这类节奏记忆（value=EASY）：正常、暴走都降到轻松档
        val easy = memories.firstOrNull { it.kind == MemoryKind.OTHER && it.value == "EASY" }?.takeIf { pace != Pace.EASY }?.also { used += it.id }
        return MemoryParams(stepCap, dayStart, used, if (easy != null) Pace.EASY else null)
    }

    /** “走太多/有点赶” → 步数上限 = 本趟单日最多步数 × 0.8，向下取整到千（最少 1000） */
    fun stepCapFromTrip(maxDaySteps: Int): Int = maxOf(1000, (maxDaySteps * 0.8).toInt() / 1000 * 1000)

    fun paceTooMuch(answer: String): Boolean =
        Regex("赶|走太多|走得多|太累|累|腿").containsMatchIn(answer) && !Regex("不赶|不累").containsMatchIn(answer)

    /** 回答里给了时间就用它；只说“起不来/别太早”就定 10:00 */
    fun startTimeFrom(answer: String): String? {
        Regex("""(\d{1,2})\s*[:：点]\s*(\d{2}|半)?""").find(answer)?.let { m ->
            val h = m.groupValues[1].toInt()
            val mm = when (val g = m.groupValues[2]) { "" -> 0; "半" -> 30; else -> g.toInt() }
            if (h in 5..14 && mm in 0..59) return "%02d:%02d".format(h, mm)
        }
        if (Regex("起不来|起不早|睡懒觉|别太早|别排太早|晚点出门|晚一点").containsMatchIn(answer)) return "10:00"
        return null
    }

    fun parseHhmm(s: String): Int? {
        val m = Regex("""^(\d{1,2}):(\d{2})$""").find(s.trim()) ?: return null
        return m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
    }

    /** 记忆文案：一天别超过 1.4 万步 */
    fun stepCapText(cap: Int): String {
        val wan = cap / 10000.0
        val s = if (cap % 10000 == 0) "${cap / 10000}" else "%.1f".format(wan).trimEnd('0').trimEnd('.')
        return "一天别超过 $s 万步"
    }

    /** 记忆文案：第一站别早于 10 点 / 10:30 */
    fun startTimeText(hhmm: String): String {
        val (h, m) = hhmm.split(":")
        return if (m == "00") "第一站别早于 ${h.toInt()} 点" else "第一站别早于 ${h.toInt()}:$m"
    }

    /** 同 scope 同 kind 新的覆盖旧的；兴趣、吃、其他是列表型，多条并存 */
    fun supersedes(kind: MemoryKind): Boolean =
        kind !in setOf(MemoryKind.INTEREST, MemoryKind.FOOD, MemoryKind.OTHER)

    /** 六种跳过原因码 → 中文 */
    fun skipText(reason: SkipReason): String = when (reason) {
        SkipReason.TIME -> "时间排不下"
        SkipReason.SUNSET -> "赶不上日落"
        SkipReason.CLOSED -> "那天不开门"
        SkipReason.STEPS -> "超出每天步数上限"
        SkipReason.FAR -> "离其他站太远"
        SkipReason.SEASON -> "这个月份不合适"
    }

    /** 选城打分：都想去 ×3 + 想去总数 + 兴趣记忆命中 */
    fun cityScore(bothWant: Int, wantTotal: Int, interestHits: Int): Int = bothWant * 3 + wantTotal + interestHits

    /** 兴趣记忆与城市收藏的命中：记忆里的关键词对上该城收藏的类型或名字 */
    fun interestHit(memoryText: String, kinds: Set<String>, names: List<String>): Boolean {
        val t = memoryText.lowercase()
        if (Regex("citywalk|溜达|逛|街").containsMatchIn(t) && "街区" in kinds) return true
        if (Regex("吃|小吃|美食|饭").containsMatchIn(t) && "美食" in kinds) return true
        if (Regex("拍|机位|照片").containsMatchIn(t) && "机位" in kinds) return true
        if (Regex("博物|历史|展").containsMatchIn(t) && names.any { it.contains("博物") }) return true
        if (Regex("日出|日落|看山").containsMatchIn(t) && "景区" in kinds) return true
        return false
    }

    /** 从上海出发的路程提示（规则表） */
    val TRAVEL_FROM_SHANGHAI: Map<Int, String> = mapOf(
        320100 to "高铁最快 1 小时",
        610100 to "飞机约 2.5 小时",
        810000 to "飞机约 2.5 小时",
        330100 to "高铁最快 45 分钟",
        320500 to "高铁最快 25 分钟",
    )
}
