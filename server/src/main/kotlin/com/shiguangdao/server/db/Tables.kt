package com.shiguangdao.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.javatime.date
import org.jetbrains.exposed.sql.javatime.timestampWithTimeZone

/**
 * Exposed 表定义（T2.1.1），与 db/schema.sql 逐列对齐（design §2.3.2，18 张表）。
 * 结构唯一事实源是 schema.sql；本文件只做访问映射，两处修改必须同步。
 * 时间列一律 TIMESTAMPTZ（存 UTC，显示按 Asia/Shanghai）。
 */

/** 1. 用户（手机号仅存哈希） */
object Users : IslandTable("\"user\"") {
    val id = long("id").autoIncrement()
    val phoneHash = varchar("phone_hash", 64)
    val nickname = varchar("nickname", 30).nullable()
    val avatar = varchar("avatar", 200).nullable()
    val homeAdcode = integer("home_adcode").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** 2. 空间 */
object Spaces : IslandTable("space") {
    val id = long("id").autoIncrement()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 3. 空间成员（一人一空间由 uk_member_active_space 部分唯一索引保证） */
object Members : IslandTable("member") {
    val spaceId = long("space_id")
    val userId = long("user_id")
    val displayName = varchar("display_name", 30)
    val joinedAt = timestampWithTimeZone("joined_at")
    val leftAt = timestampWithTimeZone("left_at").nullable()
    override val primaryKey = PrimaryKey(spaceId, userId)
}

/** 4. 邀请 */
object Invites : IslandTable("invite") {
    val code = varchar("code", 32)
    val spaceId = long("space_id")
    val inviterId = long("inviter_id")
    val expiresAt = timestampWithTimeZone("expires_at")
    val acceptedBy = long("accepted_by").nullable()
    val acceptedAt = timestampWithTimeZone("accepted_at").nullable()
    override val primaryKey = PrimaryKey(code)
}

/** 5. 来源笔记（不存正文、不存图） */
object Sources : IslandTable("source") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val kind = varchar("kind", 16)
    val shortUrl = varchar("short_url", 500).nullable()
    val title = varchar("title", 200).nullable()
    val wish = varchar("wish", 200).nullable()
    val author = varchar("author", 60).nullable()
    val publishedOn = varchar("published_on", 10).nullable()
    val createdBy = long("created_by")
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 6. 点位（双坐标分离；visited_at 只由存档确认写） */
object Spots : IslandTable("spot") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val cityAdcode = integer("city_adcode")
    val name = varchar("name", 30)
    val kind = varchar("kind", 4)
    val dish = varchar("dish", 40).nullable()
    val how = varchar("how", 30).nullable()
    val bestTime = jsonb("best_time").nullable()
    val amapPoiId = varchar("amap_poi_id", 32).nullable()
    val poiLng = double("poi_lng").nullable()
    val poiLat = double("poi_lat").nullable()
    val lng = double("lng").nullable()
    val lat = double("lat").nullable()
    val matchScore = float("match_score").nullable()
    val status = varchar("status", 12)
    val candidates = jsonb("candidates").nullable()
    val visitedAt = timestampWithTimeZone("visited_at").nullable()
    val sourceId = long("source_id").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 7. 谁想去（一行一个人；两行都在 = 都想去） */
object SpotWants : IslandTable("spot_want") {
    val spotId = long("spot_id")
    val userId = long("user_id")
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(spotId, userId)
}

/** 8. 行程（版本化） */
object Trips : IslandTable("trip") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val cityAdcode = integer("city_adcode")
    val startDate = date("start_date")
    val days = short("days")
    val pace = varchar("pace", 4)
    val arriveAt = varchar("arrive_at", 5).nullable()
    val status = varchar("status", 10)
    val version = integer("version")
    val createdBy = long("created_by")
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 9. 行程停靠（按版本） */
object TripStops : IslandTable("trip_stop") {
    val tripId = long("trip_id")
    val version = integer("version")
    val day = short("day")
    val seq = short("seq")
    val spotId = long("spot_id")
    val arrive = varchar("arrive", 5)
    val leave = varchar("leave", 5)
    val mode = varchar("mode", 4)
    val stepsEst = integer("steps_est")
    override val primaryKey = PrimaryKey(tripId, version, day, seq)
}

/** 10. 没排进（六种原因码） */
object TripSkips : IslandTable("trip_skip") {
    val tripId = long("trip_id")
    val version = integer("version")
    val spotId = long("spot_id")
    val reason = varchar("reason", 8)
    val swapSpotId = long("swap_spot_id").nullable()
    override val primaryKey = PrimaryKey(tripId, version, spotId)
}

/** 11. 记忆（覆盖不删除） */
object Memories : IslandTable("memory") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val scope = varchar("scope", 8)
    val memberId = long("member_id").nullable()
    val kind = varchar("kind", 16)
    val value = varchar("value", 60).nullable()
    val text = varchar("text", 60)
    val sourceType = varchar("source_type", 12)
    val sourceRef = varchar("source_ref", 80).nullable()
    val recordedAt = timestampWithTimeZone("recorded_at")
    val supersededBy = long("superseded_by").nullable()
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** 12. 存档回答（两人分别回答，冲突两条都留） */
object ArchiveAnswers : IslandTable("archive_answer") {
    val tripId = long("trip_id")
    val userId = long("user_id")
    val qKey = varchar("q_key", 20)
    val answer = varchar("answer", 200)
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(tripId, userId, qKey)
}

/** 13. 充值订单 */
object CoinOrders : IslandTable("coin_order") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val userId = long("user_id")
    val channel = varchar("channel", 8)
    val amountFen = long("amount_fen")
    val coins = integer("coins")
    val status = varchar("status", 12)
    val providerTxnId = varchar("provider_txn_id", 64).nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val paidAt = timestampWithTimeZone("paid_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** 14. 旅行币流水（idem_key 唯一；逐笔 balance_after；扣减行 ref_id 指向被扣入账行） */
object CoinLedgers : IslandTable("coin_ledger") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val userId = long("user_id")
    val kind = varchar("kind", 4)
    val delta = integer("delta")
    val reason = varchar("reason", 40)
    val refId = long("ref_id").nullable()
    val orderId = long("order_id").nullable()
    val balanceAfter = integer("balance_after")
    val idemKey = varchar("idem_key", 68)
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 15. 提醒（去重键可追溯） */
object Reminders : IslandTable("reminder") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val type = varchar("type", 12)
    val dedupeKey = varchar("dedupe_key", 80)
    val facts = jsonb("facts").nullable()
    val target = varchar("target", 40).nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at").nullable()
    val dismissedBy = long("dismissed_by").nullable()
    val dismissedAt = timestampWithTimeZone("dismissed_at").nullable()
    val pushedAt = timestampWithTimeZone("pushed_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** 16. 用量记录（不记用户输入内容） */
object UsageLogs : IslandTable("usage_log") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id").nullable()
    val action = varchar("action", 20)
    val llmIn = integer("llm_in").nullable()
    val llmOut = integer("llm_out").nullable()
    val ocrPages = integer("ocr_pages").nullable()
    val amapSearch = integer("amap_search").nullable()
    val amapDistance = integer("amap_distance").nullable()
    val weather = integer("weather").nullable()
    val ms = integer("ms").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** 17. 设置 */
object Settings : IslandTable("setting") {
    val userId = long("user_id")
    val clipboardOn = bool("clipboard_on")
    val pushOn = bool("push_on")
    override val primaryKey = PrimaryKey(userId)
}

/** 18. 变更日志（增量同步，空间内单调 cursor） */
object ChangeLogs : IslandTable("change_log") {
    val id = long("id").autoIncrement()
    val spaceId = long("space_id")
    val cursor = long("cursor")
    val entity = varchar("entity", 12)
    val entityId = long("entity_id")
    val op = varchar("op", 6)
    val payload = jsonb("payload").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}