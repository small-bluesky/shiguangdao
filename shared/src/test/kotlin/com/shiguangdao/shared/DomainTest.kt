package com.shiguangdao.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DomainTest {

    @Test
    fun `点位五类型标签对齐 PRD`() {
        assertEquals("美食", SpotKind.FOOD.label)
        assertEquals(5, SpotKind.entries.size)
    }

    @Test
    fun `统一错误码与 design 对齐`() {
        assertEquals("INSUFFICIENT_COINS", ErrorCode.INSUFFICIENT_COINS.code)
        assertEquals(9, ErrorCode.entries.size)
    }

    @Test
    fun `意图八类齐备`() {
        assertEquals(8, AskIntent.entries.size)
    }

    @Test
    fun `Spot 默认状态为已确认且无访问时间`() {
        val spot = Spot(
            id = 1, spaceId = 1, cityAdcode = 370200, name = "劈柴院",
            kind = SpotKind.FOOD, dish = "豆腐脑、锅贴、石花菜凉粉",
            createdAt = "2026-12-20T10:00:00Z",
        )
        assertEquals(SpotStatus.CONFIRMED, spot.status)
        assertNull(spot.visitedAt)
        assertNull(spot.lat)
    }

    @Test
    fun `没排进原因码六种`() {
        assertEquals(6, SkipReason.entries.size)
    }
}