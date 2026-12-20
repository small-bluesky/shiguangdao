package com.shiguangdao.shared

import kotlinx.serialization.Serializable

/** 点位类型（F1：机位/街区/景区/美食/玩；美食店与景区并列，存推荐特色菜） */
enum class SpotKind(val label: String) {
    PHOTO_SPOT("机位"),
    STREET("街区"),
    SCENIC("景区"),
    FOOD("美食"),
    PLAY("玩");
}

/** 排程节奏三档 */
enum class Pace { EASY, NORMAL, INTENSE }

/** 点位归属：我 / 对方 / 都想去（spot_want 两行都在 = both） */
enum class WantOwner { ME, PARTNER, BOTH }

/** 点位状态：已确认 / 待确认（匹配度不够，带候选） */
enum class SpotStatus { CONFIRMED, PENDING }

/** 记忆类型八类（技术文档 5.2） */
enum class MemoryKind {
    START_TIME, STEP_CAP, QUEUE_TOLERANCE, SUNSET_WAIT,
    INTEREST, FOOD, LODGING, OTHER;
}

/** 记忆来源四类：存档回答 / 收藏统计 / 改行程时说的 / 存链接留言 */
enum class MemorySourceType { ARCHIVE, STATS, TRIP_EDIT, LINK_NOTE }

/** 记忆归属：两人 / 某个成员 */
enum class MemoryScope { BOTH, MEMBER }

/** 没排进的原因码六种（技术文档 6.4） */
enum class SkipReason { TIME, SUNSET, CLOSED, STEPS, FAR, SEASON }

/** 统一错误码（design §2.2.1，两端共用） */
enum class ErrorCode(val code: String) {
    LIMIT_REACHED("LIMIT_REACHED"),
    PARTIAL("PARTIAL"),
    LLM_TIMEOUT("LLM_TIMEOUT"),
    INSUFFICIENT_COINS("INSUFFICIENT_COINS"),
    SOLVE_FAILED("SOLVE_FAILED"),
    INVITE_EXPIRED("INVITE_EXPIRED"),
    INVITE_CONFLICT("INVITE_CONFLICT"),
    NOT_FOUND("NOT_FOUND"),
    FORBIDDEN("FORBIDDEN");
}

/** 问小岛意图八类（技术文档 5.1） */
enum class AskIntent {
    HOLIDAY_WHERE, WEEKEND_WHERE, TRIP_STATUS, ARCHIVE,
    MEMORY, MODIFY_TRIP, LINK, OTHER;
}

/** 旅行币两种：充值 / 赠送（扣序：先赠送后充值，技术文档 8.1） */
enum class CoinKind { PAID, GIFT }

/** 行程状态 */
enum class TripStatus { PLANNED, DONE, ARCHIVED }

/** 提醒四类（F3.4：天气/对方新存/存档/出发前核对） */
enum class ReminderType { WEATHER, PARTNER_NEW, ARCHIVE, PRE_CHECK }

/** 最佳时段（识别 schema 的 best_time） */
@Serializable
data class BestTime(
    val months: List<Int>,
    val daypart: String? = null,
    val weather: String? = null,
)

/** 来源笔记：不存正文、不存图；wish 是存链接时的留言（F1-R16） */
@Serializable
data class Source(
    val id: Long,
    val spaceId: Long,
    val kind: String, // link | screenshot
    val shortUrl: String,
    val title: String,
    val wish: String? = null,
    val author: String? = null,
    val publishedOn: String? = null,
    val createdBy: Long,
    val createdAt: String,
)

/** 点位：双坐标（高德落点 + 机位坐标）；visitedAt 只由存档确认写（F5-R2） */
@Serializable
data class Spot(
    val id: Long,
    val spaceId: Long,
    val cityAdcode: Int,
    val name: String,
    val kind: SpotKind,
    val dish: String? = null,
    val how: String? = null,
    val bestTime: BestTime? = null,
    val amapPoiId: String? = null,
    val poiLng: Double? = null,
    val poiLat: Double? = null,
    val lng: Double? = null,
    val lat: Double? = null,
    val matchScore: Double? = null,
    val status: SpotStatus = SpotStatus.CONFIRMED,
    val candidates: List<String> = emptyList(),
    val visitedAt: String? = null,
    val sourceId: Long? = null,
    val createdAt: String,
)

/** 谁想去：一行一个人；两人都有 = 都想去 */
@Serializable
data class SpotWant(
    val spotId: Long,
    val userId: Long,
    val createdAt: String,
)

/** 行程：同城可多份不同日期，各自独立（F4-R6） */
@Serializable
data class Trip(
    val id: Long,
    val spaceId: Long,
    val cityAdcode: Int,
    val startDate: String,
    val days: Int,
    val pace: Pace,
    val arriveAt: String? = null,
    val status: TripStatus = TripStatus.PLANNED,
    val version: Int = 1,
    val createdBy: Long,
    val createdAt: String,
)

@Serializable
data class TripStop(
    val tripId: Long,
    val version: Int,
    val day: Int,
    val seq: Int,
    val spotId: Long,
    val arrive: String,
    val leave: String,
    val mode: String,
    val stepsEst: Int,
)

@Serializable
data class TripSkip(
    val tripId: Long,
    val version: Int,
    val spotId: Long,
    val reason: SkipReason,
    val swapSpotId: Long? = null,
)

/** 记忆：同一 scope 同一 kind 后记覆盖先记（supersededBy）；删掉的不再参与排程 */
@Serializable
data class Memory(
    val id: Long,
    val spaceId: Long,
    val scope: MemoryScope,
    val memberId: Long? = null,
    val kind: MemoryKind,
    val value: String? = null,
    val text: String,
    val sourceType: MemorySourceType,
    val sourceRef: String,
    val recordedAt: String,
    val supersededBy: Long? = null,
    val deletedAt: String? = null,
)

@Serializable
data class ArchiveAnswer(
    val tripId: Long,
    val userId: Long,
    val qKey: String,
    val answer: String,
    val createdAt: String,
)

/** 旅行币流水：幂等键唯一兜底并发；balanceAfter 逐笔记（技术文档 8.1） */
@Serializable
data class CoinLedger(
    val id: Long,
    val spaceId: Long,
    val userId: Long,
    val kind: CoinKind,
    val delta: Int,
    val reason: String,
    val refId: Long? = null,
    val orderId: Long? = null,
    val balanceAfter: Int,
    val idemKey: String,
    val createdAt: String,
)

@Serializable
data class CoinOrder(
    val id: Long,
    val spaceId: Long,
    val userId: Long,
    val channel: String, // wechat | alipay
    val amountFen: Long,
    val coins: Int,
    val status: String,
    val providerTxnId: String? = null,
    val createdAt: String,
    val paidAt: String? = null,
)

@Serializable
data class Reminder(
    val id: Long,
    val spaceId: Long,
    val type: ReminderType,
    val dedupeKey: String,
    val facts: String,
    val target: String,
    val createdAt: String,
    val expiresAt: String? = null,
    val dismissedBy: Long? = null,
    val pushedAt: String? = null,
)

@Serializable
data class User(
    val id: Long,
    val phoneHash: String,
    val nickname: String? = null,
    val homeAdcode: Int? = null,
)

@Serializable
data class Member(
    val spaceId: Long,
    val userId: Long,
    val displayName: String,
    val joinedAt: String,
    val leftAt: String? = null,
)

@Serializable
data class Invite(
    val code: String,
    val spaceId: Long,
    val inviterId: Long,
    val expiresAt: String,
    val acceptedBy: Long? = null,
    val acceptedAt: String? = null,
)