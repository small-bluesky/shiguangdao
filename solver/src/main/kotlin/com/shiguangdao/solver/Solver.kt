package com.shiguangdao.solver

import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.Spot
import com.shiguangdao.shared.TripStop
import com.shiguangdao.shared.WantOwner
import java.time.LocalDate

/** 开放时间段（分钟制，0:00 起算；如 9:00–16:00 = 540..960） */
data class OpenWindow(val open: Int, val close: Int)

/** 候选点：点位 + 谁想去 + 按天开放时间（高德 opentime_week 由 server 侧转换后传入） */
data class CandidateSpot(
    val spot: Spot,
    val want: WantOwner,
    /** day(1..D) → 当天开放段列表；该天缺失或整体为 null = 全天开放（无营业时间的户外点，技术文档 6.1）；空列表 = 当天闭馆 */
    val openWindows: Map<Int, List<OpenWindow>>? = null,
)

/** 点间一段路程：分钟数 + 步行米数（驾车段 walkMeters=0；步数只累计步行，技术文档 6.1） */
data class Leg(val minutes: Int, val walkMeters: Int, val mode: String = "walk")

/** 路程矩阵（高德距离测量由 server 侧转换后传入；仅本次请求内存使用，不落库，技术文档 6.6） */
class TravelMatrix(private val legs: Map<Long, Map<Long, Leg>>) {
    fun leg(fromSpotId: Long, toSpotId: Long): Leg? = legs[fromSpotId]?.get(toSpotId)

    companion object {
        val EMPTY = TravelMatrix(emptyMap())
    }
}

/** 排程输入（T3.1.1 TOPTW 建模） */
data class SolveRequest(
    val days: Int,                        // 1..3（F4-R2）
    val pace: Pace,
    val startDate: LocalDate,             // 排程首日（日落与季节判断）
    val arriveMinutes: Int,               // 第 1 天到达时间（按家到该城距离估算，行程页可改，F4-R6）
    val candidates: List<CandidateSpot>, // ≤40：该城没去过且勾选参与（F4-R3）
    val travel: TravelMatrix,
    /** 记忆步数上限（F4-R9：两人两个 step_cap 取更严；null = 用节奏默认档） */
    val stepCapOverride: Int? = null,
    /** 记忆出发时间（分钟，如 600 = 10:00）：每天第一站不早于它；null = 用节奏预算起点 */
    val dayStartMinutes: Int? = null,
)

/** 换法建议（F4-R15，技术文档 6.4）：没排进的点 → 换掉这个已排点就能排进；文案由模板层拼 */
data class SwapSuggestion(
    val skipSpotId: Long,
    val swapSpotId: Long,
    /** 换入后多绕的分钟数（FAR 模板「要多绕 N 分钟车程」的 N） */
    val detourMinutes: Int,
)

/** 排程结果：停靠序列 + 没排进的点与原因码 */
data class SolveResult(
    val stops: List<TripStop>,
    val skipped: List<Pair<Long, SkipReason>>,
    val elapsedMs: Long,
    /** 校验修复过程中发生的移出记录（技术文档 6.3；评测计错与日志用） */
    val violations: List<RuleViolation> = emptyList(),
    /** R6 缺陷：都想去的点能排下却没排进（算法缺陷，评测计错；solver 无 IO，由 server/eval 记日志） */
    val r6Defects: List<Long> = emptyList(),
    /** 换法建议（T3.1.5；找不到换法的点只写原因不进此表） */
    val swaps: List<SwapSuggestion> = emptyList(),
)

/** 排程器接口（T3.1.2 由 ILS 实现：插入 → 扰动 → 停机，限时 2 秒；改程暖启动限时 1 秒） */
interface TripSolver {
    fun solve(request: SolveRequest): SolveResult

    /** 改程：用旧解暖启动重跑（F4-R16，限时 1 秒），结果不差于旧解 */
    fun solveWarm(request: SolveRequest, previous: SolveResult): SolveResult
}