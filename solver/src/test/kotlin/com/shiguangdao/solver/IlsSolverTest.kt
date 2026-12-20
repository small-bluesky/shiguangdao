package com.shiguangdao.solver

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.Spot
import com.shiguangdao.shared.SpotKind
import com.shiguangdao.shared.SkipReason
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
        createdAt = "2026-12-20",
    )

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
    fun `窗口赶不上的点标TIME`() {
        // 开放 9:00–9:20，停留 60 → 到达窗为空，任何一天都插不进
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
        assertEquals(listOf(2L to SkipReason.TIME), result.skipped)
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
}