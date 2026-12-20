package com.shiguangdao.app.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.ui.Dot
import com.shiguangdao.app.ui.ErrorPage
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.IslandChip
import com.shiguangdao.app.ui.LoadingPage
import com.shiguangdao.app.ui.PillButton
import com.shiguangdao.app.ui.SectionTitle
import com.shiguangdao.app.ui.SubPage
import com.shiguangdao.app.ui.TagPill
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.app.ui.modeLabel
import com.shiguangdao.app.ui.monthDay
import com.shiguangdao.app.ui.paceLabel
import com.shiguangdao.app.ui.thousands
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.shared.MemoryView
import com.shiguangdao.shared.PlanRequest
import com.shiguangdao.shared.SkippedSpot
import com.shiguangdao.shared.TripDay
import com.shiguangdao.shared.TripView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 行程页的状态持有者：放在导航栈里，离开再回来不丢（含上一版用于对比） */
class TripHolder(val tripId: Long, initial: TripView?) {
    var trip by mutableStateOf(initial)
    var loading by mutableStateOf(false)
    /** 加载失败的原因（整页出错） */
    var error by mutableStateOf<String?>(null)
    var replanning by mutableStateOf(false)
    /** 重排失败的原因（页内提示，不丢当前行程） */
    var replanError by mutableStateOf<String?>(null)
    /** “和上次比”：重排后由 diffTrips 算出；null = 还没重排过 */
    var diff by mutableStateOf<List<String>?>(null)
    var selectedDay by mutableIntStateOf(0)
}

/** 行程页：头部、和上次比、小岛参考了、按天时间线、没排进的、重新排一次 */
@Composable
fun TripScreen(holder: TripHolder, meAvatar: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var reloadKey by remember { mutableIntStateOf(0) }

    // 导航只带了 id 时，进页面再取
    LaunchedEffect(holder.tripId, reloadKey) {
        if (holder.trip == null) {
            holder.loading = true
            holder.error = null
            try {
                holder.trip = IslandApi.trip(holder.tripId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                holder.error = errorText(e)
            } finally {
                holder.loading = false
            }
        }
    }

    fun replan() {
        val old = holder.trip ?: return
        holder.replanning = true
        holder.replanError = null
        scope.launch {
            try {
                val fresh = IslandApi.plan(PlanRequest(old.cityAdcode, old.startDate, old.days, old.pace))
                holder.diff = diffTrips(old, fresh)
                holder.trip = fresh
                holder.selectedDay = holder.selectedDay.coerceIn(0, (fresh.plan.size - 1).coerceAtLeast(0))
                listState.animateScrollToItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                holder.replanError = "没排成：" + errorText(e)
            } finally {
                holder.replanning = false
            }
        }
    }

    val trip = holder.trip
    SubPage(
        title = trip?.let { "${it.city} · 行程" } ?: "行程",
        onBack = onBack,
        bottomBar = {
            if (trip != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    PillButton(
                        text = if (holder.replanning) "小岛在重新排…" else "重新排一次",
                        onClick = { replan() },
                        enabled = !holder.replanning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) {
        when {
            trip == null && holder.error != null -> ErrorPage(holder.error ?: "") { reloadKey++ }
            trip == null -> LoadingPage()
            else -> TripContent(trip, holder, meAvatar, listState)
        }
    }
}

@Composable
private fun TripContent(
    trip: TripView,
    holder: TripHolder,
    meAvatar: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val dayIdx = holder.selectedDay.coerceIn(0, (trip.plan.size - 1).coerceAtLeast(0))
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        holder.diff?.let { lines -> item(key = "diff") { CompareCard(lines) } }
        item(key = "header") { HeaderCard(trip) }
        holder.replanError?.let { msg ->
            item(key = "replanError") {
                IslandCard(Modifier.fillMaxWidth()) { Text(msg, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if (trip.usedMemories.isNotEmpty()) {
            item(key = "used") { UsedMemoriesCard(trip.usedMemories) }
        }
        if (trip.plan.isEmpty()) {
            item(key = "empty") {
                IslandCard(Modifier.fillMaxWidth()) {
                    Text("这次没排出行程", style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else {
            item(key = "days") {
                DaySelector(trip.plan, dayIdx) { holder.selectedDay = it }
            }
            item(key = "timeline") { DayTimeline(trip.plan[dayIdx], meAvatar) }
        }
        if (trip.skipped.isNotEmpty()) {
            item(key = "skipped") { SkippedCard(trip.skipped) }
        }
    }
}

/** “和上次比”：重排后放在最顶上 */
@Composable
private fun CompareCard(lines: List<String>) {
    IslandCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TagPill("和上次比", Island.Sun)
        }
        Spacer(Modifier.height(10.dp))
        lines.forEach { line ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Dot(Island.Sun, 8.dp, Modifier.padding(top = 8.dp))
                Spacer(Modifier.width(10.dp))
                Text(line, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** 头部：城市、日期、天数、节奏 */
@Composable
private fun HeaderCard(trip: TripView) {
    val dates = runCatching {
        val start = LocalDate.parse(trip.startDate)
        val end = start.plusDays((trip.days - 1).toLong().coerceAtLeast(0))
        if (trip.days <= 1) monthDay(trip.startDate) else "${monthDay(start.toString())}–${monthDay(end.toString())}"
    }.getOrDefault(trip.startDate)
    IslandCard(Modifier.fillMaxWidth()) {
        Text(trip.city, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(dates, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TagPill("${trip.days} 天", Island.CreamDeep)
            TagPill("节奏 ${paceLabel(trip.pace)}", Island.CreamDeep)
        }
    }
}

/** “小岛参考了”：这次排程实际用上的记忆 */
@Composable
private fun UsedMemoriesCard(memories: List<MemoryView>) {
    IslandCard(Modifier.fillMaxWidth()) {
        SectionTitle("小岛参考了")
        Spacer(Modifier.height(4.dp))
        memories.forEach { m ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Dot(Island.Sun, 8.dp, Modifier.padding(top = 7.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(m.text, style = MaterialTheme.typography.bodyMedium)
                    Text(m.source, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** 按天分页：胶囊选择器“第 1 天 · 1月1日” */
@Composable
private fun DaySelector(days: List<TripDay>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        days.forEachIndexed { i, d ->
            IslandChip("第 ${d.day} 天 · ${monthDay(d.date)}", onClick = { onSelect(i) }, selected = i == selected)
        }
    }
}

/** 一天的时间线：到达–离开、地点、类型、want 色点、note；站间写交通方式；底部步数 */
@Composable
private fun DayTimeline(day: TripDay, meAvatar: String) {
    val meName = if (meAvatar == "dark") "余淮" else "耿耿"
    val partnerName = if (meAvatar == "dark") "耿耿" else "余淮"
    IslandCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("预计约 ${thousands(day.stepsEst)} 步", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        // 色点图例
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(Island.wantColor("both", meAvatar), "都想去")
            Legend(Island.wantColor("me", meAvatar), "${meName}想去")
            Legend(Island.wantColor("partner", meAvatar), "${partnerName}想去")
        }
        Spacer(Modifier.height(14.dp))
        if (day.stops.isEmpty()) {
            Text("这天没有安排", style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
        }
        day.stops.forEachIndexed { i, s ->
            if (i > 0) {
                // 站与站之间：交通方式
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(56.dp))
                    Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(2.dp).height(22.dp).background(Island.CreamDeep))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(modeLabel(s.mode), style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.width(56.dp)) {
                    Text(shortTime(s.arrive), style = MaterialTheme.typography.titleSmall)
                    Text("–${shortTime(s.leave)}", style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.width(20.dp).padding(top = 5.dp), contentAlignment = Alignment.TopCenter) {
                    Dot(Island.wantColor(s.want, meAvatar), 12.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Spacer(Modifier.height(4.dp))
                    TagPill(s.kind, Island.CreamDeep)
                    s.note?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color, 8.dp)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** “没排进的”：列出原因 */
@Composable
private fun SkippedCard(skipped: List<SkippedSpot>) {
    IslandCard(Modifier.fillMaxWidth()) {
        SectionTitle("没排进的")
        Spacer(Modifier.height(4.dp))
        skipped.forEach { s ->
            Column(Modifier.padding(vertical = 5.dp)) {
                Text(s.name, style = MaterialTheme.typography.bodyLarge)
                Text(s.reason, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
