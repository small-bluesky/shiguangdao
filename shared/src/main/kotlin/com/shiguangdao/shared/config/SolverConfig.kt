package com.shiguangdao.shared.config

import com.shiguangdao.shared.Pace
import com.shiguangdao.shared.SpotKind

/**
 * 排程与产品配置（T1.4.5）：全部集中在 shared/config，server/solver/eval 共用。
 * 初值来自技术文档 6.1；「待定回填」项在 M5 定价后写入。
 */
object SolverConfig {

    // ---- 停留时长（分钟）----
    val STAY_MINUTES: Map<SpotKind, Int> = mapOf(
        SpotKind.PHOTO_SPOT to 30,
        SpotKind.STREET to 60,
        SpotKind.SCENIC to 120,
        SpotKind.FOOD to 60,
        SpotKind.PLAY to 60,
    )

    // ---- 节奏预算（当天起止分钟，0:00 起算）----
    val DAY_BUDGET: Map<Pace, IntRange> = mapOf(
        Pace.EASY to 600..1140,     // 10:00–19:00
        Pace.NORMAL to 540..1200,   // 9:00–20:00
        Pace.INTENSE to 480..1320,  // 8:00–22:00
    )

    // ---- 步数 ----
    const val STEPS_PER_METER = 1.4
    val STOP_STEPS: Map<SpotKind, Int> = mapOf(
        SpotKind.STREET to 2000,
        SpotKind.SCENIC to 4000,
    )
    const val STOP_STEPS_DEFAULT = 300
    val STEP_CAP_DEFAULT: Map<Pace, Int> = mapOf(
        Pace.EASY to 12000,
        Pace.NORMAL to 18000,
        Pace.INTENSE to 25000,
    )

    // ---- 余量（Buehler 1994：不把每天排满）----
    const val FILL_RATIO = 0.85
    const val FILL_RATIO_EASY = 0.75

    // ---- 得分（都想去先排，F4-R9）----
    const val SCORE_BOTH_WANT = 100
    const val SCORE_SINGLE_WANT = 10

    // ---- 饭点窗口（分钟；美食店按饭点插入，F4-R8）----
    val LUNCH_WINDOW = 690..780      // 11:30–13:00
    val DINNER_WINDOW = 1050..1140   // 17:30–19:00

    // ---- 日落点 ----
    const val SUNSET_LEAD_MINUTES = 40   // 停留时段须覆盖日落前 40 分钟起
    const val SUNSET_COVER_MINUTES = 30   // R1：覆盖日落前 30 分钟

    // ---- 时段分钟区间（识别 best_time.daypart 与排程共用；「日落」不在此表，
    //      由日落公式按坐标日期动态算——coordination.md D1 裁决，初值来自小C solver）----
    val DAYPART_WINDOWS: Map<String, IntRange> = mapOf(
        "日出" to 360..540,    // 06:00–09:00
        "上午" to 480..720,    // 08:00–12:00
        "下午" to 720..1020,   // 12:00–17:00
        "傍晚" to 1020..1200,  // 17:00–20:00
        "夜景" to 1140..1380,  // 19:00–23:00
    )

    // ---- 时间粒度 ----
    const val TIME_GRANULARITY_MINUTES = 10

    // ---- ILS 求解器 ----
    const val SOLVE_TIME_LIMIT_MS = 2000L
    const val WARM_START_TIME_LIMIT_MS = 1000L
    const val PERTURB_NO_IMPROVE_ROUNDS = 150

    // ---- 候选城市排序权重（F3.3，内测中调）----
    const val WEIGHT_NOT_VISITED = 1.0
    const val WEIGHT_BOTH_WANT = 1.0
    const val WEIGHT_SEASONAL = 1.0
    const val WEIGHT_DISTANCE = 1.0

    // ---- 天气命中（技术文档 7.2；雾凇条件是初版，内测对照吉林实际出现日校准）----
    const val RIME_MIN_TEMP_C = -20.0
}

/** 待定回填项（M5 定价后写入；此前一律显示「待定」，不出现示例价格，F7-A4） */
object PendingConfig {
    var recognitionDailyLimit: Int? = null      // 每空间每日识别上限
    var coinPricePlan: Int? = null               // 排一次行程的币价
    var coinPriceModify: Int? = null             // 改一次行程的币价
    var firstGiftCoins: Int? = null              // 新空间首次赠送
    var archiveGiftCoins: Int? = null            // 存档答完送币
    var rechargeTiers: List<Pair<Int, Int>>? = null // 充值档位（分 → 币）
}