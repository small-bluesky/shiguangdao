package com.shiguangdao.shared

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 日落时刻计算（T1.4.4，技术文档 2.2）：按 NOAA 太阳位置公式，
 * 只依赖坐标和日期，不调外部接口。精度分钟级。
 */
object Sunset {

    private const val RAD = Math.PI / 180.0
    private const val DEG = 180.0 / Math.PI

    /** 太阳中心几何天顶角（含大气折射），日出日落通用 */
    private const val ZENITH = 90.833

    /**
     * 日落时刻，返回当天本地时间自 0:00 起的分钟数。
     * 极昼或极夜返回 null。
     * @param lat 纬度（北纬为正）
     * @param lng 经度（东经为正；GCJ-02 与 WGS-84 的百米级偏差对分钟级日落无影响）
     */
    fun sunsetMinutes(lat: Double, lng: Double, date: LocalDate, zone: ZoneId = ZoneId.of("Asia/Shanghai")): Int? {
        return eventMinutes(lat, lng, date, zone, isSunset = true)
    }

    /** 日出时刻（分钟）；极昼或极夜返回 null */
    fun sunriseMinutes(lat: Double, lng: Double, date: LocalDate, zone: ZoneId = ZoneId.of("Asia/Shanghai")): Int? {
        return eventMinutes(lat, lng, date, zone, isSunset = false)
    }

    private fun eventMinutes(lat: Double, lng: Double, date: LocalDate, zone: ZoneId, isSunset: Boolean): Int? {
        val (decl, eqTimeMin) = solarPosition(lng, date)
        val cosH = (cos(ZENITH * RAD) - sin(lat * RAD) * sin(decl * RAD)) /
            (cos(lat * RAD) * cos(decl * RAD))
        if (cosH > 1.0 || cosH < -1.0) return null // 极夜 / 极昼
        val hourAngle = acos(cosH) * DEG // 度
        // 太阳正午（UTC 小时）= 12 − lng/15 − E/60；事件 = 正午 ± 时角
        val noonUtc = 12.0 - lng / 15.0 - eqTimeMin / 60.0
        val eventUtc = if (isSunset) noonUtc + hourAngle / 15.0 else noonUtc - hourAngle / 15.0
        val offset = zone.rules.getOffset(date.atStartOfDay(zone).toInstant()).totalSeconds / 3600.0
        val localMinutes = (eventUtc + offset) * 60.0
        val normalized = ((localMinutes % 1440.0) + 1440.0) % 1440.0
        return normalized.toInt()
    }

    /** NOAA 太阳位置：太阳赤纬（度）与均时差（分钟） */
    private fun solarPosition(lng: Double, date: LocalDate): Pair<Double, Double> {
        val jd = date.toEpochDay() + 2440587.5 // 当天 00:00 UTC 的儒略日
        val t = (jd + 0.5 - 2451545.0) / 36525.0 // 儒略世纪，取当天正午

        val meanLong = (280.46646 + t * (36000.76983 + t * 0.0003032)) % 360.0
        val meanAnom = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val eccent = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val center = sin(meanAnom * RAD) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2 * meanAnom * RAD) * (0.019993 - 0.000101 * t) +
            sin(3 * meanAnom * RAD) * 0.000289
        val trueLong = meanLong + center
        val omega = 125.04 - 1934.136 * t
        val appLong = trueLong - 0.00569 - 0.00478 * sin(omega * RAD)

        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813)))) / 3600.0
        val eps = eps0 + 0.00256 * cos(omega * RAD)

        val decl = asin(sin(eps * RAD) * sin(appLong * RAD)) * DEG
        val y = tan(eps * RAD / 2.0) * tan(eps * RAD / 2.0)
        val eqTime = 4.0 * DEG * (
            y * sin(2 * meanLong * RAD) -
                2 * eccent * sin(meanAnom * RAD) +
                4 * eccent * y * sin(meanAnom * RAD) * cos(2 * meanLong * RAD) -
                0.5 * y * y * sin(4 * meanLong * RAD) -
                1.25 * eccent * eccent * sin(2 * meanAnom * RAD)
            )
        return decl to eqTime
    }
}