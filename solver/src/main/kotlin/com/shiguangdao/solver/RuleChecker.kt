package com.shiguangdao.solver

import com.shiguangdao.shared.SkipReason
import com.shiguangdao.shared.config.SolverConfig
import java.time.LocalDate

/** 校验修复记录（技术文档 6.3；评测计错与日志用） */
data class RuleViolation(
    /** 规则编号 1–4 */
    val rule: Int,
    val spotId: Long,
    val reason: SkipReason,
    val day: Int,
)

/**
 * 规则校验器（T3.1.4，技术文档 6.3 / design §2.1.3.3 规则表）：
 * 算法出结果后，程序逐站再查一遍（时间已取整到 10 分钟——建模与时刻表天然满足）。
 * 纯函数无 IO，评测（T3.4.1）直接复用跑这张表。
 */
object RuleChecker {

    /**
     * R1：「日落」点的停留时段覆盖日落前 30 分钟——
     * 即「日落前 30 分钟」这个时刻落在 [arrive, leave] 内（SUNSET_COVER_MINUTES=30）。
     */
    fun r1SunsetCovered(arrive: Int, leave: Int, sunsetMinutes: Int): Boolean {
        val coverPoint = sunsetMinutes - SolverConfig.SUNSET_COVER_MINUTES
        return arrive <= coverPoint && leave >= coverPoint
    }

    /** R2：到达和离开都在同一段开放时间内；null = 全天开放（无营业时间的户外点） */
    fun r2WithinOpen(arrive: Int, leave: Int, openWindows: List<OpenWindow>?): Boolean {
        if (openWindows == null) return true
        return openWindows.any { arrive >= it.open && leave <= it.close }
    }

    /** R3：当天估算步数不超过上限 */
    fun r3StepsWithin(steps: Int, stepCap: Int): Boolean = steps <= stepCap

    /** R4：当天结束时间不超过预算 × 余量（cap 由 ToptwBuilder 按天算好） */
    fun r4EndWithin(endLeave: Int, endCap: Int): Boolean = endLeave <= endCap

    /** R5：该天在最佳月份内（months 空 = 不限；建模已排前过滤，此处供评测复核） */
    fun r5MonthOk(months: List<Int>?, date: LocalDate): Boolean =
        months.isNullOrEmpty() || date.monthValue in months
}