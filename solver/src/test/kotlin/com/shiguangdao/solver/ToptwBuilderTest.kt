package com.shiguangdao.solver

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.Spot
import com.shiguangdao.shared.SpotKind
import com.shiguangdao.shared.Sunset
import com.shiguangdao.shared.WantOwner
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** T3.1.1 验收出口：模型实例构建单测 + 时间窗计算用例（日落点/闭馆点/最佳月份过滤） */
class ToptwBuilderTest {

    private val winterSolstice = LocalDate.of(2026, 12, 21)
    private val harbinLat = 45.8
    private val harbinLng = 126.5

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
        poiLng = harbinLng,
        poiLat = harbinLat,
        createdAt = "2026-12-20",
    )

    private fun request(
        vararg candidates: CandidateSpot,
        days: Int = 1,
        pace: Pace = Pace.NORMAL,
        startDate: LocalDate = winterSolstice,
        arriveMinutes: Int = 540,
        stepCapOverride: Int? = null,
        dayStartMinutes: Int? = null,
    ): SolveRequest = SolveRequest(
        days = days,
        pace = pace,
        startDate = startDate,
        arriveMinutes = arriveMinutes,
        candidates = candidates.toList(),
        travel = TravelMatrix.EMPTY,
        stepCapOverride = stepCapOverride,
        dayStartMinutes = dayStartMinutes,
    )

    // ---- 模型实例构建 ----

    @Test
    fun `五类点位建模得分停留固定步数正确`() {
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(spot(1, SpotKind.PHOTO_SPOT), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.SCENIC), WantOwner.ME),
                CandidateSpot(spot(3, SpotKind.FOOD), WantOwner.PARTNER),
                CandidateSpot(spot(4, SpotKind.STREET), WantOwner.BOTH),
                CandidateSpot(spot(5, SpotKind.PLAY), WantOwner.ME),
            ),
        )
        assertEquals(5, inst.nodes.size)
        assertEquals(listOf(100, 10, 10, 100, 10), inst.nodes.map { it.score })
        // 停留：机位 30、景区 120、美食 60、街区 60、玩 60（SolverConfig）
        assertEquals(listOf(30, 120, 60, 60, 60), inst.nodes.map { it.stayMinutes })
        // 固定步数：街区 2000、景区 4000、其余 300
        assertEquals(listOf(300, 4000, 300, 2000, 300), inst.nodes.map { it.fixedSteps })
        assertEquals(10, inst.granularity)
        assertEquals(0, inst.seasonFiltered.size)
    }

    @Test
    fun `候选点超过40个拒绝`() {
        val candidates = (1..41).map { CandidateSpot(spot(it.toLong(), SpotKind.PLAY), WantOwner.ME) }
        assertFailsWith<IllegalArgumentException> { ToptwBuilder.build(request(*candidates.toTypedArray())) }
    }

    @Test
    fun `天数超出1到3拒绝`() {
        assertFailsWith<IllegalArgumentException> { ToptwBuilder.build(request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), days = 0)) }
        assertFailsWith<IllegalArgumentException> { ToptwBuilder.build(request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), days = 4)) }
    }

    @Test
    fun `第1天开始取到达与预算起点的较晚者`() {
        // 正常节奏预算 9:00–20:00 = 540..1200
        val late = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), arriveMinutes = 600),
        )
        assertEquals(600, late.days[0].startMinutes)
        val early = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), arriveMinutes = 500),
        )
        assertEquals(540, early.days[0].startMinutes)
    }

    @Test
    fun `记忆出发时间推迟每天开始且不早于预算起点`() {
        val c = CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME)
        val late = ToptwBuilder.build(request(c, days = 2, arriveMinutes = 0, dayStartMinutes = 600))
        assertEquals(listOf(600, 600), late.days.map { it.startMinutes })
        // 记忆早于预算起点（8:00 < 9:00）时仍按预算起点
        val early = ToptwBuilder.build(request(c, days = 2, arriveMinutes = 0, dayStartMinutes = 480))
        assertEquals(listOf(540, 540), early.days.map { it.startMinutes })
        // 不传时保持原行为
        val none = ToptwBuilder.build(request(c, days = 2, arriveMinutes = 0))
        assertEquals(listOf(540, 540), none.days.map { it.startMinutes })
        // 第 1 天到达更晚时取到达时间
        val arrive = ToptwBuilder.build(request(c, days = 2, arriveMinutes = 690, dayStartMinutes = 600))
        assertEquals(listOf(690, 600), arrive.days.map { it.startMinutes })
    }

    @Test
    fun `记忆步数上限与默认档取更严`() {
        val tighter = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), stepCapOverride = 15000),
        )
        assertEquals(15000, tighter.days[0].stepCap)
        // 正常默认 18000，传入更宽的 25000 时仍取默认（更严）
        val looser = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), stepCapOverride = 25000),
        )
        assertEquals(18000, looser.days[0].stepCap)
    }

    @Test
    fun `路程矩阵转换并向上取整到粒度`() {
        val matrix = TravelMatrix(
            mapOf(
                1L to mapOf(2L to Leg(minutes = 17, walkMeters = 1200)),
                2L to mapOf(1L to Leg(minutes = 15, walkMeters = 0)),
            ),
        )
        val req = SolveRequest(
            days = 1,
            pace = Pace.NORMAL,
            startDate = winterSolstice,
            arriveMinutes = 540,
            candidates = listOf(
                CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME),
                CandidateSpot(spot(2, SpotKind.PLAY), WantOwner.ME),
            ),
            travel = matrix,
        )
        val inst = ToptwBuilder.build(req)
        assertEquals(20, inst.travelMinutes[0][1]) // 17 → 向上取整 20
        assertEquals(1200, inst.travelWalkMeters[0][1])
        assertEquals(20, inst.travelMinutes[1][0]) // 15 → 20
        assertEquals(0, inst.travelWalkMeters[1][0])
        // 缺腿不可达
        val missing = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.ME), CandidateSpot(spot(9, SpotKind.PLAY), WantOwner.ME)),
        )
        assertEquals(ToptwBuilder.UNREACHABLE, missing.travelMinutes[0][1])
    }

    // ---- 时间窗：日落点 ----

    @Test
    fun `日落点窗口为日落前40分钟到日落`() {
        val sunset = Sunset.sunsetMinutes(harbinLat, harbinLng, winterSolstice)!!
        val inst = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PHOTO_SPOT, daypart = "日落"), WantOwner.BOTH)),
        )
        val w = inst.nodes[0].windows[1]!!.single()
        assertEquals(ToptwBuilder.ceilTo(sunset - 40, 10), w.first)
        assertEquals(ToptwBuilder.floorTo(sunset, 10), w.last)
        // 哈尔滨冬至日落约 15:50，窗口须落在当天预算内
        assertTrue(w.first >= 540 && w.last <= 1200, "窗口 $w 须在预算 540..1200 内")
    }

    @Test
    fun `无坐标时日落点窗口为空`() {
        val noCoord = spot(1, SpotKind.PHOTO_SPOT, daypart = "日落").copy(poiLat = null, poiLng = null)
        val inst = ToptwBuilder.build(request(CandidateSpot(noCoord, WantOwner.BOTH)))
        assertEquals(emptyList(), inst.nodes[0].windows[1])
    }

    // ---- 时间窗：闭馆点 ----

    @Test
    fun `闭馆点到达窗保证离开时仍在开放时间内`() {
        // 景区停留 120 分钟；开放 9:00–16:00 → 到达窗 [540, 960-120=840]
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(
                    spot(1, SpotKind.SCENIC),
                    WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 960))),
                ),
            ),
        )
        assertEquals(listOf(540..840), inst.nodes[0].windows[1])
    }

    @Test
    fun `当天闭馆则该天无窗口`() {
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(
                    spot(1, SpotKind.SCENIC),
                    WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 960)), 2 to emptyList()),
                ),
                days = 2,
            ),
        )
        assertEquals(1, inst.nodes[0].windows[1]!!.size)
        assertEquals(emptyList(), inst.nodes[0].windows[2])
    }

    @Test
    fun `无营业时间户外点算全天`() {
        // 全天 ∩ 预算 540..1200 = 540..1200（到达窗终点 = 1440-300? 玩停留 60 → 全天到达窗 [0,1380]）
        val inst = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PLAY), WantOwner.BOTH)),
        )
        assertEquals(listOf(540..1200), inst.nodes[0].windows[1])
    }

    // ---- 时间窗：最佳时段 ----

    @Test
    fun `最佳时段与预算相交`() {
        val inst = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.PHOTO_SPOT, daypart = "下午"), WantOwner.BOTH)),
        )
        // 下午 720..1020 ∩ 预算 540..1200
        assertEquals(listOf(720..1020), inst.nodes[0].windows[1])
    }

    @Test
    fun `开放时间与最佳时段无交集则该天不可去`() {
        // 开放 9:00–11:00，最佳时段「下午」12:00 起 → 无交集
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(
                    spot(1, SpotKind.SCENIC, daypart = "下午"),
                    WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 660))),
                ),
            ),
        )
        assertEquals(emptyList(), inst.nodes[0].windows[1])
    }

    // ---- 时间窗：饭点（F4-R8）----

    @Test
    fun `美食点只能插午饭晚饭窗口`() {
        // 美食停留 60：午饭 690..780 → 到达 [690, 720]；晚饭 1050..1140 → 到达 [1050, 1080]
        val inst = ToptwBuilder.build(
            request(CandidateSpot(spot(1, SpotKind.FOOD), WantOwner.BOTH)),
        )
        assertEquals(listOf(690..720, 1050..1080), inst.nodes[0].windows[1])
    }

    // ---- R5 最佳月份过滤 ----

    @Test
    fun `不在最佳月份的点排前过滤并标SEASON候选`() {
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(spot(1, SpotKind.PHOTO_SPOT, months = listOf(12, 1)), WantOwner.BOTH),
                CandidateSpot(spot(2, SpotKind.PHOTO_SPOT, months = listOf(6, 7)), WantOwner.BOTH),
                startDate = LocalDate.of(2026, 6, 15),
            ),
        )
        // 6 月排程：点1（12/1 月）被过滤，点2 保留
        assertEquals(listOf(1L), inst.seasonFiltered)
        assertEquals(1, inst.nodes.size)
        assertEquals(2L, inst.nodes[0].spotId)
    }

    @Test
    fun `跨月行程逐天判断月份`() {
        // 6/29 出发 3 天：D1=6月、D2=6月、D3=7月；最佳月份 7 月 → 仅 D3 有窗
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(spot(1, SpotKind.PHOTO_SPOT, months = listOf(7)), WantOwner.BOTH),
                days = 3,
                startDate = LocalDate.of(2026, 6, 29),
            ),
        )
        assertEquals(emptyList(), inst.nodes[0].windows[1])
        assertEquals(emptyList(), inst.nodes[0].windows[2])
        assertEquals(1, inst.nodes[0].windows[3]!!.size)
    }

    // ---- 粒度取整（F4-R12）----

    @Test
    fun `窗口边界取整到10分钟起点向上终点向下`() {
        // 开放 545–1023，机位停留 30 → 到达窗 [545, 993] → 取整 [550, 990]
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(
                    spot(1, SpotKind.PHOTO_SPOT),
                    WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(545, 1023))),
                ),
            ),
        )
        assertEquals(listOf(550..990), inst.nodes[0].windows[1])
    }

    @Test
    fun `多段开放时间分别求窗`() {
        val inst = ToptwBuilder.build(
            request(
                CandidateSpot(
                    spot(1, SpotKind.STREET),
                    WantOwner.BOTH,
                    openWindows = mapOf(1 to listOf(OpenWindow(540, 600), OpenWindow(900, 1100))),
                ),
            ),
        )
        // 街区停留 60：[540, 540]、[900, 1040]，取整后第一段退化为单点 540..540
        assertEquals(listOf(540..540, 900..1040), inst.nodes[0].windows[1])
    }
}