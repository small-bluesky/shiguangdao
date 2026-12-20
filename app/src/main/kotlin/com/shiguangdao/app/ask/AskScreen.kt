package com.shiguangdao.app.ask

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.DemoClock
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.ui.TagPill
import com.shiguangdao.app.ui.theme.Pill
import androidx.compose.foundation.layout.width
import com.shiguangdao.app.ui.ChatInputBar
import com.shiguangdao.app.ui.ErrorBubble
import com.shiguangdao.app.ui.IslandBubble
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.IslandChip
import com.shiguangdao.app.ui.MemoryStrip
import com.shiguangdao.app.ui.PillButton
import com.shiguangdao.app.ui.SubPage
import com.shiguangdao.app.ui.ThinkingBubble
import com.shiguangdao.app.ui.UserBubble
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.app.ui.monthDay
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.weekday
import com.shiguangdao.shared.AskPick
import com.shiguangdao.shared.AskReply
import com.shiguangdao.shared.AskRequest
import com.shiguangdao.shared.CitySuggestion
import com.shiguangdao.shared.PlanRequest
import com.shiguangdao.shared.TripView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** 问小岛的一条消息 */
sealed interface AskMsg {
    data class User(val text: String) : AskMsg
    /** question：这条回复对应的用户原话，排行程时从里面抽日期、天数 */
    data class Reply(val reply: AskReply, val question: String) : AskMsg
    data object Thinking : AskMsg
    data class Failed(val message: String, val retryText: String) : AskMsg
}

/**
 * 问小岛的会话状态：放在导航栈里，去行程页再回来对话还在。
 * 请求跑在自己的 scope 里，离开页面不会被取消。
 */
class AskHolder(
    val initialText: String?,
    val autoSend: Boolean,
    val focusInput: Boolean,
    /** 从行程页“旅途中”进来时带行程 id；请求会附上当前时间和位置 */
    val tripId: Long? = null,
    private val locate: suspend () -> Pair<Double, Double>? = { null },
) {
    val messages = mutableStateListOf<AskMsg>()
    var input by mutableStateOf(if (autoSend) "" else initialText.orEmpty())
    var busy by mutableStateOf(false)
    var started = false
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun send(text: String) {
        val q = text.trim()
        if (q.isEmpty() || busy) return
        messages.removeAll { it is AskMsg.Failed }
        messages += AskMsg.User(q)
        ask(q)
    }

    private fun ask(q: String) {
        busy = true
        messages += AskMsg.Thinking
        scope.launch {
            val msg = try {
                val reply = if (tripId == null) {
                    IslandApi.ask(q)
                } else {
                    val loc = locate()
                    IslandApi.ask(AskRequest(q, tripId = tripId, now = DemoClock.nowString(), lng = loc?.first, lat = loc?.second))
                }
                AskMsg.Reply(reply, q)
            } catch (e: Exception) {
                AskMsg.Failed(errorText(e), q)
            }
            messages.remove(AskMsg.Thinking)
            messages += msg
            busy = false
        }
    }

    fun retry(failed: AskMsg.Failed) {
        if (busy) return
        messages.remove(failed)
        ask(failed.retryText)
    }
}

@Composable
fun AskScreen(
    holder: AskHolder,
    onBack: () -> Unit,
    onOpenTrip: (TripView) -> Unit,
    onOpenMemories: () -> Unit,
    /** adjust 回复里“今天的安排改好了”：回到行程页（带回服务端给的新行程，可能为空） */
    onTripAdjusted: (TripView?) -> Unit,
) {
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    var planFor by remember { mutableStateOf<Pair<CitySuggestion, String>?>(null) }

    LaunchedEffect(Unit) {
        if (!holder.started) {
            holder.started = true
            if (holder.autoSend && !holder.initialText.isNullOrBlank()) holder.send(holder.initialText)
        }
        if (holder.focusInput && holder.messages.isEmpty()) runCatching { focus.requestFocus() }
    }
    LaunchedEffect(holder.messages.size) {
        if (holder.messages.isNotEmpty()) listState.animateScrollToItem(holder.messages.size - 1)
    }

    SubPage(
        title = "问小岛",
        onBack = onBack,
        titleNote = "AI 生成",
        bottomBar = {
            ChatInputBar(
                value = holder.input,
                onValueChange = { holder.input = it },
                onSend = { holder.send(holder.input); holder.input = "" },
                placeholder = "跟小岛说说",
                enabled = !holder.busy,
                focusRequester = focus,
            )
        },
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(holder.messages) { m ->
                when (m) {
                    is AskMsg.User -> UserBubble(m.text)
                    AskMsg.Thinking -> ThinkingBubble()
                    is AskMsg.Failed -> ErrorBubble(m.message) { holder.retry(m) }
                    is AskMsg.Reply -> ReplyBlock(
                        reply = m.reply,
                        onPlan = { city -> planFor = city to m.question },
                        onOpenTrip = onOpenTrip,
                        onFollowUp = { holder.send(it) },
                        onOpenMemories = onOpenMemories,
                        onTripAdjusted = onTripAdjusted,
                    )
                }
            }
        }
    }

    planFor?.let { (city, question) ->
        PlanSheet(city = city, question = question, onDismiss = { planFor = null }, onPlanned = {
            planFor = null
            onOpenTrip(it)
        })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyBlock(
    reply: AskReply,
    onPlan: (CitySuggestion) -> Unit,
    onOpenTrip: (TripView) -> Unit,
    onFollowUp: (String) -> Unit,
    onOpenMemories: () -> Unit,
    onTripAdjusted: (TripView?) -> Unit,
) {
    val adjust = reply.intent == "adjust"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (reply.text.isNotBlank()) {
            IslandBubble { Text(reply.text, style = MaterialTheme.typography.bodyLarge) }
        }
        reply.cities.forEach { CityCard(it, onPlan) }
        reply.picks.forEach { PickCard(it) }
        if (adjust) {
            reply.memory?.let { MemoryStrip("记下了：", it, onClick = onOpenMemories) }
            AdjustedRow { onTripAdjusted(reply.trip) }
        } else {
            reply.memory?.let { MemoryStrip("记住了：", it) }
            reply.trip?.let { t -> TripMiniCard(t) { onOpenTrip(t) } }
        }
        if (reply.followUps.isNotEmpty()) {
            FlowRow(
                Modifier.padding(start = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                reply.followUps.forEach { IslandChip(it, onClick = { onFollowUp(it) }) }
            }
        }
    }
}

/** 旅途中改安排的一条：标签（叫外卖 / 晚上去）、店名、时间，下一行 why */
@Composable
private fun PickCard(pick: AskPick) {
    IslandCard(Modifier.fillMaxWidth().padding(start = 40.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TagPill(if (pick.role == "takeaway") "叫外卖" else "晚上去", if (pick.role == "takeaway") Island.Blush else Island.Sea)
            Spacer(Modifier.width(10.dp))
            Text(pick.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            pick.time?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        }
        Spacer(Modifier.height(6.dp))
        Text(pick.why, style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
    }
}

/** “今天的安排改好了 ›”：点了回行程页 */
@Composable
private fun AdjustedRow(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(start = 40.dp)
            .clip(Pill)
            .background(Island.MountainLight)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("今天的安排改好了", style = MaterialTheme.typography.labelLarge)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.Ink, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun CityCard(city: CitySuggestion, onPlan: (CitySuggestion) -> Unit) {
    IslandCard(Modifier.fillMaxWidth().padding(start = 40.dp), contentPadding = PaddingValues(18.dp)) {
        Text(city.city, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(city.reason, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text("两人都想去 ${city.bothWant} 个 · 共 ${city.wantTotal} 个", style = MaterialTheme.typography.bodySmall)
        city.travelHint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(12.dp))
        PillButton("排一下", onClick = { onPlan(city) }, small = true)
    }
}

@Composable
private fun TripMiniCard(trip: TripView, onClick: () -> Unit) {
    val end = runCatching { LocalDate.parse(trip.startDate).plusDays(trip.days - 1L).toString() }.getOrDefault(trip.startDate)
    val stops = trip.plan.sumOf { it.stops.size }
    IslandCard(Modifier.fillMaxWidth().padding(start = 40.dp), onClick = onClick, contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(trip.city, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${monthDay(trip.startDate)}–${monthDay(end)} · ${trip.days} 天 · $stops 站",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.Ink)
        }
        trip.plan.firstOrNull()?.let { d ->
            Spacer(Modifier.height(8.dp))
            Text(d.stops.joinToString(" → ") { it.name }, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
    }
}

// —— 排一下：天数、出发日期、节奏 ——

/** 从用户原话里抽日期：元旦、几月几日、明天、后天；抽不到用下个周六 */
fun extractStartDate(text: String, today: LocalDate = LocalDate.now()): LocalDate {
    if ("元旦" in text) {
        val d = LocalDate.of(today.year, 1, 1)
        return if (d.isAfter(today)) d else d.plusYears(1)
    }
    val m = Regex("(\\d{1,2})月(\\d{1,2})[日号]?").find(text)
    if (m != null) {
        val d = runCatching { LocalDate.of(today.year, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
        if (d != null) return if (d.isBefore(today)) d.plusYears(1) else d
    }
    if ("后天" in text) return today.plusDays(2)
    if ("明天" in text) return today.plusDays(1)
    return today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
}

/** 从原话里抽天数：一/二/两/三天、1–3 天；抽不到按 2 天 */
fun extractDays(text: String): Int {
    val m = Regex("([一二两三123])\\s*天").find(text) ?: return 2
    return when (m.groupValues[1]) { "一", "1" -> 1; "三", "3" -> 3; else -> 2 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanSheet(city: CitySuggestion, question: String, onDismiss: () -> Unit, onPlanned: (TripView) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var days by remember { mutableStateOf(extractDays(question)) }
    var date by remember { mutableStateOf(extractStartDate(question)) }
    var pace by remember { mutableStateOf("NORMAL") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        containerColor = Island.Cream,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("去${city.city}", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp))

            Text("玩几天", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..3).forEach { d -> IslandChip("$d 天", onClick = { days = d }, selected = days == d) }
            }
            Spacer(Modifier.height(18.dp))

            Text("哪天出发", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton(left = true, enabled = date.isAfter(LocalDate.now())) { date = date.minusDays(1) }
                Text(
                    "${monthDay(date.toString())} ${weekday(date.toString())}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                StepButton(left = false, enabled = true) { date = date.plusDays(1) }
            }
            Spacer(Modifier.height(18.dp))

            Text("节奏", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("EASY" to "轻松", "NORMAL" to "正常", "INTENSE" to "紧凑").forEach { (k, label) ->
                    IslandChip(label, onClick = { pace = k }, selected = pace == k)
                }
            }

            error?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(24.dp))
            PillButton(
                text = if (busy) "小岛在排…" else "开始排",
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            onPlanned(IslandApi.plan(PlanRequest(city.adcode, date.toString(), days, pace)))
                        } catch (e: Exception) {
                            error = errorText(e)
                        }
                        busy = false
                    }
                },
            )
        }
    }
}

@Composable
private fun StepButton(left: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Island.CreamDeep)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (left) Icons.AutoMirrored.Outlined.KeyboardArrowLeft else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = if (left) "早一天" else "晚一天",
            tint = if (enabled) Island.Ink else Island.InkFaint,
        )
    }
}
