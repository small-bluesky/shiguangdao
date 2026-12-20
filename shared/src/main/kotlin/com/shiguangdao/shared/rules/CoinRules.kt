package com.shiguangdao.shared.rules

import com.shiguangdao.shared.CoinKind

/**
 * 扣币规则（T1.4.5，技术文档 8.1）：先扣赠送币，再按充值先后扣充值币，逐笔记余额。
 * 幂等由 `coin_ledger.idem_key` 唯一约束在服务端兜底；失败不扣由调用方事务保证。
 * 本对象只做纯计算，不碰数据库。
 */
object CoinRules {

    /** 一笔充值余额（按充值先后排序传入） */
    data class PaidLot(val ledgerId: Long, val remaining: Int)

    /** 一笔扣减明细 */
    data class Deduction(val ledgerId: Long, val kind: CoinKind, val amount: Int)

    /**
     * 计算一次扣币的分配明细。
     * @param giftRemaining 赠送币余额
     * @param paidLots 充值币各笔余额（按充值先后排序）
     * @param cost 本次扣币数
     * @return 分配明细；总余额不足返回 null（调用方拒绝、不扣不存）
     */
    fun allocate(giftRemaining: Int, paidLots: List<PaidLot>, cost: Int): List<Deduction>? {
        require(cost > 0) { "扣币数必须为正" }
        val total = giftRemaining + paidLots.sumOf { it.remaining }
        if (total < cost) return null

        val out = mutableListOf<Deduction>()
        var left = cost

        // 先扣赠送币（ledgerId 约定 0 表示 gift 池）
        if (giftRemaining > 0) {
            val take = minOf(giftRemaining, left)
            out += Deduction(ledgerId = 0L, kind = CoinKind.GIFT, amount = take)
            left -= take
        }
        // 再按充值先后扣充值币
        for (lot in paidLots) {
            if (left <= 0) break
            val take = minOf(lot.remaining, left)
            if (take > 0) {
                out += Deduction(ledgerId = lot.ledgerId, kind = CoinKind.PAID, amount = take)
                left -= take
            }
        }
        return out
    }

    /** 扣减后的新余额（用于逐笔 balanceAfter 与界面显示） */
    fun balanceAfter(giftRemaining: Int, paidLots: List<PaidLot>, deductions: List<Deduction>): Int {
        val giftTaken = deductions.filter { it.kind == CoinKind.GIFT }.sumOf { it.amount }
        val paidTaken = deductions.filter { it.kind == CoinKind.PAID }.sumOf { it.amount }
        return giftRemaining - giftTaken + paidLots.sumOf { it.remaining } - paidTaken
    }
}