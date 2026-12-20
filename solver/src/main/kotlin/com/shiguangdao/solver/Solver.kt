package com.shiguangdao.solver

import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.Spot
import com.shiguangdao.shared.TripStop

/** 一天的预算窗口（分钟制，例如 9:00–20:00 = 540–1200） */
data class DayBudget(
    val startMinutes: Int,
    val endMinutes: Int,
    val stepCap: Int,
)

/** 排程输入（T3.1.1 TOPTW 建模骨架，M2 实现） */
data class SolveRequest(
    val days: Int,
    val candidateSpots: List<Spot>,
    val dayBudgets: List<DayBudget>,
)

/** 排程结果：停靠序列 + 没排进的点与原因码 */
data class SolveResult(
    val stops: List<TripStop>,
    val skipped: List<Pair<Long, SkipReason>>,
    val elapsedMs: Long,
)

/**
 * 排程器接口（T3.1.2 由 ILS 实现：插入 → 扰动 → 停机，限时 2 秒；
 * 改程用旧解暖启动限时 1 秒）。
 */
interface TripSolver {
    fun solve(request: SolveRequest): SolveResult
}