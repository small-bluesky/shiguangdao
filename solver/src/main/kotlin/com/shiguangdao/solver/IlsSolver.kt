package com.shiguangdao.solver

import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.TripStop
import com.shiguangdao.shared.WantOwner
import com.shiguangdao.shared.config.SolverConfig
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ILS 求解器（T3.1.2），照 Vansteenwegen 等 (2009) 的 TOPTW 解法加步数约束（技术文档 6.2）：
 * 1. 插入：对每个未排点找所有可行插入位（时间窗用 Wait/MaxShift 增量判断，再查当天步数与余量），
 *    取「得分² ÷ 增加的时间」最大的插入，直到插不进；
 * 2. 扰动：每条路线从第 p 个位置起连续删掉 k 个点，p 每轮递增、k 每 (最长路线+1) 轮递增（上限 4）；
 * 3. 停止：连续 150 轮没改进，或用时达到限时（排程 2 秒 / 改程暖启动 1 秒）。
 * 纯函数无 IO，eval 可直调（design §2.1.2）。
 */
class IlsSolver : TripSolver {

    override fun solve(request: SolveRequest): SolveResult =
        runIls(request, warmStart = null, timeLimitMs = SolverConfig.SOLVE_TIME_LIMIT_MS)

    override fun solveWarm(request: SolveRequest, previous: SolveResult): SolveResult =
        runIls(request, warmStart = previous, timeLimitMs = SolverConfig.WARM_START_TIME_LIMIT_MS)

    // ---- 内部解表示 ----

    /** 一条路线 + 时刻表缓存（Wait/MaxShift 增量检查的依据；每次变更后 recompute） */
    internal class RRoute(
        val dayIdx: Int,
        val day: ToptwDay,
        val seq: MutableList<Int>,
    ) {
        var arrive = IntArray(0)
        var leave = IntArray(0)
        /** 等待：到达早于窗口起点的等待量（吸收后续延迟） */
        var wait = IntArray(0)
        /** 实际使用窗口的终点 */
        var winEnd = IntArray(0)
        /** 到达最多可推迟多少而不破坏本站及后续（MaxShift，Vansteenwegen 2009） */
        var maxShift = IntArray(0)
        var endLeave = 0
        var totalWalkMeters = 0
        var fixedSteps = 0

        /** 重算时刻表；false = 路线不可行（某站窗口赶不上或缺腿） */
        fun recompute(inst: ToptwInstance): Boolean {
            val n = seq.size
            arrive = IntArray(n)
            leave = IntArray(n)
            wait = IntArray(n)
            winEnd = IntArray(n)
            maxShift = IntArray(n)
            var prevLeave = day.startMinutes
            var prevNode = -1
            totalWalkMeters = 0
            fixedSteps = 0
            for (i in 0 until n) {
                val node = inst.nodes[seq[i]]
                val travel = if (prevNode >= 0) inst.travelMinutes[prevNode][node.index] else 0
                if (prevNode >= 0 && travel >= ToptwBuilder.UNREACHABLE) return false
                val walk = if (prevNode >= 0) inst.travelWalkMeters[prevNode][node.index] else 0
                val windows = node.windows[day.day]
                if (windows.isNullOrEmpty()) return false
                val earliest = prevLeave + travel
                // Wait：到达早于窗口起点则等待；取第一个赶得上的窗口
                val w = windows.firstOrNull { it.last >= earliest } ?: return false
                val a = max(earliest, w.first)
                arrive[i] = a
                wait[i] = a - earliest
                leave[i] = a + node.stayMinutes
                winEnd[i] = w.last
                totalWalkMeters += walk
                fixedSteps += node.fixedSteps
                prevLeave = leave[i]
                prevNode = node.index
            }
            endLeave = if (n == 0) day.startMinutes else leave[n - 1]
            // MaxShift 自尾向头：本站窗口余量 ∩ 下一站等待可吸收的量
            for (i in n - 1 downTo 0) {
                var ms = winEnd[i] - arrive[i]
                if (i < n - 1) ms = min(ms, wait[i + 1] + maxShift[i + 1])
                maxShift[i] = ms
            }
            return true
        }
    }

    internal class Solution(val routes: List<RRoute>) {
        val scheduled: MutableSet<Int> = routes.flatMapTo(mutableSetOf()) { it.seq }
    }

    private class Move(
        val routeIdx: Int,
        val pos: Int,
        val node: Int,
        val ratio: Double,
        val added: Int,
        /** 纯车程增量（不含停留；FAR 判定与换法文案「多绕 N 分钟车程」用） */
        val detour: Int,
    )

    // ---- 主流程 ----

    private fun runIls(request: SolveRequest, warmStart: SolveResult?, timeLimitMs: Long): SolveResult {
        val inst = ToptwBuilder.build(request)
        val t0 = System.nanoTime()
        val deadline = t0 + timeLimitMs * 1_000_000

        var best = buildInitial(inst, warmStart)
        var bestScore = totalScore(best, inst)

        var seg = 0
        var noImprove = 0
        while (noImprove < SolverConfig.PERTURB_NO_IMPROVE_ROUNDS && System.nanoTime() < deadline) {
            val maxLen = best.routes.maxOfOrNull { it.seq.size } ?: 0
            // p 每轮递增（到尾回绕）；k 在 p 扫满一轮后递增，上限 4（初值，内测中调）
            val p = seg % (maxLen + 1)
            val k = 1 + (seg / (maxLen + 1)) % 4
            val cur = perturb(best, inst, p, k)
            greedyInsert(cur, inst, deadline)
            val s = totalScore(cur, inst)
            if (s > bestScore) {
                best = cur
                bestScore = s
                noImprove = 0
            } else {
                noImprove++
            }
            seg++
        }
        // 公平（技术文档 6.2 第 4 条）：拿到最好解后做单人想去的点互换
        best = fairSwap(best, inst)
        // 规则校验（技术文档 6.3）：逐站再查一遍，违反移出，对空档重插直到全过
        val outcome = validateAndRepair(best, inst, request)
        best = outcome.solution
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000
        val result = toResult(best, inst, request, elapsedMs, outcome.violations)
        return result.copy(
            violations = outcome.violations,
            r6Defects = outcome.r6Defects,
            swaps = swapSuggestions(best, inst),
        )
    }

    /** 初始解：空路线；改程时用旧解暖启动（不可行的站逐个丢弃） */
    private fun buildInitial(inst: ToptwInstance, warmStart: SolveResult?): Solution {
        val routes = inst.days.mapIndexed { i, d -> RRoute(i, d, mutableListOf()) }
        if (warmStart != null) {
            val bySpot = inst.nodes.withIndex().associate { (i, n) -> n.spotId to i }
            for ((day, stops) in warmStart.stops.groupBy { it.day }) {
                val route = routes.getOrNull(day - 1) ?: continue
                for (stop in stops.sortedBy { it.seq }) {
                    val idx = bySpot[stop.spotId] ?: continue
                    route.seq.add(idx)
                    if (!route.recompute(inst)) route.seq.removeAt(route.seq.size - 1)
                }
            }
        }
        return Solution(routes)
    }

    /** 扰动：每条路线从位置 p 起连续删 k 个点（删点只会让时刻表更宽松，重算必可行） */
    private fun perturb(best: Solution, inst: ToptwInstance, p: Int, k: Int): Solution {
        val routes = best.routes.map { r ->
            val cut = minOf(p, r.seq.size)
            val del = minOf(k, r.seq.size - cut)
            val newSeq = ArrayList<Int>(r.seq.size)
            newSeq.addAll(r.seq.subList(0, cut))
            newSeq.addAll(r.seq.subList(cut + del, r.seq.size))
            val rr = RRoute(r.dayIdx, r.day, newSeq)
            rr.recompute(inst)
            rr
        }
        return Solution(routes)
    }

    /** 贪心插入：每轮取「得分² ÷ 增加时间」最大的可行插入，直到无可插入或到限时；excluded 为修复移出黑名单 */
    private fun greedyInsert(
        sol: Solution,
        inst: ToptwInstance,
        deadline: Long,
        excluded: Set<Int> = emptySet(),
    ) {
        while (System.nanoTime() < deadline) {
            var bestMove: Move? = null
            for (u in inst.nodes.indices) {
                if (u in sol.scheduled || u in excluded) continue
                for (r in sol.routes.indices) {
                    val route = sol.routes[r]
                    if (inst.nodes[u].windows[route.day.day].isNullOrEmpty()) continue
                    for (pos in 0..route.seq.size) {
                        val m = tryInsert(sol, inst, r, pos, u) ?: continue
                        if (bestMove == null || m.ratio > bestMove.ratio) bestMove = m
                    }
                }
            }
            val mv = bestMove ?: return
            val route = sol.routes[mv.routeIdx]
            route.seq.add(mv.pos, mv.node)
            route.recompute(inst)
            sol.scheduled.add(mv.node)
        }
    }

    /**
     * 插入可行性增量检查（Wait/MaxShift + 步数 R3 + 余量 R4）：
     * - 本站：到达（早到则 Wait 到窗口起点）≤ 窗口终点；
     * - 后续：给下一站带来的延迟 ≤ 该站 MaxShift（等待吸收 + 后续窗口余量）；
     * - 当天步数 ≤ 上限；结束时间 ≤ 余量 cap（用延迟上界保守估计）。
     */
    private fun tryInsert(sol: Solution, inst: ToptwInstance, routeIdx: Int, pos: Int, u: Int): Move? {
        val route = sol.routes[routeIdx]
        val node = inst.nodes[u]
        val prevLeave = if (pos > 0) route.leave[pos - 1] else route.day.startMinutes
        val prevNode = if (pos > 0) route.seq[pos - 1] else -1
        val prevTravel = if (prevNode >= 0) inst.travelMinutes[prevNode][u] else 0
        if (prevNode >= 0 && prevTravel >= ToptwBuilder.UNREACHABLE) return null
        val nextNode = route.seq.getOrNull(pos)
        val nextTravel = if (nextNode != null) inst.travelMinutes[u][nextNode] else 0
        if (nextNode != null && nextTravel >= ToptwBuilder.UNREACHABLE) return null
        val prevNextTravel = if (prevNode >= 0 && nextNode != null) {
            inst.travelMinutes[prevNode][nextNode]
        } else {
            0
        }
        val walkPrev = if (prevNode >= 0) inst.travelWalkMeters[prevNode][u] else 0
        val walkNext = if (nextNode != null) inst.travelWalkMeters[u][nextNode] else 0
        val walkPrevNext = if (prevNode >= 0 && nextNode != null) {
            inst.travelWalkMeters[prevNode][nextNode]
        } else {
            0
        }

        var best: Move? = null
        for (w in node.windows[route.day.day]!!) {
            val a = max(prevLeave + prevTravel, w.first)
            if (a > w.last) continue
            val leaveU = a + node.stayMinutes
            val endNew: Int
            if (nextNode != null) {
                val extraNext = max(0, leaveU + nextTravel - route.arrive[pos])
                if (extraNext > route.maxShift[pos]) continue
                // 尾站延迟 ≤ extraNext（等待只会吸收更多），保守用上界
                endNew = route.endLeave + extraNext
            } else {
                endNew = leaveU
            }
            if (endNew > inst.endCaps[routeIdx]) continue // R4 余量
            // R3 步数：步行米数 × 1.4 + 每站固定步数
            val steps = ((route.totalWalkMeters + walkPrev + walkNext - walkPrevNext) *
                SolverConfig.STEPS_PER_METER).roundToInt() + route.fixedSteps + node.fixedSteps
            if (steps > route.day.stepCap) continue
            val added = max(1, leaveU + nextTravel - (prevLeave + prevNextTravel))
            val ratio = node.score.toDouble() * node.score / added
            if (best == null || ratio > best.ratio) {
                best = Move(routeIdx, pos, u, ratio, added, prevTravel + nextTravel - prevNextTravel)
            }
        }
        return best
    }

    private fun totalScore(sol: Solution, inst: ToptwInstance): Int =
        sol.scheduled.sumOf { inst.nodes[it].score }

    // ---- 公平交换（T3.1.3，F4-R10：Kozak 2010、Masthoff 2004）----

    /** 两人各自排进的单人点数（都想去不计差） */
    private fun counts(sol: Solution, inst: ToptwInstance): Pair<Int, Int> {
        var me = 0
        var partner = 0
        for (idx in sol.scheduled) {
            when (inst.nodes[idx].want) {
                WantOwner.ME -> me++
                WantOwner.PARTNER -> partner++
                else -> Unit
            }
        }
        return me to partner
    }

    /**
     * 公平交换：把「多的一方」已排的单人点换成「少的一方」未排的单人点，
     * 总分不降且两人点数差变小才换；换不动即停。在副本上尝试，失败不影响原解。
     */
    private fun fairSwap(sol: Solution, inst: ToptwInstance): Solution {
        var current = sol
        while (true) {
            val (me, partner) = counts(current, inst)
            val diff = maxOf(me, partner) - minOf(me, partner)
            // 差 < 2 时换一次（-1/+1）差不会变小，无交换空间
            if (diff < 2) break
            val removeWant = if (me > partner) WantOwner.ME else WantOwner.PARTNER
            val insertWant = if (me > partner) WantOwner.PARTNER else WantOwner.ME
            val oldScore = totalScore(current, inst)
            var next: Solution? = null
            for (routeIdx in current.routes.indices) {
                for (pos in current.routes[routeIdx].seq.indices) {
                    val nodeIdx = current.routes[routeIdx].seq[pos]
                    if (inst.nodes[nodeIdx].want != removeWant) continue
                    val trial = copySolution(current, inst)
                    trial.routes[routeIdx].seq.removeAt(pos)
                    trial.routes[routeIdx].recompute(inst)
                    trial.scheduled.remove(nodeIdx)
                    if (insertBestNode(trial, inst) { it2 -> inst.nodes[it2].want == insertWant } == null) continue
                    val (me2, partner2) = counts(trial, inst)
                    val newDiff = maxOf(me2, partner2) - minOf(me2, partner2)
                    if (newDiff < diff && totalScore(trial, inst) >= oldScore) {
                        next = trial
                        break
                    }
                }
                if (next != null) break
            }
            if (next == null) break
            current = next
        }
        return current
    }

    private fun copySolution(sol: Solution, inst: ToptwInstance): Solution {
        val routes = sol.routes.map { RRoute(it.dayIdx, it.day, it.seq.toMutableList()) }
        routes.forEach { it.recompute(inst) }
        return Solution(routes)
    }

    // ---- 规则校验与修复（T3.1.4，技术文档 6.3）----

    internal class RepairOutcome(
        val solution: Solution,
        val violations: List<RuleViolation>,
        val r6Defects: List<Long>,
    )

    companion object {
        /** 修复轮数上界（防御：正常 1–3 轮全过） */
        private const val MAX_REPAIR_ROUNDS = 10

        /** 修复阶段重插预算（毫秒） */
        private const val REINSERT_BUDGET_MS = 1000L

        /** FAR 阈值：插进任何一天都要多绕 30 分钟以上（技术文档 6.4） */
        private const val FAR_DETOUR_MINUTES = 30
    }

    /**
     * 逐站再查一遍（R1/R2 站级，R3/R4 天级移出当天得分最低点），违反移出、对空档重插，直到全过；
     * 移出黑名单防止「移出→重插→再移出」振荡。R6 复核：都想去的点在完整解上仍插得进却没排进
     * = 算法缺陷（不修复，只报告，评测计错；solver 无 IO，由 server/eval 记日志）。
     */
    internal fun validateAndRepair(
        sol: Solution,
        inst: ToptwInstance,
        request: SolveRequest,
    ): RepairOutcome {
        val openBySpot = request.candidates.associate { it.spot.id to it.openWindows }
        val removed = mutableSetOf<Int>()
        val violations = mutableListOf<RuleViolation>()
        var round = 0
        while (round++ < MAX_REPAIR_ROUNDS) {
            val toRemove = mutableSetOf<Int>()
            // 站级 R1/R2
            for (r in sol.routes.indices) {
                val route = sol.routes[r]
                for (i in route.seq.indices) {
                    val node = inst.nodes[route.seq[i]]
                    if (node.isSunset && route.day.sunsetMinutes != null &&
                        !RuleChecker.r1SunsetCovered(route.arrive[i], route.leave[i], route.day.sunsetMinutes)
                    ) {
                        if (toRemove.add(route.seq[i])) {
                            violations += RuleViolation(1, node.spotId, SkipReason.SUNSET, route.day.day)
                        }
                    }
                    val dayOpens = openBySpot[node.spotId]?.get(route.day.day)
                    if (!RuleChecker.r2WithinOpen(route.arrive[i], route.leave[i], dayOpens)) {
                        if (toRemove.add(route.seq[i])) {
                            violations += RuleViolation(2, node.spotId, SkipReason.CLOSED, route.day.day)
                        }
                    }
                }
            }
            // 天级 R3/R4：移出当天得分最低的点（R4 未指明对象，取与 R3 一致的策略）
            for (r in sol.routes.indices) {
                val route = sol.routes[r]
                val steps = (route.totalWalkMeters * SolverConfig.STEPS_PER_METER).roundToInt() +
                    route.fixedSteps
                if (!RuleChecker.r3StepsWithin(steps, route.day.stepCap)) {
                    lowestScoreIdx(route, inst)?.let { idx ->
                        if (toRemove.add(idx)) {
                            violations += RuleViolation(3, inst.nodes[idx].spotId, SkipReason.STEPS, route.day.day)
                        }
                    }
                    continue
                }
                if (!RuleChecker.r4EndWithin(route.endLeave, inst.endCaps[r])) {
                    lowestScoreIdx(route, inst)?.let { idx ->
                        if (toRemove.add(idx)) {
                            violations += RuleViolation(4, inst.nodes[idx].spotId, SkipReason.TIME, route.day.day)
                        }
                    }
                }
            }
            if (toRemove.isEmpty()) break
            for (route in sol.routes) {
                if (route.seq.removeAll(toRemove)) route.recompute(inst)
            }
            sol.scheduled.removeAll(toRemove)
            removed += toRemove
            // 对剩下的空档再跑一次插入（黑名单不回插）
            greedyInsert(
                sol, inst,
                System.nanoTime() + REINSERT_BUDGET_MS * 1_000_000,
                excluded = removed,
            )
        }
        // R6 复核（黑名单点是被规则移出的，不算缺陷）
        val r6 = mutableListOf<Long>()
        for (u in inst.nodes.indices) {
            if (u in sol.scheduled || u in removed || inst.nodes[u].want != WantOwner.BOTH) continue
            val canFit = sol.routes.indices.any { r ->
                val route = sol.routes[r]
                (0..route.seq.size).any { pos -> tryInsert(sol, inst, r, pos, u) != null }
            }
            if (canFit) r6 += inst.nodes[u].spotId
        }
        return RepairOutcome(sol, violations, r6)
    }

    /** 当天得分最低的点（同分取先排进的，确定性） */
    private fun lowestScoreIdx(route: RRoute, inst: ToptwInstance): Int? =
        route.seq.minByOrNull { inst.nodes[it].score }

    // ---- 换法生成（T3.1.5，F4-R15，技术文档 6.4）----

    /**
     * 没排进且未被规则移出的点细分原因（六种原因码，技术文档 6.4）：
     * 窗口全空 → 日落窗与预算无交集=SUNSET、时段能排但开放时间排不开=CLOSED、否则 TIME；
     * 有窗口但插不进 → 只查时间窗的最优插入多绕 >30 分钟=FAR、否则 TIME。
     */
    private fun refineSkipReason(
        u: Int,
        sol: Solution,
        inst: ToptwInstance,
        request: SolveRequest,
    ): SkipReason {
        val node = inst.nodes[u]
        val candidate = request.candidates.first { it.spot.id == node.spotId }
        if (inst.days.all { node.windows[it.day].isNullOrEmpty() }) {
            // 全天版（忽略开放时间）：最佳时段/日落窗 ∩ 预算 是否有交集
            val daypartFits = inst.days.any { day ->
                val dpWindow = if (node.isSunset) {
                    day.sunsetMinutes?.let { s -> (s - SolverConfig.SUNSET_LEAD_MINUTES)..s }
                } else {
                    candidate.spot.bestTime?.daypart?.let { SolverConfig.DAYPART_WINDOWS[it] }
                }
                if (dpWindow == null) {
                    !node.isSunset // 无时段限制的普通点：窗口空必是开放时间导致
                } else {
                    maxOf(dpWindow.first, day.budget.first) <= minOf(dpWindow.last, day.budget.last)
                }
            }
            return when {
                node.isSunset && !daypartFits -> SkipReason.SUNSET
                daypartFits -> SkipReason.CLOSED
                else -> SkipReason.TIME
            }
        }
        // 有窗口但插不进：只查时间窗（忽略步数/余量）的最优插入，取纯车程增量
        var bestDetour: Int? = null
        for (r in sol.routes.indices) {
            for (pos in 0..sol.routes[r].seq.size) {
                val a = timeOnlyDetour(sol, inst, r, pos, u) ?: continue
                if (bestDetour == null || a < bestDetour) bestDetour = a
            }
        }
        return when {
            bestDetour == null -> SkipReason.TIME
            bestDetour > FAR_DETOUR_MINUTES -> SkipReason.FAR
            else -> SkipReason.TIME
        }
    }

    /** 只查时间窗（Wait/MaxShift）的插入纯车程增量；不可行返回 null（FAR 归因用，忽略步数/余量，不含停留） */
    private fun timeOnlyDetour(sol: Solution, inst: ToptwInstance, routeIdx: Int, pos: Int, u: Int): Int? {
        val route = sol.routes[routeIdx]
        val node = inst.nodes[u]
        val prevLeave = if (pos > 0) route.leave[pos - 1] else route.day.startMinutes
        val prevNode = if (pos > 0) route.seq[pos - 1] else -1
        val prevTravel = if (prevNode >= 0) inst.travelMinutes[prevNode][u] else 0
        if (prevNode >= 0 && prevTravel >= ToptwBuilder.UNREACHABLE) return null
        val nextNode = route.seq.getOrNull(pos)
        val nextTravel = if (nextNode != null) inst.travelMinutes[u][nextNode] else 0
        if (nextNode != null && nextTravel >= ToptwBuilder.UNREACHABLE) return null
        val prevNextTravel = if (prevNode >= 0 && nextNode != null) {
            inst.travelMinutes[prevNode][nextNode]
        } else {
            0
        }
        var best: Int? = null
        for (w in node.windows[route.day.day]!!) {
            val a = max(prevLeave + prevTravel, w.first)
            if (a > w.last) continue
            val leaveU = a + node.stayMinutes
            if (nextNode != null) {
                val extraNext = max(0, leaveU + nextTravel - route.arrive[pos])
                if (extraNext > route.maxShift[pos]) continue
            }
            // 纯车程增量（不含停留；技术文档 6.4「多绕 N 分钟车程」）
            val detour = prevTravel + nextTravel - prevNextTravel
            if (best == null || detour < best) best = detour
        }
        return best
    }

    /**
     * 换法（技术文档 6.4）：对没排进的点，在已排点里找「只有一人想去」的换出点
     * （优先位置未确认的），移出后该点能排进且两人点数差不变大；找不到只写原因（不进 swaps）。
     */
    private fun swapSuggestions(sol: Solution, inst: ToptwInstance): List<SwapSuggestion> {
        val (me, partner) = counts(sol, inst)
        val oldDiff = maxOf(me, partner) - minOf(me, partner)
        val seasonIds = inst.seasonFiltered.toSet()
        val suggestions = mutableListOf<SwapSuggestion>()
        for (u in inst.nodes.indices) {
            if (u in sol.scheduled) continue
            if (inst.nodes[u].spotId in seasonIds) continue // SEASON 点换不进（建模级过滤）
            // 换出候选：已排的单人点，位置未确认的优先
            val candidatesV = sol.routes.flatMap { it.seq }
                .filter { inst.nodes[it].want != WantOwner.BOTH }
                .sortedByDescending { inst.nodes[it].isPending }
            var found: SwapSuggestion? = null
            for (v in candidatesV) {
                if (found != null) break
                val trial = copySolution(sol, inst)
                for (route in trial.routes) {
                    val idx = route.seq.indexOf(v)
                    if (idx >= 0) {
                        route.seq.removeAt(idx)
                        route.recompute(inst)
                        break
                    }
                }
                trial.scheduled.remove(v)
                val move = insertBestNode(trial, inst) { it == u } ?: continue
                val (me2, partner2) = counts(trial, inst)
                val newDiff = maxOf(me2, partner2) - minOf(me2, partner2)
                if (newDiff <= oldDiff) {
                    found = SwapSuggestion(inst.nodes[u].spotId, inst.nodes[v].spotId, move.detour)
                }
            }
            if (found != null) suggestions += found
        }
        return suggestions
    }

    /** 在未排点里找满足条件的点，取「得分²÷增加时间」最优的可行插入执行；返回该次插入 */
    private fun insertBestNode(
        sol: Solution,
        inst: ToptwInstance,
        filter: (Int) -> Boolean,
    ): Move? {
        var bestMove: Move? = null
        for (u in inst.nodes.indices) {
            if (u in sol.scheduled || !filter(u)) continue
            for (r in sol.routes.indices) {
                val route = sol.routes[r]
                if (inst.nodes[u].windows[route.day.day].isNullOrEmpty()) continue
                for (pos in 0..route.seq.size) {
                    val m = tryInsert(sol, inst, r, pos, u) ?: continue
                    if (bestMove == null || m.ratio > bestMove.ratio) bestMove = m
                }
            }
        }
        val mv = bestMove ?: return null
        sol.routes[mv.routeIdx].seq.add(mv.pos, mv.node)
        sol.routes[mv.routeIdx].recompute(inst)
        sol.scheduled.add(mv.node)
        return mv
    }

    // ---- 结果转换 ----

    private fun toResult(
        sol: Solution,
        inst: ToptwInstance,
        request: SolveRequest,
        elapsedMs: Long,
        violations: List<RuleViolation>,
    ): SolveResult {
        val stops = mutableListOf<TripStop>()
        for (r in sol.routes) {
            for (i in r.seq.indices) {
                val node = inst.nodes[r.seq[i]]
                val prevSpotId = if (i > 0) inst.nodes[r.seq[i - 1]].spotId else null
                val leg = if (prevSpotId != null) request.travel.leg(prevSpotId, node.spotId) else null
                // 本站步数 = 入腿步行米数 × 1.4 + 每站固定步数
                val steps = ((leg?.walkMeters ?: 0) * SolverConfig.STEPS_PER_METER).roundToInt() +
                    node.fixedSteps
                stops += TripStop(
                    tripId = 0, // 由 server 侧排程事务回填（T3.2.2）
                    version = 1,
                    day = r.day.day,
                    seq = i + 1,
                    spotId = node.spotId,
                    arrive = fmt(r.arrive[i]),
                    leave = fmt(r.leave[i]),
                    mode = leg?.mode ?: "",
                    stepsEst = steps,
                )
            }
        }
        val scheduledIds = sol.routes.flatMap { it.seq }.mapTo(mutableSetOf()) { inst.nodes[it].spotId }
        val skipped = mutableListOf<Pair<Long, SkipReason>>()
        // R5 排前过滤 → SEASON；被规则移出的按 violations 原因码；其余按 T3.1.5 归因细分
        skipped += inst.seasonFiltered.map { it to SkipReason.SEASON }
        val reasonBySpot: Map<Long, SkipReason> = violations.associate { it.spotId to it.reason }
        skipped += inst.nodes
            .filter { it.spotId !in scheduledIds }
            .map { node ->
                val reason = reasonBySpot[node.spotId] ?: refineSkipReason(node.index, sol, inst, request)
                node.spotId to reason
            }
        return SolveResult(
            stops = stops,
            skipped = skipped,
            elapsedMs = elapsedMs,
            violations = violations,
        )
    }

    private fun fmt(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
}