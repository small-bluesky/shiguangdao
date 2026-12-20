package com.shiguangdao.solver

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.Spot
import com.shiguangdao.shared.SpotKind
import com.shiguangdao.shared.SpotStatus
import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.Sunset
import com.shiguangdao.shared.WantOwner
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** T3.1.2 验收：插入/扰动/停机行为 + 限时（2s/暖启动 1s）+ 步数/余量约束 */
class IlsSolverTest {

    private val solver = IlsSolver()
    private val startDate = LocalDate.of(2026, 12, 21)

    private fun spot(
        id: Long,
        kind: SpotKind,
        daypart: String? = null,
        months: List<Int>? = null,
        status: SpotStatus = SpotStatus.CONFIRMED,
    ): Spot = Spot(
        id = id,
        spaceId = 1,
        cityAdcode = 230100,
        name = "点$id",
        kind = kind,
        bestTime = if (daypart == null && months == null) {
            null
        } else {
            BestTime(months.orEmpty(), daypart, null)
        },
        status = status,
        poiLng = 126.5,
        poiLat = 45.8,
        createdAt = "2026-12-20",
    )

    /** 手工构造解（T3.1.4 坏解注入用） */
    private fun manualSolution(inst: ToptwInstance, vararg seqByDay: List<Int>): IlsSolver.Solution {
        val routes = inst.days.mapIndexed { i, d ->
            IlsSolver.RRoute(i, d, (seqByDay.getOrNull(i) ?: emptyList<Int>()).toMutableList())
        }
        routes.forEach { it.recompute(inst) }
        return IlsSolver.Solution(routes)
    }

    private fun fullMatrix(
        ids: List<Long>,
        minutes: Int = 10,
        walkMeters: Int = 1000,
        mode: String = "walk",
    ): TravelMatrix = TravelMatrix(
        ids.associate { a -> a to ids.filter { it != a }.associate { b -> b to Leg(minutes, walkMeters, mode) } },
    )

    private fun request(
        vararg candidates: CandidateSpot,
        days: Int = 1,
        pace: Pace = Pace.NORMAL,
        travel: TravelMatrix = TravelMatrix.EMPTY,
        stepCapOverride: Int? = null,
        startDate: LocalDate = this.startDate,
    ): SolveRequest = SolveRequest(
        days = days,
        pace = pace,
        startDate = startDate,
        arriveMinutes = 540,
        candidates = candidates.toList(),
        travel = travel,
        stepCapOverride = stepCapOverride,
    )

    private fun minutesOf(hhmm: String): Int =
        hhmm.substringBefore(":").toInt() * 60 + hhmm.substringAfter(":").toInt()

    // ---- 插入与时刻表 ----

    @Test
    fun `三点全排且时刻表正确`() {
        val ids = listOf(1L, 2L, 3L)
        val result = solver.solve(
            request(
                *ids.map { CandidateSpot(spot(it, SpotKind.PLAY), WantOwner.BOTH) }.toTypedArray(),
                travel = fullMatrix(ids),
            ),
        )
        assertEquals(3, result.stops.size)
        assertEquals(0, result.skipped.size)
        // 9:00 开始，腿 10 分钟，玩停留 60：09:00→10:10→11:20
        assertEquals(listOf("09:00", "10:10", "11:20"), result.stops.map { it.arrive })
        assertEquals(listOf("10:00", "11:10", "12:20"), result.stops.map { it.leave })
        assertEquals(listOf(1, 2, 3), result.stops.map { it.seq })
    }

    @Test
    fun `窗口赶不上的点标CLOSED`() {
        // 开放 9:00–9:20，停留 60 → 到达窗为空；时段能排（全天版非空）→ 归因 CLOSED
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(
                    spot(2, SpotKind.SCENIC), WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 560))),
                ),
            ),
        )
        assertEquals(listOf(1L), result.stops.map { it.spotId })
        assertEquals(listOf(2L to SkipReason.CLOSED), result.skipped)
    }

    @Test
    fun `步数上限限制当天插入`() {
        // 每腿步行 5000m（×1.4=7000 步）+ 每站固定 300；cap=5000 → 只排得下 1 站
        val ids = listOf(1L, 2L, 3L)
        val result = solver.solve(
            request(
                *ids.map { CandidateSpot(spot(it, SpotKind.PLAY), WantOwner.BOTH) }.toTypedArray(),
                travel = fullMatrix(ids, walkMeters = 5000),
                stepCapOverride = 5000,
            ),
        )
        assertEquals(1, result.stops.size)
        assertEquals(2, result.skipped.count { it.second == SkipReason.TIME })
    }

    @Test
    fun `余量限制当天不排满`() {
        // 正常节奏 9:00–20:00，余量 85% → 结束 ≤ 540+561=1101（18:21）
        // 机位停留 30 + 腿 10 → 每站 40 分钟，最多约 14 站，20 个点排不满
        val ids = (1L..20L).toList()
        val result = solver.solve(
            request(
                *ids.map { CandidateSpot(spot(it, SpotKind.PHOTO_SPOT), WantOwner.BOTH) }.toTypedArray(),
                travel = fullMatrix(ids),
            ),
        )
        assertTrue(result.stops.size in 10..19, "应排进一部分但不满 20，实际 ${result.stops.size}")
        assertTrue(result.stops.all { minutesOf(it.leave) <= 1101 }, "结束时间须 ≤ 预算×85%")
    }

    @Test
    fun `都想去优先于单人想去`() {
        // 步数只够 3 站（2 腿×7000+900=14900 ≤ 15000；4 站超）→ 2 个都想去 + 1 个单人
        val ids = listOf(1L, 2L, 3L, 4L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(spot(4, SpotKind.PLAY), WantOwner.ME),
                travel = fullMatrix(ids, walkMeters = 5000),
                stepCapOverride = 15000,
            ),
        )
        assertEquals(3, result.stops.size)
        val scheduled = result.stops.map { it.spotId }.toSet()
        assertTrue(1L in scheduled && 3L in scheduled, "两个都想去（1、3）必须排进，实际 $scheduled")
    }

    @Test
    fun `美食点只排进饭点窗口`() {
        val ids = listOf(1L, 2L, 3L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.FOOD), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.BOTH),
                travel = fullMatrix(ids),
            ),
        )
        val food = result.stops.single { it.spotId == 1L }
        val a = minutesOf(food.arrive)
        // 建模已限制到达窗：午饭 [690,720] 或晚饭 [1050,1080]
        assertTrue(a in 690..720 || a in 1050..1080, "美食到达 $a 须在饭点窗内")
    }

    @Test
    fun `按天闭馆强制行程分散到三天`() {
        val ids = listOf(1L, 2L, 3L)
        val result = solver.solve(
            request(
                CandidateSpot(
                    spot(1, SpotKind.PLAY), WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 1200)), 2 to emptyList(), 3 to emptyList()),
                ),
                CandidateSpot(
                    spot(2, SpotKind.PLAY), WantOwner.BOTH,
                    openWindows = mapOf(2 to listOf(OpenWindow(540, 1200))),
                ),
                CandidateSpot(
                    spot(3, SpotKind.PLAY), WantOwner.BOTH,
                    openWindows = mapOf(3 to listOf(OpenWindow(540, 1200))),
                ),
                days = 3,
                travel = fullMatrix(ids),
            ),
        )
        assertEquals(setOf(1, 2, 3), result.stops.map { it.day }.toSet())
    }

    @Test
    fun `季节过滤的点标SEASON`() {
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY, months = listOf(6)), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
                startDate = LocalDate.of(2026, 12, 21),
            ),
        )
        // 12 月排程：点1（最佳 6 月）被 R5 排前过滤
        assertEquals(listOf(1L to SkipReason.SEASON), result.skipped)
        assertEquals(listOf(2L), result.stops.map { it.spotId })
    }

    // ---- 结果字段 ----

    @Test
    fun `mode与stepsEst按入腿计算`() {
        val ids = listOf(1L, 2L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
                travel = fullMatrix(ids, walkMeters = 800, mode = "drive"),
            ),
        )
        // 顺序由插入比值决定，按 seq 断言：首站无入腿（mode 空、步数=固定 300），第二站按入腿计算
        val first = result.stops.single { it.seq == 1 }
        val second = result.stops.single { it.seq == 2 }
        assertEquals("", first.mode)
        assertEquals(300, first.stepsEst)
        assertEquals("drive", second.mode)
        // 800m × 1.4 = 1120 + 固定 300
        assertEquals(1420, second.stepsEst)
        assertTrue(result.stops.all { Regex("\\d{2}:\\d{2}").matches(it.arrive) })
    }

    // ---- 限时与暖启动（40 点规模）----

    private fun bigRequest(days: Int = 3): SolveRequest {
        val rnd = kotlin.random.Random(42)
        val ids = (1L..40L).toList()
        val legs = ids.associate { a ->
            a to ids.filter { it != a }.associate { b ->
                b to Leg(rnd.nextInt(5, 30), rnd.nextInt(500, 3000))
            }
        }
        return SolveRequest(
            days = days,
            pace = Pace.NORMAL,
            startDate = startDate,
            arriveMinutes = 540,
            candidates = ids.map { CandidateSpot(spot(it, SpotKind.PLAY), WantOwner.BOTH) },
            travel = TravelMatrix(legs),
        )
    }

    @Test
    fun `40点3天限时2秒内出解`() {
        val result = solver.solve(bigRequest())
        assertTrue(result.elapsedMs <= 2100, "限时 2 秒 + 100ms 余量，实际 ${result.elapsedMs}ms")
        assertTrue(result.stops.isNotEmpty(), "40 点规模应能排进若干点")
    }

    @Test
    fun `暖启动限时1秒且不差于旧解`() {
        val req = bigRequest()
        val prev = solver.solve(req)
        val warm = solver.solveWarm(req, prev)
        assertTrue(warm.elapsedMs <= 1100, "暖启动限时 1 秒 + 100ms 余量，实际 ${warm.elapsedMs}ms")
        assertTrue(
            warm.stops.size >= prev.stops.size,
            "暖启动结果不差于旧解（${warm.stops.size} ≥ ${prev.stops.size}）",
        )
    }

    // ---- 公平交换（T3.1.3，F4-R10）----

    @Test
    fun `不对称用例交换后点数差变小且总分不降`() {
        // 步数只够 3 站（2 腿×7000+900=14900 ≤ 15000，4 站超）；ME 4 点 + PARTNER 2 点，
        // 贪心先排满 ME（3:0）→ 公平交换换成 2 ME + 1 PARTNER（差 3 → 1）
        val ids = (1L..6L).toList()
        val result = solver.solve(
            request(
                *ids.map {
                    val want = if (it <= 4) WantOwner.ME else WantOwner.PARTNER
                    CandidateSpot(spot(it, SpotKind.PLAY), want)
                }.toTypedArray(),
                travel = fullMatrix(ids, walkMeters = 5000),
                stepCapOverride = 15000,
            ),
        )
        // 总分不降：单人点 10 分/个，排进点数不变即总分不变
        assertEquals(3, result.stops.size, "交换不减少排进点数（总分不降）")
        val scheduled = result.stops.map { it.spotId }
        val meCnt = scheduled.count { it <= 4 }
        val partnerCnt = scheduled.count { it > 4 }
        assertTrue(partnerCnt >= 1, "少的一方（PARTNER）应至少排进 1 个，实际 $scheduled")
        assertTrue(
            maxOf(meCnt, partnerCnt) - minOf(meCnt, partnerCnt) <= 1,
            "两人单人点数差应 ≤ 1，实际 ME=$meCnt PARTNER=$partnerCnt",
        )
    }

    @Test
    fun `已均衡时不交换`() {
        val ids = listOf(1L, 2L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.PARTNER),
                travel = fullMatrix(ids),
            ),
        )
        assertEquals(2, result.stops.size)
        assertEquals(setOf(1L, 2L), result.stops.map { it.spotId }.toSet())
    }

    @Test
    fun `对方无可插点时保持原解`() {
        // 只有 ME 的点：无对方点可换，保持 3 站 ME
        val ids = (1L..4L).toList()
        val result = solver.solve(
            request(
                *ids.map { CandidateSpot(spot(it, SpotKind.PLAY), WantOwner.ME) }.toTypedArray(),
                travel = fullMatrix(ids, walkMeters = 5000),
                stepCapOverride = 15000,
            ),
        )
        assertEquals(3, result.stops.size)
        assertTrue(result.stops.map { it.spotId }.all { it <= 4L })
    }

    // ---- 规则校验与修复（T3.1.4，技术文档 6.3）----

    @Test
    fun `R1违反被移出标SUNSET`() {
        // 哈尔滨冬至：A（玩，开放从日落前 80 分钟起）把日落点 B 顶到晚于「日落前 30 分钟」到达
        val sunset = Sunset.sunsetMinutes(45.8, 126.5, startDate)!!
        val req = request(
            CandidateSpot(
                spot(1, SpotKind.PLAY), WantOwner.BOTH,
                openWindows = mapOf(1 to listOf(OpenWindow(sunset - 80, sunset + 200))),
            ),
            CandidateSpot(spot(2, SpotKind.PHOTO_SPOT, daypart = "日落"), WantOwner.BOTH),
            travel = fullMatrix(listOf(1L, 2L), minutes = 10, walkMeters = 1000),
        )
        val inst = ToptwBuilder.build(req)
        val sol = manualSolution(inst, listOf(0, 1))
        val outcome = solver.validateAndRepair(sol, inst, req)
        assertEquals(listOf(RuleViolation(1, 2L, SkipReason.SUNSET, 1)), outcome.violations)
        // B 被移出（黑名单不再回插），A 保留
        assertEquals(listOf(0), outcome.solution.routes[0].seq)
        assertTrue(outcome.r6Defects.isEmpty(), "被规则移出的点不算 R6 缺陷")
    }

    @Test
    fun `R3超步移出当天得分最低点`() {
        // 4 站步数 3×7000+4×300=22200 > 15000 → 移出得分最低（ME=10）
        val ids = listOf(1L, 2L, 3L, 4L)
        val req = request(
            CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME),
            CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
            CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.BOTH),
            CandidateSpot(spot(4, SpotKind.PLAY), WantOwner.BOTH),
            travel = fullMatrix(ids, walkMeters = 5000),
            stepCapOverride = 15000,
        )
        val inst = ToptwBuilder.build(req)
        val sol = manualSolution(inst, listOf(0, 1, 2, 3))
        val outcome = solver.validateAndRepair(sol, inst, req)
        assertEquals(listOf(RuleViolation(3, 1L, SkipReason.STEPS, 1)), outcome.violations)
        // 移出 ME 后 3 站 BOTH：2×7000+3×300=14900 ≤ 15000 全过
        assertEquals(listOf(1, 2, 3), outcome.solution.routes[0].seq)
    }

    @Test
    fun `R4超时移出得分最低点并重插不超余量`() {
        // 9 站结束 1160 > 1101（预算 660×85%+540）→ 移出第一个（同分取先排进的）
        val ids = (1L..9L).toList()
        val req = request(
            *ids.map { CandidateSpot(spot(it, SpotKind.PLAY), WantOwner.BOTH) }.toTypedArray(),
            travel = fullMatrix(ids, minutes = 10, walkMeters = 1000),
        )
        val inst = ToptwBuilder.build(req)
        val sol = manualSolution(inst, listOf(0, 1, 2, 3, 4, 5, 6, 7, 8))
        val outcome = solver.validateAndRepair(sol, inst, req)
        assertEquals(listOf(RuleViolation(4, 1L, SkipReason.TIME, 1)), outcome.violations)
        assertEquals(8, outcome.solution.routes[0].seq.size)
        assertTrue(outcome.solution.routes[0].endLeave <= 1101, "修复后结束时间须 ≤ 预算×余量")
    }

    @Test
    fun `R6复核能排下却没排进的都想去点记缺陷`() {
        // 手工只排 A：B 可行却没排 → R6 缺陷（不修复，只报告）
        val ids = listOf(1L, 2L)
        val req = request(
            CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.BOTH),
            CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
            travel = fullMatrix(ids),
        )
        val inst = ToptwBuilder.build(req)
        val sol = manualSolution(inst, listOf(0))
        val outcome = solver.validateAndRepair(sol, inst, req)
        assertTrue(outcome.violations.isEmpty())
        assertEquals(listOf(2L), outcome.r6Defects)
    }

    @Test
    fun `solve输出通过全量规则扫描`() {
        // 含日落点的混合请求：solve 结果按 R1/R3/R4 独立扫描（评测视角），三类错误 0 次
        val ids = listOf(1L, 2L, 3L, 4L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PHOTO_SPOT, daypart = "日落"), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.BOTH),
                CandidateSpot(spot(3, SpotKind.SCENIC), WantOwner.BOTH),
                CandidateSpot(spot(4, SpotKind.FOOD), WantOwner.BOTH),
                travel = fullMatrix(ids),
            ),
        )
        val sunset = Sunset.sunsetMinutes(45.8, 126.5, startDate)!!
        // R1：日落点停留覆盖日落前 30 分钟
        for (stop in result.stops.filter { it.spotId == 1L }) {
            assertTrue(
                RuleChecker.r1SunsetCovered(minutesOf(stop.arrive), minutesOf(stop.leave), sunset),
                "日落点 ${stop.arrive}-${stop.leave} 须覆盖 $sunset-30",
            )
        }
        // R3/R4：按天聚合
        for ((_, dayStops) in result.stops.groupBy { it.day }) {
            assertTrue(dayStops.sumOf { it.stepsEst } <= 18000, "当天步数不超上限")
            assertTrue(
                dayStops.maxOf { minutesOf(it.leave) } <= 1101,
                "当天结束 ≤ 预算×85%（1101）",
            )
        }
        assertTrue(result.r6Defects.isEmpty(), "R6 缺陷应为 0：${result.r6Defects}")
    }

    // ---- 换法生成与归因细分（T3.1.5，F4-R15）----

    @Test
    fun `可换用例生成换法且优先换位置未确认的点`() {
        // 步数只够 3 站：ME1(pending)/ME2/P1 排进，P2 挤不进
        // → 换法：换掉 pending 的 ME1，P2 能排进且两人点数差不变大（1 ≤ 1）
        val ids = listOf(1L, 2L, 3L, 4L)
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY, status = SpotStatus.PENDING), WantOwner.ME),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.PARTNER),
                CandidateSpot(spot(4, SpotKind.PLAY), WantOwner.PARTNER),
                travel = fullMatrix(ids, walkMeters = 5000),
                stepCapOverride = 15000,
            ),
        )
        assertEquals(3, result.stops.size)
        assertTrue(result.skipped.any { it.first == 4L }, "P2 应没排进")
        val swap = result.swaps.single { it.skipSpotId == 4L }
        assertEquals(1L, swap.swapSpotId, "优先换位置未确认（pending）的 ME1")
        assertTrue(swap.detourMinutes > 0, "换法文案数据：多绕车程分钟数")
    }

    @Test
    fun `不可换用例明确无换法`() {
        // 3 ME 排进；P1 与所有点之间腿步行 9000m——移出任何 ME 后步数仍超 → 只写原因
        val ids = listOf(1L, 2L, 3L, 4L)
        val legs = ids.associate { a ->
            a to ids.filter { it != a }.associate { b ->
                val walk = if (a == 4L || b == 4L) 9000 else 5000
                b to Leg(10, walk)
            }
        }
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(4, SpotKind.PLAY), WantOwner.PARTNER),
                travel = TravelMatrix(legs),
                stepCapOverride = 15000,
            ),
        )
        assertEquals(3, result.stops.size)
        assertTrue(result.skipped.any { it.first == 4L })
        assertTrue(
            result.swaps.none { it.skipSpotId == 4L },
            "换出任何点都排不进 → 明确无换法，只写原因",
        )
    }

    @Test
    fun `插任何位置都要多绕30分钟以上标FAR`() {
        // 2 ME 排进（步数 2000 ≤ 5000）；P3 腿 50 分钟车程/步行 9000m：
        // 步数挡住插不进，但时间可行且所有位置纯车程增量 ≥ 50 > 30 → FAR
        val ids = listOf(1L, 2L, 3L)
        val legs = ids.associate { a ->
            a to ids.filter { it != a }.associate { b ->
                if (a == 3L || b == 3L) b to Leg(50, 9000) else b to Leg(10, 1000)
            }
        }
        val result = solver.solve(
            request(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(3, SpotKind.PLAY), WantOwner.PARTNER),
                travel = TravelMatrix(legs),
                stepCapOverride = 5000,
            ),
        )
        assertEquals(listOf(3L to SkipReason.FAR), result.skipped)
    }
}