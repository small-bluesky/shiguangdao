package com.shiguangdao.server.space

import com.shiguangdao.server.TestPg
import com.shiguangdao.server.db.CoinLedgers
import com.shiguangdao.server.db.Invites
import com.shiguangdao.server.db.SpotWants
import com.shiguangdao.server.db.Spots
import com.shiguangdao.server.db.Users
import com.shiguangdao.server.http.ApiException
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * T2.2.2/T2.2.3 验收出口（tasks.md）：
 * 1) 新建空间 → coin_ledger 出现 gift 入账且余额正确；
 * 2) 修改出发地后对方查询可见；
 * 3) A 邀请 B 接受后，B 存过的点在 A 地图可见（数据层：spot 归入 A 空间、spot_want 归属保留、双人状态生效）；
 * 4) 过期码与冲突码用例通过。
 */
class SpaceServiceTest {

    private lateinit var db: Database
    private lateinit var service: SpaceService
    private var userA: Long = 0
    private var userB: Long = 0

    @BeforeEach
    fun setup() {
        db = TestPg.newDatabase()
        service = SpaceService(db)
        val (a, b) = transaction(db) {
            val a = Users.insert { it[phoneHash] = "hash-A" } get Users.id
            val b = Users.insert { it[phoneHash] = "hash-B" } get Users.id
            a to b
        }
        userA = a
        userB = b
    }

    /** B 在自己单人空间存一个点（模拟存链接后） */
    private fun bSavesSpot(name: String = "八大关"): Long {
        val bSpace = service.current(userB).spaceId
        return transaction(db) {
            Spots.insert {
                it[spaceId] = bSpace
                it[cityAdcode] = 370200
                it[Spots.name] = name
                it[kind] = "街区"
                it[status] = "confirmed"
            } get Spots.id
        }.also { spotId ->
            transaction(db) {
                SpotWants.insert {
                    it[SpotWants.spotId] = spotId
                    it[SpotWants.userId] = userB
                }
            }
        }
    }

    @Test
    fun `新建空间送首次赠送币且余额正确`() {
        val view = service.create(userA, 370200, "耿耿")
        assertEquals("single", view.mode)
        assertEquals(1, view.members.size)
        assertEquals(SpaceService.FIRST_GIFT_COINS, view.balance)
        assertEquals(370200, view.homeAdcode)
        // coin_ledger 出现 gift 入账（验收出口）
        val giftRows = transaction(db) {
            CoinLedgers.selectAll().where { CoinLedgers.kind eq "gift" }.toList()
        }
        assertEquals(1, giftRows.size)
        assertEquals(SpaceService.FIRST_GIFT_COINS, giftRows[0][CoinLedgers.delta])
        assertEquals(SpaceService.FIRST_GIFT_COINS, giftRows[0][CoinLedgers.balanceAfter])
    }

    @Test
    fun `已有空间再建被拒绝（一人一空间）`() {
        service.create(userA, 370200, "耿耿")
        val ex = assertFailsWith<ApiException> { service.create(userA, 110000, "耿耿2") }
        assertEquals("FORBIDDEN", ex.code)
    }

    @Test
    fun `无空间查 current 返回 NOT_FOUND`() {
        val ex = assertFailsWith<ApiException> { service.current(userA) }
        assertEquals("NOT_FOUND", ex.code)
    }

    @Test
    fun `修改出发地后对方查询可见（双人共用）`() {
        service.create(userA, 370200, "耿耿")
        service.create(userB, 110000, "余淮")
        val invite = service.createInvite(userA)
        service.acceptInvite(userB, invite.code)

        // A 修改出发地 → B 查询可见同值（验收出口）
        service.updateHomeAdcode(userA, 230100)
        val bView = service.current(userB)
        assertEquals(230100, bView.homeAdcode)
        assertEquals("duo", bView.mode)
        assertEquals(2, bView.members.size)
    }

    @Test
    fun `A 邀请 B 接受后 B 存过的点在 A 空间可见且归属保留`() {
        val aSpace = service.create(userA, 370200, "耿耿").spaceId
        service.create(userB, 110000, "余淮")
        val spotId = bSavesSpot()

        val invite = service.createInvite(userA)
        val bView = service.acceptInvite(userB, invite.code)

        // B 并入 A 的空间，双人状态生效
        assertEquals(aSpace, bView.spaceId)
        assertEquals("duo", bView.mode)
        // B 存过的点在 A 地图可见（spot 归入 A 空间）
        val spot = transaction(db) { Spots.selectAll().where { Spots.id eq spotId }.first() }
        assertEquals(aSpace, spot[Spots.spaceId])
        // spot_want 归属保留（B 想去）
        val want = transaction(db) { SpotWants.selectAll().where { SpotWants.spotId eq spotId }.toList() }
        assertEquals(1, want.size)
        assertEquals(userB, want[0][SpotWants.userId])
        // B 的首次送币余额并入 A 空间
        assertEquals(SpaceService.FIRST_GIFT_COINS * 2, bView.balance)
        // B 在旧空间已退出（一人一空间：active 行只有一条且指向 A 空间）
        val activeOfB = service.current(userB)
        assertEquals(aSpace, activeOfB.spaceId)
    }

    @Test
    fun `无空间用户接受邀请直接加入`() {
        service.create(userA, 370200, "耿耿")
        val invite = service.createInvite(userA)
        val view = service.acceptInvite(userB, invite.code)
        assertEquals("duo", view.mode)
        assertEquals(2, view.members.size)
    }

    @Test
    fun `过期邀请返回 INVITE_EXPIRED`() {
        service.create(userA, 370200, "耿耿")
        // 手工插入一条已过期邀请
        transaction(db) {
            Invites.insert {
                it[code] = "expired-code"
                it[spaceId] = service.current(userA).spaceId
                it[inviterId] = userA
                it[expiresAt] = OffsetDateTime.now().minusHours(1)
            }
        }
        val ex = assertFailsWith<ApiException> { service.acceptInvite(userB, "expired-code") }
        assertEquals("INVITE_EXPIRED", ex.code)
    }

    @Test
    fun `已在双人空间接受他人邀请返回 INVITE_CONFLICT`() {
        // A+B 组成双人空间
        service.create(userA, 370200, "耿耿")
        service.create(userB, 110000, "余淮")
        val inviteA = service.createInvite(userA)
        service.acceptInvite(userB, inviteA.code)
        // C 建空间邀请 B（B 已在双人空间）→ 冲突（spec F6 异常 2：需先解绑）
        val userC = transaction(db) { Users.insert { it[phoneHash] = "hash-C" } get Users.id }
        service.create(userC, 310000, "路星河")
        val inviteC = service.createInvite(userC)
        val ex = assertFailsWith<ApiException> { service.acceptInvite(userB, inviteC.code) }
        assertEquals("INVITE_CONFLICT", ex.code)
    }

    @Test
    fun `邀请码只能使用一次`() {
        service.create(userA, 370200, "耿耿")
        val invite = service.createInvite(userA)
        service.acceptInvite(userB, invite.code)
        // 同码再被第三人接受 → 已被使用，按过期拒绝
        val userC = transaction(db) { Users.insert { it[phoneHash] = "hash-C" } get Users.id }
        val ex = assertFailsWith<ApiException> { service.acceptInvite(userC, invite.code) }
        assertEquals("INVITE_EXPIRED", ex.code)
    }

    @Test
    fun `邀请方自己接受自己的邀请返回冲突`() {
        service.create(userA, 370200, "耿耿")
        val invite = service.createInvite(userA)
        val ex = assertFailsWith<ApiException> { service.acceptInvite(userA, invite.code) }
        assertEquals("INVITE_CONFLICT", ex.code)
    }

    @Test
    fun `合并后变更日志可追溯（对方打开 App 可见）`() {
        val aSpace = service.create(userA, 370200, "耿耿").spaceId
        service.create(userB, 110000, "余淮")
        bSavesSpot()
        val invite = service.createInvite(userA)
        service.acceptInvite(userB, invite.code)
        // 搬迁的 spot 与并入的 coin 都写了变更日志（B 旧空间的历史日志不属于 A 空间，属预期）
        val logs = transaction(db) {
            com.shiguangdao.server.db.ChangeLogs.selectAll().toList()
        }
        val aLogs = logs.filter { it[com.shiguangdao.server.db.ChangeLogs.spaceId] == aSpace }
        val entities = aLogs.map { it[com.shiguangdao.server.db.ChangeLogs.entity] }
        assertTrue("spot" in entities, "合并的点位应写变更日志")
        assertTrue("coin" in entities, "余额并入应写变更日志")
        assertTrue(aLogs.isNotEmpty())
    }
}