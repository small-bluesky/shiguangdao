package com.shiguangdao.server.space

import com.shiguangdao.server.coins.CoinService
import com.shiguangdao.server.db.ChangeLogWriter
import com.shiguangdao.server.db.Invites
import com.shiguangdao.server.db.Members
import com.shiguangdao.server.db.Memories
import com.shiguangdao.server.db.Spaces
import com.shiguangdao.server.db.Sources
import com.shiguangdao.server.db.Spots
import com.shiguangdao.server.db.Trips
import com.shiguangdao.server.db.Users
import com.shiguangdao.server.http.forbidden
import com.shiguangdao.server.http.inviteConflict
import com.shiguangdao.server.http.inviteExpired
import com.shiguangdao.server.http.notFound
import com.shiguangdao.shared.CoinKind
import com.shiguangdao.shared.config.PendingConfig
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.util.Base64

/**
 * 空间服务（T2.2.2/T2.2.3，design §2.2.2(1) + §2.1.3.5 空间状态机）。
 *
 * 状态机：新建空间（设出发地、事务内送首次赠送币）→ 单人模式 → 对方接受邀请（有效期内）
 * → 双人空间（收藏合到一张地图、spot_want 归属保留、余额并入）。
 *
 * 出发地（F6-R5）：存 user.home_adcode；「双人共用、可改」实现为修改时同步空间内
 * 全部在册成员的 home_adcode——不改 18 表契约，双人查询结果一致。
 */
class SpaceService(private val db: Database) {

    private val coins = CoinService(db)

    companion object {
        /** 邀请有效期（小时）：初值 24，服务端可配（design §2.2.2：有效期由服务端配置） */
        const val INVITE_TTL_HOURS = 24L

        /**
         * 首次送币数量：M5 定价后回填 shared PendingConfig.firstGiftCoins（待定回填项）；
         * 开发期用默认值 10（够排一次的量级），回填后自动生效。
         */
        val FIRST_GIFT_COINS: Int get() = PendingConfig.firstGiftCoins ?: 10

        /** 邀请链接前缀：App 落地页/深链由客户端定义，服务端只拼 code */
        private const val INVITE_URL_BASE = "https://invite.shiguangdao.app"
    }

    data class MemberView(val userId: Long, val displayName: String)
    data class SpaceView(
        val spaceId: Long,
        val homeAdcode: Int?,
        val mode: String, // single | duo
        val members: List<MemberView>,
        val balance: Int,
    )
    data class InviteView(val code: String, val url: String, val expiresAt: OffsetDateTime)

    // ---------- T2.2.2 ----------

    /** 新建空间：设出发地、事务内送首次赠送币（F7-R2）；已有空间拒绝（一人一空间） */
    fun create(userId: Long, homeAdcode: Int, displayName: String?): SpaceView = transaction(db) {
        if (activeSpaceIdOf(userId) != null) throw forbidden("已有空间，不能重复创建")
        val nickname = Users.selectAll().where { Users.id eq userId }.firstOrNull()
            ?.let { it[Users.nickname] } ?: "我"
        val spaceId = Spaces.insert {} get Spaces.id
        Members.insert {
            it[Members.spaceId] = spaceId
            it[Members.userId] = userId
            it[Members.displayName] = displayName ?: nickname
        }
        Users.update({ Users.id eq userId }) { it[Users.homeAdcode] = homeAdcode }
        // 事务内送首次赠送币写 gift 流水（幂等键防重试重复送）
        coins.grantTx(spaceId, userId, FIRST_GIFT_COINS, CoinKind.GIFT, "新空间送币", "first-gift-$spaceId")
        ChangeLogWriter.record(spaceId, ChangeLogWriter.Entity.COIN, spaceId)
        viewOf(spaceId, userId)
    }

    /** 当前空间：成员昵称、出发地、余额、单人/双人状态；无空间 NOT_FOUND */
    fun current(userId: Long): SpaceView = transaction(db) {
        val spaceId = activeSpaceIdOf(userId) ?: throw notFound("尚未加入空间")
        viewOf(spaceId, userId)
    }

    /** 修改出发地（双人共用：同步空间内全部在册成员） */
    fun updateHomeAdcode(userId: Long, newAdcode: Int): SpaceView = transaction(db) {
        val spaceId = activeSpaceIdOf(userId) ?: throw notFound("尚未加入空间")
        val memberUserIds = activeMembersOf(spaceId).map { it[Members.userId] }
        Users.update({ Users.id inList memberUserIds }) { it[homeAdcode] = newAdcode }
        viewOf(spaceId, userId)
    }

    // ---------- T2.2.3 ----------

    /** 生成邀请：随机码 + 有效期（服务端配置） */
    fun createInvite(userId: Long): InviteView = transaction(db) {
        val spaceId = activeSpaceIdOf(userId) ?: throw notFound("尚未加入空间")
        val code = randomCode()
        val expiresAt = OffsetDateTime.now().plusHours(INVITE_TTL_HOURS)
        Invites.insert {
            it[Invites.code] = code
            it[Invites.spaceId] = spaceId
            it[Invites.inviterId] = userId
            it[Invites.expiresAt] = expiresAt
        }
        InviteView(code, "$INVITE_URL_BASE/$code", expiresAt)
    }

    /**
     * 接受邀请（F6-R4 / F6 异常 1/2）：
     * - 邀请不存在 → NOT_FOUND；已过期或已被使用 → INVITE_EXPIRED；
     * - 已在他人**双人**空间 → INVITE_CONFLICT（需先解绑，spec F6 异常 2）；
     * - 有自己的**单人**空间 → 合并加入（收藏/记忆/行程并入邀请方空间、余额并入、退出旧空间）；
     * - 无空间 → 直接加入。
     */
    fun acceptInvite(userId: Long, code: String): SpaceView = transaction(db) {
        val invite = Invites.selectAll().where { Invites.code eq code }.firstOrNull()
            ?: throw notFound("邀请不存在")
        if (invite[Invites.acceptedBy] != null || invite[Invites.expiresAt] < OffsetDateTime.now()) {
            throw inviteExpired()
        }
        val targetSpace = invite[Invites.spaceId]
        val current = activeSpaceIdOf(userId)
        when {
            current == targetSpace -> throw inviteConflict("你已在该空间")
            current != null && isDuoSpace(current) -> throw inviteConflict("需先解绑当前空间")
            current != null -> mergeInto(userId, current, targetSpace)
            else -> joinSpace(userId, targetSpace)
        }
        Invites.update({ Invites.code eq code }) {
            it[acceptedBy] = userId
            it[acceptedAt] = OffsetDateTime.now()
        }
        viewOf(targetSpace, userId)
    }

    // ---------- 内部 ----------

    /** 用户当前在册空间（left_at 为空）；无则 null */
    private fun activeSpaceIdOf(userId: Long): Long? =
        Members.selectAll()
            .where { (Members.userId eq userId) and Members.leftAt.isNull() }
            .firstOrNull()?.get(Members.spaceId)

    private fun activeMembersOf(spaceId: Long) =
        Members.selectAll().where { (Members.spaceId eq spaceId) and Members.leftAt.isNull() }.toList()

    private fun isDuoSpace(spaceId: Long): Boolean = activeMembersOf(spaceId).size >= 2

    private fun viewOf(spaceId: Long, userId: Long): SpaceView {
        val members = activeMembersOf(spaceId)
        val me = Users.selectAll().where { Users.id eq userId }.first()
        val balance = coins.balance(spaceId)
        return SpaceView(
            spaceId = spaceId,
            homeAdcode = me[Users.homeAdcode],
            mode = if (members.size >= 2) "duo" else "single",
            members = members.map { MemberView(it[Members.userId], it[Members.displayName]) },
            balance = balance,
        )
    }

    /** 无空间用户直接加入目标空间；出发地统一为空间现有值（双人共用） */
    private fun joinSpace(userId: Long, spaceId: Long) {
        insertMember(userId, spaceId)
        unifyHome(userId, spaceId)
    }

    /**
     * 单人空间合并进目标空间（design §2.1.3.5「收藏合到一张地图」）：
     * 1) source/spot/memory/trip 的 space_id 改到目标空间，spot_want 归属保留（行不动）；
     * 2) 搬迁实体逐条写变更日志（对方打开 App 即可见，F4-R17）；
     * 3) 旧空间余额并入目标空间（一笔 gift 入账，幂等键防重试）；
     * 4) 旧空间 member 写 left_at，新空间插入 member；出发地统一。
     */
    private fun mergeInto(userId: Long, fromSpace: Long, toSpace: Long) {
        val movedSpots = Spots.selectAll().where { Spots.spaceId eq fromSpace }.map { it[Spots.id] }
        val movedTrips = Trips.selectAll().where { Trips.spaceId eq fromSpace }.map { it[Trips.id] }
        val movedMemories = Memories.selectAll().where { Memories.spaceId eq fromSpace }.map { it[Memories.id] }

        Sources.update({ Sources.spaceId eq fromSpace }) { it[spaceId] = toSpace }
        Spots.update({ Spots.spaceId eq fromSpace }) { it[spaceId] = toSpace }
        Memories.update({ Memories.spaceId eq fromSpace }) { it[spaceId] = toSpace }
        Trips.update({ Trips.spaceId eq fromSpace }) { it[spaceId] = toSpace }

        movedSpots.forEach { ChangeLogWriter.record(toSpace, ChangeLogWriter.Entity.SPOT, it) }
        movedTrips.forEach { ChangeLogWriter.record(toSpace, ChangeLogWriter.Entity.TRIP, it) }
        movedMemories.forEach { ChangeLogWriter.record(toSpace, ChangeLogWriter.Entity.MEMORY, it) }

        // 余额并入：旧空间流水留在原处（历史可查），余额以一笔 gift 入账并入目标空间
        val fromBalance = coins.balance(fromSpace)
        if (fromBalance > 0) {
            coins.grantTx(toSpace, userId, fromBalance, CoinKind.GIFT, "空间合并并入", "merge-$fromSpace-$toSpace")
            ChangeLogWriter.record(toSpace, ChangeLogWriter.Entity.COIN, toSpace)
        }

        Members.update({ (Members.spaceId eq fromSpace) and (Members.userId eq userId) }) {
            it[leftAt] = OffsetDateTime.now()
        }
        insertMember(userId, toSpace)
        unifyHome(userId, toSpace)
    }

    private fun insertMember(userId: Long, spaceId: Long) {
        val nickname = Users.selectAll().where { Users.id eq userId }.firstOrNull()
            ?.let { it[Users.nickname] } ?: "我"
        Members.insert {
            it[Members.spaceId] = spaceId
            it[Members.userId] = userId
            it[Members.displayName] = nickname
        }
    }

    /** 出发地统一为空间现有值（双人共用，F6-R5） */
    private fun unifyHome(userId: Long, spaceId: Long) {
        val existing = activeMembersOf(spaceId)
            .firstOrNull { it[Members.userId] != userId }
            ?.let { other ->
                Users.selectAll().where { Users.id eq other[Members.userId] }.firstOrNull()
                    ?.get(Users.homeAdcode)
            }
        if (existing != null) {
            Users.update({ Users.id eq userId }) { it[homeAdcode] = existing }
        }
    }

    /** 邀请码：24 字符 URL 安全随机（SecureRandom） */
    private fun randomCode(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}