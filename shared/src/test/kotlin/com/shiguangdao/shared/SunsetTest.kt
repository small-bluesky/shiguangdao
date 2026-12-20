package com.shiguangdao.shared

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 对照中国气象局公布口径的城市日落时刻（T1.4.4 验收：5 城 × 季节，分钟级偏差）。
 * 期望值取天文年历常识值，容差 ±5 分钟。
 */
class SunsetTest {

    private fun minutes(h: Int, m: Int) = h * 60 + m

    private fun assertClose(actual: Int?, expected: Int, tolerance: Int = 5) {
        assertTrue(actual != null, "极昼/极夜误判：返回 null")
        assertTrue(kotlin.math.abs(actual - expected) <= tolerance,
            "偏差超过 $tolerance 分钟：actual=$actual expected=$expected")
    }

    @Test
    fun `北京夏至日落`() {
        val s = Sunset.sunsetMinutes(39.9042, 116.4074, LocalDate.of(2026, 6, 21))
        assertClose(s, minutes(19, 47))
    }

    @Test
    fun `北京冬至日落`() {
        val s = Sunset.sunsetMinutes(39.9042, 116.4074, LocalDate.of(2026, 12, 21))
        assertClose(s, minutes(16, 53))
    }

    @Test
    fun `上海夏至日落`() {
        val s = Sunset.sunsetMinutes(31.2304, 121.4737, LocalDate.of(2026, 6, 21))
        assertClose(s, minutes(19, 1))
    }

    @Test
    fun `哈尔滨夏至日落`() {
        val s = Sunset.sunsetMinutes(45.8038, 126.5350, LocalDate.of(2026, 6, 21))
        assertClose(s, minutes(19, 27))
    }

    @Test
    fun `三亚冬至日落`() {
        val s = Sunset.sunsetMinutes(18.2528, 109.5120, LocalDate.of(2026, 12, 21))
        assertClose(s, minutes(18, 11))
    }

    @Test
    fun `漠河冬至白昼很短但不是极夜`() {
        // 漠河 53.0N 不在北极圈内：冬至日落约 15:35，白昼约 7.5 小时
        val s = Sunset.sunsetMinutes(52.9722, 122.5389, LocalDate.of(2026, 12, 21))
        assertClose(s, minutes(15, 35))
    }

    @Test
    fun `北极圈内冬至极夜返回 null`() {
        // 假想点 70N：冬至太阳全天在地平线下
        val s = Sunset.sunsetMinutes(70.0, 120.0, LocalDate.of(2026, 12, 21))
        assertNull(s)
    }

    @Test
    fun `日出早于日落`() {
        val rise = Sunset.sunriseMinutes(39.9042, 116.4074, LocalDate.of(2026, 6, 21))!!
        val set = Sunset.sunsetMinutes(39.9042, 116.4074, LocalDate.of(2026, 6, 21))!!
        assertTrue(rise < set)

    }
}