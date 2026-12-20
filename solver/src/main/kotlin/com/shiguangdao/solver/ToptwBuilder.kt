package com.shiguangdao.solver

import com.shiguangdao.shared.SpotKind
import com.shiguangdao.shared.Sunset
import com.shiguangdao.shared.WantOwner
import com.shiguangdao.shared.config.SolverConfig
import java.time.LocalDate

/**
 * 最佳时段 → 分钟区间（初值）。
 * 技术文档 6.1 只定义了「日落」点的窗口（日落前 40 分钟~日落），其余时段未定精确区间；
 * 此处为 solver 内部初值，如需进 shared/config 统一调整，走 cooperation.md §1.1 提案流程。
 */
val DAYPART_WINDOWS: Map<String, IntRange> = mapOf(
    "日出" to 360..540,    // 06:00–09:00
    "上午" to 480..720,    // 08:00–12:00
    "下午" to 720..1020,   // 12:00–17:00
    "傍晚" to 1020..1200,  // 17:00–20:00
    "夜景" to 1140..1380,  // 19:00–23:00
)

/** TOPTW 节点（T3.1.1 建模产物；T3.1.2 ILS 消费） */
data class ToptwNode(
    val index: Int,
    val spotId: Long,
    val name: String,
    /** 谁想去（T3.1.3 公平交换用；得分由它推导） */
    val want: WantOwner,
    /** 都想去 100 / 单人 10（SolverConfig，F4-R10） */
    val score: Int,
    /** 停留时长（分钟，按点位类型） */
    val stayMinutes: Int,
    /** 每站固定步数（街区 2000、景区 4000、其余 300） */
    val fixedSteps: Int,
    val isFood: Boolean,
    /** 最佳时段=「日落」的点（R1 校验用） */
    val isSunset: Boolean,
    /** 位置未确认（匹配度不够带候选，F4-R15：换法优先换它） */
    val isPending: Boolean,
    /** day(1..D) → 到达时间窗列表（已 ∩ 开放 ∩ 最佳时段 ∩ 预算，取整到粒度；空列表 = 该天不可去） */
    val windows: Map<Int, List<IntRange>>,
)

/** 一天的排程上下文 */
data class ToptwDay(
    val day: Int,
    val date: LocalDate,
    /** 当天预算窗口（分钟，按节奏） */
    val budget: IntRange,
    /** 当天开始：第 1 天 = max(到达时间, 预算起点)，其余天 = 预算起点（F4-R6） */
    val startMinutes: Int,
    val stepCap: Int,
    /** 当天日落（分钟；极昼极夜或无坐标为 null → 日落点该天不可去） */
    val sunsetMinutes: Int?,
)

/** 建成的 TOPTW 实例（纯数据，无 IO；eval 可直调，design §2.1.2） */
class ToptwInstance(
    val days: List<ToptwDay>,
    val nodes: List<ToptwNode>,
    /** [i][j] 路程分钟，已向上取整到粒度；缺腿 = [ToptwBuilder.UNREACHABLE] */
    val travelMinutes: Array<IntArray>,
    /** [i][j] 步行米数（驾车段 0） */
    val travelWalkMeters: Array<IntArray>,
    /** R5 排前过滤的点（原因 SEASON，技术文档 6.3） */
    val seasonFiltered: List<Long>,
    /** R4 余量：轻松 75%、其余 85%（技术文档 6.1，Buehler 1994） */
    val fillRatio: Double,
    /** [dayIdx] 当天结束时间上限 = 当天开始 + 预算时长 × 余量（R4） */
    val endCaps: IntArray,
    val granularity: Int = SolverConfig.TIME_GRANULARITY_MINUTES,
)

/**
 * TOPTW 建模器（T3.1.1）：把排程输入转成带时间窗的团队定向越野实例。
 * 时间窗 = 开放时间 ∩ 最佳时段 ∩ 当天预算；「日落」点 = 日落前 40 分钟~日落（shared 日落公式）；
 * 美食点额外 ∩ 饭点窗口；不在最佳月份的点排前过滤（R5，SEASON）；全部取整到 10 分钟（F4-R12）。
 */
object ToptwBuilder {

    /** 缺腿（两点间无路程数据）标记，插入判定视为不可达 */
    const val UNREACHABLE = Int.MAX_VALUE / 4

    private const val MAX_CANDIDATES = 40
    private val FULL_DAY = 0..1440

    fun build(request: SolveRequest): ToptwInstance {
        require(request.days in 1..3) { "天数须在 1..3（F4-R2），实际 ${request.days}" }
        require(request.candidates.size <= MAX_CANDIDATES) {
            "候选点须 ≤ $MAX_CANDIDATES（F4-R3），实际 ${request.candidates.size}"
        }

        val g = SolverConfig.TIME_GRANULARITY_MINUTES
        val budget = SolverConfig.DAY_BUDGET.getValue(request.pace)
        val defaultStepCap = SolverConfig.STEP_CAP_DEFAULT.getValue(request.pace)
        // F4-R9：记忆 step_cap 与默认档取更严
        val stepCap = minOf(defaultStepCap, request.stepCapOverride ?: defaultStepCap)

        val days = (1..request.days).map { d ->
            val date = request.startDate.plusDays((d - 1).toLong())
            ToptwDay(
                day = d,
                date = date,
                budget = budget,
                startMinutes = if (d == 1) {
                    maxOf(request.arriveMinutes, budget.first)
                } else {
                    budget.first
                },
                stepCap = stepCap,
                sunsetMinutes = citySunset(request.candidates, date),
            )
        }

        val seasonFiltered = mutableListOf<Long>()
        val nodes = mutableListOf<ToptwNode>()
        for (candidate in request.candidates) {
            if (seasonBlockedAllDays(candidate, days)) {
                seasonFiltered += candidate.spot.id // R5：排之前就过滤，原因 SEASON
                continue
            }
            nodes += buildNode(nodes.size, candidate, days, budget, g)
        }

        val n = nodes.size
        val travelMinutes = Array(n) { i -> IntArray(n) { j -> if (i == j) 0 else UNREACHABLE } }
        val travelWalkMeters = Array(n) { IntArray(n) }
        for (i in 0 until n) {
            for (j in 0 until n) {
                if (i == j) continue
                val leg = request.travel.leg(nodes[i].spotId, nodes[j].spotId)
                if (leg != null) {
                    travelMinutes[i][j] = ceilTo(leg.minutes, g)
                    travelWalkMeters[i][j] = leg.walkMeters
                }
            }
        }

        // R4 余量：每天排满不超过预算的 85%（轻松 75%），从当天开始时间起算
        val fillRatio = if (request.pace == com.shiguangdao.shared.Pace.EASY) {
            SolverConfig.FILL_RATIO_EASY
        } else {
            SolverConfig.FILL_RATIO
        }
        val endCaps = IntArray(days.size) { i ->
            val d = days[i]
            d.startMinutes + ((d.budget.last - d.budget.first) * fillRatio).toInt()
        }

        return ToptwInstance(
            days = days,
            nodes = nodes,
            travelMinutes = travelMinutes,
            travelWalkMeters = travelWalkMeters,
            seasonFiltered = seasonFiltered,
            fillRatio = fillRatio,
            endCaps = endCaps,
            granularity = g,
        )
    }

    /** R5：所有天都不在最佳月份 → 排前过滤 */
    private fun seasonBlockedAllDays(candidate: CandidateSpot, days: List<ToptwDay>): Boolean {
        val months = candidate.spot.bestTime?.months
        if (months.isNullOrEmpty()) return false
        return days.all { it.date.monthValue !in months }
    }

    private fun buildNode(
        index: Int,
        candidate: CandidateSpot,
        days: List<ToptwDay>,
        budget: IntRange,
        g: Int,
    ): ToptwNode {
        val spot = candidate.spot
        val stay = SolverConfig.STAY_MINUTES.getValue(spot.kind)
        val isFood = spot.kind == SpotKind.FOOD
        val isSunset = spot.bestTime?.daypart == "日落"

        val windows = mutableMapOf<Int, List<IntRange>>()
        for (day in days) {
            // R5：该天不在最佳月份 → 该天窗口为空（整点过滤已在 build 里做）
            val months = spot.bestTime?.months
            if (!months.isNullOrEmpty() && day.date.monthValue !in months) {
                windows[day.day] = emptyList()
                continue
            }
            // 1) 开放段：整体 null 或该天缺失 = 全天（无营业时间的户外点，技术文档 6.1）；
            //    该天存在但为空列表 = 当天闭馆
            val openSegments: List<IntRange> = when {
                candidate.openWindows == null || !candidate.openWindows.containsKey(day.day) ->
                    listOf(FULL_DAY)
                else ->
                    candidate.openWindows.getValue(day.day).map { it.open..it.close }
            }
            // 到达窗 = [open, close - stay]，保证离开时仍在开放时间内（R2）
            var arrive: List<IntRange> = openSegments.mapNotNull { w ->
                val end = w.last - stay
                if (end >= w.first) w.first..end else null
            }

            // 2) 最佳时段：「日落」点 = 日落前 40 分钟~日落（技术文档 6.1）；其余查 DAYPART_WINDOWS
            arrive = if (isSunset) {
                val s = day.sunsetMinutes
                if (s == null) {
                    emptyList()
                } else {
                    intersectAll(arrive, listOf((s - SolverConfig.SUNSET_LEAD_MINUTES)..s))
                }
            } else {
                val dpWindow = spot.bestTime?.daypart?.let { DAYPART_WINDOWS[it] }
                if (dpWindow == null) arrive else intersectAll(arrive, listOf(dpWindow))
            }

            // 3) 饭点窗口（F4-R8）：美食点只能插午饭/晚饭窗，到达须早到能吃完
            if (isFood) {
                arrive = intersectAll(
                    arrive,
                    listOf(
                        SolverConfig.LUNCH_WINDOW.first..(SolverConfig.LUNCH_WINDOW.last - stay),
                        SolverConfig.DINNER_WINDOW.first..(SolverConfig.DINNER_WINDOW.last - stay),
                    ),
                )
            }

            // 4) 当天预算 ∩ 取整到粒度（F4-R12：起点向上、终点向下，收紧不放宽）
            arrive = intersectAll(arrive, listOf(budget))
                .map { ceilTo(it.first, g)..floorTo(it.last, g) }
                .filter { it.first <= it.last }
            windows[day.day] = arrive
        }

        return ToptwNode(
            index = index,
            spotId = spot.id,
            name = spot.name,
            want = candidate.want,
            score = if (candidate.want == WantOwner.BOTH) {
                SolverConfig.SCORE_BOTH_WANT
            } else {
                SolverConfig.SCORE_SINGLE_WANT
            },
            stayMinutes = stay,
            fixedSteps = SolverConfig.STOP_STEPS[spot.kind] ?: SolverConfig.STOP_STEPS_DEFAULT,
            isFood = isFood,
            isSunset = isSunset,
            isPending = spot.status == com.shiguangdao.shared.SpotStatus.PENDING,
            windows = windows,
        )
    }

    /** 城市日落：取第一个有坐标的候选点（同城点坐标差异对分钟级日落无影响，技术文档 2.2） */
    private fun citySunset(candidates: List<CandidateSpot>, date: LocalDate): Int? {
        val c = candidates.firstOrNull { it.spot.poiLat != null && it.spot.poiLng != null }
            ?: candidates.firstOrNull { it.spot.lat != null && it.spot.lng != null }
            ?: return null
        val lat = c.spot.poiLat ?: c.spot.lat!!
        val lng = c.spot.poiLng ?: c.spot.lng!!
        return Sunset.sunsetMinutes(lat, lng, date)
    }

    /** 两组区间的两两交集（空交集丢弃） */
    internal fun intersectAll(a: List<IntRange>, b: List<IntRange>): List<IntRange> =
        a.flatMap { x -> b.mapNotNull { y ->
            val first = maxOf(x.first, y.first)
            val last = minOf(x.last, y.last)
            if (last >= first) first..last else null
        } }

    /** 向上取整到粒度（窗口起点、路程分钟：更保守） */
    internal fun ceilTo(v: Int, g: Int): Int = ((v + g - 1) / g) * g

    /** 向下取整到粒度（窗口终点：更保守） */
    internal fun floorTo(v: Int, g: Int): Int = (v / g) * g
}