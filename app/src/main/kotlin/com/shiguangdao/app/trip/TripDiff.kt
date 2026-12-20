package com.shiguangdao.app.trip

import com.shiguangdao.app.ui.thousands
import com.shiguangdao.shared.TripView
import kotlin.math.abs
import kotlin.math.roundToInt

/** 服务端给 "09:00"，显示时去掉小时前导零 → "9:00" */
fun shortTime(t: String): String =
    if (t.length >= 2 && t[0] == '0' && t[1].isDigit()) t.substring(1) else t

/**
 * “和上次比”：对比重排前后两份行程，写成几句人话（纯函数，客户端算）。
 * 覆盖：每天第一站到达时间、平均每天步数、总站数、去掉/新加的地点、换天的地点、新参考的记忆。
 * 全都没变时返回一句“和上次一样”。
 */
fun diffTrips(old: TripView, new: TripView): List<String> {
    val out = mutableListOf<String>()

    // 1. 每天第一站到达时间
    data class FirstChange(val day: Int, val from: String, val to: String)
    val dayCount = minOf(old.plan.size, new.plan.size)
    val firstChanges = (0 until dayCount).mapNotNull { i ->
        val a = old.plan[i].stops.firstOrNull()?.arrive
        val b = new.plan[i].stops.firstOrNull()?.arrive
        if (a != null && b != null && a != b) FirstChange(new.plan[i].day, shortTime(a), shortTime(b)) else null
    }
    when {
        firstChanges.isEmpty() -> Unit
        firstChanges.size == 1 && new.plan.size == 1 ->
            out += "第一站从 ${firstChanges[0].from} 改到 ${firstChanges[0].to}"
        dayCount > 1 && firstChanges.size == dayCount &&
            firstChanges.all { it.from == firstChanges[0].from && it.to == firstChanges[0].to } ->
            out += "每天第一站从 ${firstChanges[0].from} 改到 ${firstChanges[0].to}"
        else -> firstChanges.take(3).forEach { out += "第 ${it.day} 天第一站从 ${it.from} 改到 ${it.to}" }
    }

    // 2. 平均每天步数（四舍五入到百位，变化小于 300 步不写）
    if (old.plan.isNotEmpty() && new.plan.isNotEmpty()) {
        val d = new.plan.map { it.stepsEst }.average() - old.plan.map { it.stepsEst }.average()
        if (abs(d) >= 300) {
            val r = (abs(d) / 100.0).roundToInt() * 100
            out += if (d < 0) "每天少走约 ${thousands(r)} 步" else "每天多走约 ${thousands(r)} 步"
        }
    }

    // 3. 总站数
    val oldStops = old.plan.flatMap { it.stops }
    val newStops = new.plan.flatMap { it.stops }
    val dc = newStops.size - oldStops.size
    if (dc < 0) out += "少排了 ${-dc} 站" else if (dc > 0) out += "多排了 $dc 站"

    // 4. 去掉 / 新加的地点（按 spotId，各最多列 2 个）
    val oldIds = oldStops.map { it.spotId }.toSet()
    val newIds = newStops.map { it.spotId }.toSet()
    val removed = oldStops.filter { it.spotId !in newIds }.map { it.name }.distinct()
    val added = newStops.filter { it.spotId !in oldIds }.map { it.name }.distinct()
    if (removed.isNotEmpty()) {
        out += "不去" + removed.take(2).joinToString("、") + (if (removed.size > 2) "等 ${removed.size} 处" else "") + "了"
    }
    if (added.isNotEmpty()) {
        out += "加了" + added.take(2).joinToString("、") + (if (added.size > 2) "等 ${added.size} 处" else "")
    }

    // 5. 换了天的地点（两版都有、但排在不同天，最多 2 个）
    val oldDayOf = old.plan.flatMap { d -> d.stops.map { it.spotId to d.day } }.toMap()
    new.plan.flatMap { d -> d.stops.map { Triple(it.spotId, it.name, d.day) } }
        .filter { (id, _, day) -> oldDayOf[id] != null && oldDayOf[id] != day }
        .take(2)
        .forEach { (_, name, day) -> out += "${name}挪到了第 $day 天" }

    // 6. 新参考的记忆
    val oldMem = old.usedMemories.map { it.id }.toSet()
    new.usedMemories.filter { it.id !in oldMem }.forEach { out += "这次参考了：${it.text}" }

    if (out.isEmpty()) out += "和上次排得一样"
    return out
}
