package com.shiguangdao.server.coins

import com.shiguangdao.server.TestPg
import com.shiguangdao.server.db.CoinLedgers
import com.shiguangdao.server.db.CoinOrders
import com.shiguangdao.server.db.Spaces
import com.shiguangdao.server.db.Users
import com.shiguangdao.server.http.ApiException
import com.shiguangdao.shared.CoinKind
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T3.2.3 验收出口（tasks.md）：
 * 1) 扣序单测（混合 gift/paid）通过——先扣 gift，不足按充值先后扣 paid，逐笔 balance_after；
 * 2) 并发同 idem_key 只插一行。
 * 另覆盖：余额不足拒绝不写行（F7-A1 片段）、幂等重放（F7-A2）、grant 幂等入账（F7-R10）。
 */
class CoinServiceTest {

    private lateinit var db: Database
    private lateinit var service: CoinService
    private var spaceId: Long = 0
    private var userId: Long = 0

    @BeforeEach
    fun setup() {
        db = TestPg.newDatabase()
        service = CoinService(db)
        val (s, u) = transaction(db) {
            val s = Spaces.insert {} get Spaces.id
            val u = Users.insert { it[phoneHash] = "hash-coin" } get Users.id
            s to u
        }
        spaceId = s
        userId = u
    }

    /** 流水行快照：[kind, delta, balanceAfter, refId, idemKey] */
    private fun ledgerRows(): List<List<Any?>> = transaction(db) {
        CoinLedgers.selectAll().orderBy(CoinLedgers.id).map {
            listOf<Any?>(
                it[CoinLedgers.kind],
                it[CoinLedgers.delta],
                it[CoinLedgers.balanceAfter],
                it[CoinLedgers.refId],
                it[CoinLedgers.idemKey],
            )
        }
    }

    private fun ledgerCount(): Long = transaction(db) { CoinLedgers.selectAll().count() }

    @Test
    fun `扣序 混合币种先扣gift再按充值先后扣paid且逐笔balance_after`() {
        // 首次赠送 10 币；充值两笔订单：先 20 后 30
        // （coin_order 表名含 ORDER 词根，Exposed 的 RETURNING 表限定引用在 PG 上解析失败，
        //   测试数据走原生 SQL；正式订单服务 T5.1.1 接入时再评估 Exposed 映射细节）
        val order1 = TestPg.rawQuery(
            db,
            "INSERT INTO coin_order (space_id, user_id, channel, amount_fen, coins, status) " +
                "VALUES ($spaceId, $userId, 'wechat', 2000, 20, 'paid') RETURNING id",
        ) { rs -> rs.next(); rs.getLong(1) }
        val order2 = TestPg.rawQuery(
            db,
            "INSERT INTO coin_order (space_id, user_id, channel, amount_fen, coins, status) " +
                "VALUES ($spaceId, $userId, 'alipay', 3000, 30, 'paid') RETURNING id",
        ) { rs -> rs.next(); rs.getLong(1) }
        service.grant(spaceId, userId, 10, CoinKind.GIFT, "新空间送币", "g1")
        service.grant(spaceId, userId, 20, CoinKind.PAID, "充值", "p1", orderId = order1)
        service.grant(spaceId, userId, 30, CoinKind.PAID, "充值", "p2", orderId = order2)

        // 排程扣 25：先扣 gift 10，再从第一笔充值扣 15
        val result = service.deduct(spaceId, userId, 25, "排程", idemKey = "d1")
        assertFalse(result.replayed)
        assertEquals(35, result.balanceAfter)

        val rows = ledgerRows()
        // 入账三行 + 扣减两行
        assertEquals(5, rows.size)
        // 逐笔 balance_after：10 → 30 → 60 → 50（扣 gift 10）→ 35（扣 paid 15）
        assertEquals(listOf<Any?>("gift", 10, 10, null, "g1"), rows[0])
        assertEquals(listOf<Any?>("paid", 20, 30, null, "p1"), rows[1])
        assertEquals(listOf<Any?>("paid", 30, 60, null, "p2"), rows[2])
        assertEquals(listOf<Any?>("gift", -10, 50, 1L, "d1"), rows[3])
        assertEquals(listOf<Any?>("paid", -15, 35, 2L, "d1#2"), rows[4])

        // 各笔剩余：第一笔充值 20-15=5；第二笔 30；gift 0
        assertEquals(0, service.giftRemaining(spaceId))
        val lots = service.paidLots(spaceId)
        assertEquals(2, lots.size)
        assertEquals(5, lots[0].remaining)
        assertEquals(30, lots[1].remaining)
        assertEquals(35, service.balance(spaceId))
    }

    @Test
    fun `余额不足抛INSUFFICIENT_COINS且不写任何行`() {
        service.grant(spaceId, userId, 10, CoinKind.GIFT, "新空间送币", "g1")
        val before = ledgerCount()
        val ex = assertFailsWith<ApiException> {
            service.deduct(spaceId, userId, 11, "排程", idemKey = "d1")
        }
        assertEquals("INSUFFICIENT_COINS", ex.code)
        assertEquals(before, ledgerCount(), "失败路径不写任何流水行（失败不扣 F7-A1）")
        assertEquals(10, service.balance(spaceId))
    }

    @Test
    fun `同idem_key重发返回原结果不重复扣`() {
        service.grant(spaceId, userId, 50, CoinKind.GIFT, "新空间送币", "g1")
        val first = service.deduct(spaceId, userId, 20, "排程", idemKey = "k1")
        assertEquals(30, first.balanceAfter)
        assertFalse(first.replayed)

        val rowsAfterFirst = ledgerCount()

        // 同幂等键重发：返回原结果，不重复扣
        val second = service.deduct(spaceId, userId, 20, "排程", idemKey = "k1")
        assertTrue(second.replayed, "幂等重放")
        assertEquals(30, second.balanceAfter)

        assertEquals(rowsAfterFirst, ledgerCount(), "重发不产生新流水")
    }

    @Test
    fun `grant幂等同idem_key只入账一次`() {
        val b1 = service.grant(spaceId, userId, 10, CoinKind.GIFT, "新空间送币", "g1")
        val b2 = service.grant(spaceId, userId, 10, CoinKind.GIFT, "新空间送币", "g1")
        assertEquals(10, b1)
        assertEquals(10, b2, "重发返回原余额")
        assertEquals(1L, ledgerCount(), "只入账一次（充值幂等 F7-R10）")
    }

    @Test
    fun `并发同idem_key只扣一次`() {
        service.grant(spaceId, userId, 50, CoinKind.PAID, "充值", "p1")

        val ready = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val futures = (0..1).map {
            pool.submit<Pair<Int, Boolean>> {
                ready.await()
                runCatching { service.deduct(spaceId, userId, 10, "排程", idemKey = "conc") }
                    .let { (it.getOrNull()?.balanceAfter ?: -1) to (it.getOrNull()?.replayed ?: false) }
            }
        }
        ready.countDown()
        pool.shutdown()
        pool.awaitTermination(60, TimeUnit.SECONDS)
        val results = futures.map { it.get() }

        // 两个并发请求，恰一个真实扣减（replayed=false），另一个幂等重放（replayed=true）
        assertEquals(40, results[0].first)
        assertEquals(40, results[1].first)
        assertEquals(1, results.count { !it.second }, "恰一次真实扣减")
        assertEquals(1, results.count { it.second }, "另一并发请求幂等收敛")

        // 首行（原 idem_key）只插一行
        val idemRows = transaction(db) {
            CoinLedgers.selectAll().where { CoinLedgers.idemKey eq "conc" }.count()
        }
        assertEquals(1L, idemRows, "并发同 idem_key 只插一行")
        assertEquals(40, service.balance(spaceId))
    }

    @Test
    fun `余额不足时余额不变（先算后扣失败不扣）`() {
        service.grant(spaceId, userId, 10, CoinKind.GIFT, "新空间送币", "g1")
        val ex = runCatching { service.deduct(spaceId, userId, 999, "排程", idemKey = "d1") }
        assertTrue(ex.isFailure)
        assertEquals(10, service.balance(spaceId), "余额不变（F7-A1）")
    }
}