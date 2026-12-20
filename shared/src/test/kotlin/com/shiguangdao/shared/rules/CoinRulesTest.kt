package com.shiguangdao.shared.rules

import com.shiguangdao.shared.CoinKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoinRulesTest {

    @Test
    fun `先扣赠送币`() {
        val out = CoinRules.allocate(giftRemaining = 5, paidLots = listOf(CoinRules.PaidLot(1, 10)), cost = 3)
        assertEquals(1, out!!.size)
        assertEquals(CoinKind.GIFT, out[0].kind)
        assertEquals(3, out[0].amount)
    }

    @Test
    fun `赠送不够再按充值先后扣`() {
        val out = CoinRules.allocate(
            giftRemaining = 2,
            paidLots = listOf(CoinRules.PaidLot(10, 3), CoinRules.PaidLot(20, 4)),
            cost = 6,
        )!!
        assertEquals(3, out.size)
        assertEquals(CoinKind.GIFT, out[0].kind)
        assertEquals(2, out[0].amount)
        assertEquals(CoinKind.PAID, out[1].kind)
        assertEquals(10L, out[1].ledgerId)
        assertEquals(3, out[1].amount)
        assertEquals(CoinKind.PAID, out[2].kind)
        assertEquals(20L, out[2].ledgerId)
        assertEquals(1, out[2].amount)
    }

    @Test
    fun `余额不够返回 null（失败不扣）`() {
        val out = CoinRules.allocate(giftRemaining = 2, paidLots = listOf(CoinRules.PaidLot(1, 3)), cost = 6)
        assertNull(out)
    }

    @Test
    fun `恰好扣完`() {
        val out = CoinRules.allocate(giftRemaining = 2, paidLots = listOf(CoinRules.PaidLot(1, 3)), cost = 5)!!
        assertEquals(5, out.sumOf { it.amount })
        assertEquals(0, CoinRules.balanceAfter(2, listOf(CoinRules.PaidLot(1, 3)), out))
    }

    @Test
    fun `扣减后余额逐笔可算`() {
        val lots = listOf(CoinRules.PaidLot(1, 10))
        val out = CoinRules.allocate(giftRemaining = 5, paidLots = lots, cost = 8)!!
        assertEquals(7, CoinRules.balanceAfter(5, lots, out))
    }

    @Test
    fun `无充值币只扣赠送`() {
        val out = CoinRules.allocate(giftRemaining = 10, paidLots = emptyList(), cost = 10)!!
        assertTrue(out.all { it.kind == CoinKind.GIFT })
        assertEquals(0, CoinRules.balanceAfter(10, emptyList(), out))
    }
}