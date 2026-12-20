package com.shiguangdao.solver

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** T3.1.4：R1–R5 纯检查函数边界（技术文档 6.3 规则表；评测复用） */
class RuleCheckerTest {

    private val winterSolstice = LocalDate.of(2026, 12, 21)

    // R1：停留时段须覆盖「日落前 30 分钟」时点（SUNSET_COVER_MINUTES=30）

    @Test
    fun `R1覆盖日落前30分钟`() {
        val sunset = 952 // 15:52
        // [912, 942] 含 922 = 952-30 → 通过
        assertTrue(RuleChecker.r1SunsetCovered(912, 942, sunset))
        // 边界：arrive 恰为 922 → 通过
        assertTrue(RuleChecker.r1SunsetCovered(922, 952, sunset))
        // [930, 960] 不含 922 → 违反（到达晚于日落前 30 分钟）
        assertFalse(RuleChecker.r1SunsetCovered(930, 960, sunset))
        // [880, 910] 离开早于 922 → 违反（停留没盖住）
        assertFalse(RuleChecker.r1SunsetCovered(880, 910, sunset))
    }

    // R2：到达和离开都在同一段开放时间内

    @Test
    fun `R2到离都在开放时间内`() {
        val window = listOf(OpenWindow(540, 960))
        assertTrue(RuleChecker.r2WithinOpen(540, 600, window))
        assertTrue(RuleChecker.r2WithinOpen(540, 960, window))
        assertFalse(RuleChecker.r2WithinOpen(540, 1000, window))
        assertFalse(RuleChecker.r2WithinOpen(500, 600, window))
        // null = 全天开放（无营业时间的户外点）
        assertTrue(RuleChecker.r2WithinOpen(540, 600, null))
        // 多段开放：整段停留须落在同一段内
        val multi = listOf(OpenWindow(540, 600), OpenWindow(900, 1100))
        assertTrue(RuleChecker.r2WithinOpen(900, 1000, multi))
        assertFalse(RuleChecker.r2WithinOpen(550, 650, multi))
    }

    // R3：当天估算步数 ≤ 上限

    @Test
    fun `R3步数不超上限`() {
        assertTrue(RuleChecker.r3StepsWithin(15000, 15000))
        assertFalse(RuleChecker.r3StepsWithin(15001, 15000))
    }

    // R4：当天结束时间 ≤ 预算 × 余量

    @Test
    fun `R4结束不超余量`() {
        assertTrue(RuleChecker.r4EndWithin(1101, 1101))
        assertFalse(RuleChecker.r4EndWithin(1102, 1101))
    }

    // R5：最佳月份（建模排前过滤，此处复核）

    @Test
    fun `R5最佳月份`() {
        val dec = LocalDate.of(2026, 12, 21)
        val jun = LocalDate.of(2026, 6, 21)
        assertTrue(RuleChecker.r5MonthOk(null, dec))
        assertTrue(RuleChecker.r5MonthOk(emptyList(), jun))
        assertTrue(RuleChecker.r5MonthOk(listOf(12, 1), dec))
        assertFalse(RuleChecker.r5MonthOk(listOf(12, 1), jun))
    }
}