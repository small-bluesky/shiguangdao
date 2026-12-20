package com.shiguangdao.shared

import kotlinx.serialization.Serializable

/**
 * MVP 演示接口契约（2026-12-20 夜定稿：懂伴侣的 Personal Travel Agent，记住 / 运用 / 学习）。
 * 服务端与 App 共用这一份；只允许加带默认值的字段，不改名、不删字段。
 * 鉴权：除 DEMO_LOGIN 外都带 `Authorization: Bearer {token}`。
 * 存链接沿用 RecognitionContracts.kt：POST /v1/recognitions → GET /v1/recognitions/{id} → POST /v1/recognitions/{id}/save。
 */
object MvpPaths {
    /** POST DemoLoginRequest → DemoSession（演示预置耿耿、余淮已配对的空间，不做手机号登录） */
    const val DEMO_LOGIN = "/v1/demo/login"
    /** GET → HomeView */
    const val HOME = "/v1/home"
    /** GET → MapView */
    const val SPOTS = "/v1/spots"
    /** POST AskRequest → AskReply */
    const val ASK = "/v1/ask"
    /** POST PlanRequest → TripView；GET → List<TripSummary> */
    const val TRIPS = "/v1/trips"
    /** GET /v1/trips/{id} → TripView */
    fun trip(id: Long) = "/v1/trips/$id"
    /** GET → ArchiveView；POST ArchiveAnswerRequest → ArchiveView */
    fun archive(tripId: Long) = "/v1/trips/$tripId/archive"
    /** GET → List<MemoryView> */
    const val MEMORIES = "/v1/memories"
    /** DELETE → 204（软删，删掉的不再参与排程） */
    fun memory(id: Long) = "/v1/memories/$id"
}

/** who：gengeng | yuhuai */
@Serializable
data class DemoLoginRequest(val who: String)

/** avatar：light = 耿耿（浅绿眨眼，logo 右边）；dark = 余淮（深绿笑脸，logo 左边） */
@Serializable
data class PersonView(val userId: Long, val name: String, val avatar: String)

@Serializable
data class DemoSession(
    val token: String,
    val userId: Long,
    val spaceId: Long,
    val me: PersonView,
    val partner: PersonView,
)

/** 首页卡片 kind：trip（7 天内行程）| archive（回来了待存档）| idea（灵感：记忆 × 收藏 × 日期） */
@Serializable
data class HomeCard(
    val kind: String,
    val title: String,
    val body: String,
    val actionLabel: String,
    val tripId: Long? = null,
    /** idea 卡点开后预填到问小岛的一句话 */
    val ask: String? = null,
)

@Serializable
data class HomeView(
    val me: PersonView,
    val partner: PersonView,
    /** “小岛记得你们 N 件事” */
    val memoryCount: Int,
    /** 问小岛主卡下的 2–3 个快捷问题，由记忆和收藏生成 */
    val quickAsks: List<String>,
    /** 提醒与灵感：最多 3 条，顺序 trip → archive → idea */
    val cards: List<HomeCard>,
)

@Serializable
data class MapStats(val want: Int, val visited: Int, val cities: Int)

/** want：me | partner | both（相对当前登录的人） */
@Serializable
data class SpotPin(
    val id: Long,
    val name: String,
    val city: String,
    val cityAdcode: Int,
    /** 中文类型：机位 | 街区 | 景区 | 美食 | 玩 */
    val kind: String,
    val lng: Double,
    val lat: Double,
    val want: String,
    val visited: Boolean,
    val sourceTitle: String? = null,
    /** 存链接时的留言 */
    val wish: String? = null,
)

@Serializable
data class CityPin(
    val city: String,
    val adcode: Int,
    val lng: Double,
    val lat: Double,
    val wantCount: Int,
    val visitedCount: Int,
)

@Serializable
data class MapView(
    val stats: MapStats,
    val spots: List<SpotPin>,
    val cities: List<CityPin>,
)

@Serializable
data class AskRequest(
    val text: String,
    /** 在行程里问：带上行程 id、设备当前时间（如 2027-01-01T13:10）和位置 */
    val tripId: Long? = null,
    val now: String? = null,
    val lng: Double? = null,
    val lat: Double? = null,
)

@Serializable
data class CitySuggestion(
    val city: String,
    val adcode: Int,
    /** 推荐理由：规则选城，大模型只改写措辞；必须能对上收藏或记忆 */
    val reason: String,
    val bothWant: Int,
    val wantTotal: Int,
    /** 如“高铁约 1 小时” */
    val travelHint: String? = null,
)

/** intent：where（推荐去哪）| plan（排行程）| remember（记住一句话）| adjust（旅途中改安排）| other */
@Serializable
data class AskReply(
    val intent: String,
    val text: String,
    val cities: List<CitySuggestion> = emptyList(),
    val memory: MemoryView? = null,
    val trip: TripView? = null,
    val followUps: List<String> = emptyList(),
    /** adjust 时的具体安排：叫外卖的店、晚上去的地方 */
    val picks: List<AskPick> = emptyList(),
)

/** role：takeaway（叫外卖）| evening（晚上去） */
@Serializable
data class AskPick(
    val spotId: Long,
    val name: String,
    val role: String,
    /** 如“现在”“19:30” */
    val time: String? = null,
    val why: String,
    val lng: Double,
    val lat: Double,
)

/** pace：EASY | NORMAL | INTENSE */
@Serializable
data class PlanRequest(
    val cityAdcode: Int,
    /** yyyy-MM-dd */
    val startDate: String,
    val days: Int,
    val pace: String = "NORMAL",
)

@Serializable
data class TripStopView(
    val spotId: Long,
    val name: String,
    val kind: String,
    /** HH:mm */
    val arrive: String,
    val leave: String,
    /** 到这一站的方式：walk | drive | transit */
    val mode: String,
    val want: String,
    /** 如“日落 17:21”“建议 10 点后到” */
    val note: String? = null,
    val lng: Double,
    val lat: Double,
)

@Serializable
data class TripDay(
    val day: Int,
    val date: String,
    val stops: List<TripStopView>,
    val stepsEst: Int,
)

@Serializable
data class SkippedSpot(val spotId: Long, val name: String, val reason: String)

/** status：PLANNED | DONE | ARCHIVED */
@Serializable
data class TripView(
    val id: Long,
    val city: String,
    val cityAdcode: Int,
    val startDate: String,
    val days: Int,
    val pace: String,
    val status: String,
    val version: Int,
    val plan: List<TripDay>,
    val skipped: List<SkippedSpot> = emptyList(),
    /** “小岛参考了”：这次排程实际用上的记忆 */
    val usedMemories: List<MemoryView> = emptyList(),
)

@Serializable
data class TripSummary(
    val id: Long,
    val city: String,
    val startDate: String,
    val days: Int,
    val status: String,
)

@Serializable
data class ArchiveQuestion(val key: String, val text: String, val chips: List<String> = emptyList())

@Serializable
data class ArchiveTurn(
    val key: String,
    val question: String,
    val answer: String,
    /** 小岛回应一句 */
    val reply: String,
    /** 这一问记下的记忆 */
    val memories: List<MemoryView> = emptyList(),
)

@Serializable
data class ArchiveAnswerRequest(val key: String, val answer: String)

@Serializable
data class ArchiveView(
    val tripId: Long,
    val city: String,
    val answered: List<ArchiveTurn>,
    /** null = 4 问都答完 */
    val next: ArchiveQuestion?,
    val done: Boolean,
)

/** who：both | me | partner（相对当前登录的人）；kind 取 MemoryKind 名 */
@Serializable
data class MemoryView(
    val id: Long,
    val who: String,
    val whoName: String,
    val kind: String,
    val kindLabel: String,
    val text: String,
    /** 如“存档 · 南京 12-14”“存链接留言 · 12-20” */
    val source: String,
    val recordedAt: String,
)
