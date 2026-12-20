package com.shiguangdao.server.coins

import com.shiguangdao.server.db.CoinLedgers
import com.shiguangdao.server.db.Spaces
import com.shiguangdao.server.db.ChangeLogWriter
import com.shiguangdao.server.http.insufficientCoins
import com.shiguangdao.shared.CoinKind
import com.shiguangdao.shared.rules.CoinRules
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction

/**
 * 扣币账本 coin-service（T3.2.3，design §2.1.3.4 / 技术文档 8.1）。
 *
 * 规则：
 * - 两种币分开记：流水行 kind ∈ {paid, gift}；
 * - 扣序：先扣赠送币，不足按充值先后扣充值币（分配明细由 shared CoinRules 纯计算）；
 * - 逐笔 balance_after：退款按笔折算有据可查（F7-R7/F7-A3）；
 * - 幂等：`coin_ledger.idem_key` 唯一约束兜底并发（F7-R6/F7-A2）；
 *   一次扣减产生多行时，首行用原 idem_key，后续行用 `{idemKey}#n`；
 * - 失败不扣：余额不足抛 [insufficientCoins]，不写任何行（F7-A1）；
 * - 并发串行化：同空间扣币通过 space 行 FOR UPDATE 锁串行。
 *
 * 事务约定：本类的写方法要求调用方已在事务内（先算后扣——trip-service T3.2.2
 * 在同一事务里完成「扣币+存行程版本+变更日志」）；[grant]/[deduct] 提供自开事务的便捷入口。
 */
class CoinService(private val db: Database) {

    data class DeductResult(val balanceAfter: Int, val replayed: Boolean)

    // ---------- 查询 ----------

    /** 当前总余额 */
    fun balance(spaceId: Long): Int = transaction(db) {
        CoinLedgers.selectAll()
            .where { CoinLedgers.spaceId eq spaceId }
            .orderBy(CoinLedgers.id to SortOrder.DESC)
            .limit(1)
            .firstOrNull()?.get(CoinLedgers.balanceAfter) ?: 0
    }

    /** 赠送币余额 */
    fun giftRemaining(spaceId: Long): Int = transaction(db) { giftRemainingTx(spaceId) }

    private fun giftRemainingTx(spaceId: Long): Int {
        val rows = CoinLedgers.selectAll().where { (CoinLedgers.spaceId eq spaceId) and (CoinLedgers.kind eq "gift") }
        return rows.sumOf { it[CoinLedgers.delta] }
    }

    /** 充值币各笔余额（按充值先后），供 CoinRules.allocate 与退款按笔折算 */
    fun paidLots(spaceId: Long): List<CoinRules.PaidLot> = transaction(db) { paidLotsTx(spaceId) }

    private fun paidLotsTx(spaceId: Long): List<CoinRules.PaidLot> {
        val all = CoinLedgers.selectAll()
            .where { CoinLedgers.spaceId eq spaceId }
            .orderBy(CoinLedgers.id to SortOrder.ASC)
            .toList()
        val deductionsByRef = all.filter { it[CoinLedgers.delta] < 0 }
            .groupBy { it[CoinLedgers.refId] }
        return all.filter { it[CoinLedgers.kind] == "paid" && it[CoinLedgers.delta] > 0 }
            .map { row ->
                val taken = deductionsByRef[row[CoinLedgers.id]]?.sumOf { it[CoinLedgers.delta] } ?: 0
                CoinRules.PaidLot(ledgerId = row[CoinLedgers.id], remaining = row[CoinLedgers.delta] + taken)
            }
    }

    // ---------- 写入（要求在事务内调用 XxxTx 版本；便捷版自开事务） ----------

    /** 入账（赠送/充值）。幂等：同 idem_key 重发不重复入账，返回原余额。@return 入账后余额 */
    fun grant(
        spaceId: Long, userId: Long, amount: Int, kind: CoinKind, reason: String,
        idemKey: String, orderId: Long? = null,
    ): Int = transaction(db) { grantTx(spaceId, userId, amount, kind, reason, idemKey, orderId) }

    fun grantTx(
        spaceId: Long, userId: Long, amount: Int, kind: CoinKind, reason: String,
        idemKey: String, orderId: Long? = null,
    ): Int {
        require(amount > 0) { "入账必须为正数" }
        check(TransactionManager.currentOrNull() != null) { "grantTx 必须在数据库事务内调用" }
        lockSpace(spaceId)
        replay(spaceId, idemKey)?.let { return it }
        val newBalance = balanceTx(spaceId) + amount
        insertLedger(spaceId, userId, kind.name.lowercase(), amount, reason, null, orderId, newBalance, idemKey)
        return newBalance
    }

    /**
     * 扣减（排程/改程，调用方须已确认「算法与校验全部通过」——先算后扣）。
     * 余额不足抛 INSUFFICIENT_COINS，不写任何行；同 idem_key 重发返回原结果（replayed=true）。
     * @return 扣减后余额 + 是否幂等重放
     */
    fun deduct(
        spaceId: Long, userId: Long, cost: Int, reason: String,
        refId: Long? = null, idemKey: String,
    ): DeductResult = transaction(db) { deductTx(spaceId, userId, cost, reason, refId, idemKey) }

    fun deductTx(
        spaceId: Long, userId: Long, cost: Int, reason: String,
        refId: Long? = null, idemKey: String,
    ): DeductResult {
        require(cost > 0) { "扣币数必须为正" }
        check(TransactionManager.currentOrNull() != null) { "deductTx 必须在数据库事务内调用" }
        lockSpace(spaceId)
        // 拿到空间锁后重放检查：并发重试在此处收敛（READ_COMMITTED 下可见已提交的行）
        replay(spaceId, idemKey)?.let { return DeductResult(it, replayed = true) }

        val giftLots = giftEntryRows(spaceId)
        val giftRemaining = giftRemainingTx(spaceId)
        val paidLots = paidLotsTx(spaceId)
        val deductions = CoinRules.allocate(giftRemaining, paidLots, cost)
            ?: throw insufficientCoins()

        var running = balanceTx(spaceId)
        var seq = 0
        // gift 部分：Deduction.ledgerId=0 是 CoinRules 的「gift 池」约定；
        // 服务端按 gift 入账行先后逐行落账（与 paid 同理），保证「扣到哪一笔」可查。
        for (d in deductions) {
            if (d.kind == CoinKind.GIFT) {
                var left = d.amount
                for (g in giftLots) {
                    if (left <= 0) break
                    val remaining = g.remaining ?: 0
                    if (remaining <= 0) continue
                    val take = minOf(remaining, left)
                    running -= take
                    seq++
                    insertLedger(spaceId, userId, "gift", -take, reason, g.id, null, running, idemKeyFor(idemKey, seq))
                    left -= take
                }
            } else {
                running -= d.amount
                seq++
                insertLedger(
                    spaceId, userId, "paid", -d.amount, reason, d.ledgerId, null,
                    running, idemKeyFor(idemKey, seq),
                )
            }
        }
        return DeductResult(running, replayed = false)
    }

    // ---------- 内部 ----------

    /** 空间行锁：同空间扣币串行化（design 2.1.3.4 的 SELECT 余额 FOR UPDATE 的落点） */
    private fun lockSpace(spaceId: Long) {
        Spaces.selectAll().where { Spaces.id eq spaceId }.forUpdate().firstOrNull()
            ?: error("空间 $spaceId 不存在")
    }

    private fun balanceTx(spaceId: Long): Int =
        CoinLedgers.selectAll()
            .where { CoinLedgers.spaceId eq spaceId }
            .orderBy(CoinLedgers.id to SortOrder.DESC)
            .limit(1)
            .firstOrNull()?.get(CoinLedgers.balanceAfter) ?: 0

    /** 幂等重放：查该 idemKey（含 #n 派生行）已处理的最终余额 */
    private fun replay(spaceId: Long, idemKey: String): Int? =
        CoinLedgers.selectAll()
            .where {
                (CoinLedgers.spaceId eq spaceId) and
                    ((CoinLedgers.idemKey eq idemKey) or (CoinLedgers.idemKey eq "${idemKey}#%"))
            }
            .orderBy(CoinLedgers.id to SortOrder.DESC)
            .limit(1)
            .firstOrNull()?.get(CoinLedgers.balanceAfter)

    /** 首行用原 idem_key，后续行 `#n`（n 从 2 起） */
    private fun idemKeyFor(idemKey: String, seq: Int): String = if (seq == 1) idemKey else "$idemKey#$seq"

    private fun giftEntryRows(spaceId: Long): List<GiftEntry> {
        val all = CoinLedgers.selectAll()
            .where { CoinLedgers.spaceId eq spaceId }
            .orderBy(CoinLedgers.id to SortOrder.ASC)
            .toList()
        val deductionsByRef = all.filter { it[CoinLedgers.delta] < 0 }
            .groupBy { it[CoinLedgers.refId] }
        return all.filter { it[CoinLedgers.kind] == "gift" && it[CoinLedgers.delta] > 0 }
            .map { row ->
                val taken = deductionsByRef[row[CoinLedgers.id]]?.sumOf { it[CoinLedgers.delta] } ?: 0
                GiftEntry(id = row[CoinLedgers.id], remaining = row[CoinLedgers.delta] + taken)
            }
    }

    private data class GiftEntry(val id: Long, val remaining: Int)

    private fun insertLedger(
        spaceId: Long, userId: Long, kind: String, delta: Int, reason: String,
        refId: Long?, orderId: Long?, balanceAfter: Int, idemKey: String,
    ) = CoinLedgers.insert {
        it[CoinLedgers.spaceId] = spaceId
        it[CoinLedgers.userId] = userId
        it[CoinLedgers.kind] = kind
        it[CoinLedgers.delta] = delta
        it[CoinLedgers.reason] = reason
        it[CoinLedgers.refId] = refId
        it[CoinLedgers.orderId] = orderId
        it[CoinLedgers.balanceAfter] = balanceAfter
        it[CoinLedgers.idemKey] = idemKey
    }
}