package com.shiguangdao.app.archive

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.ui.ChatInputBar
import com.shiguangdao.app.ui.ErrorBubble
import com.shiguangdao.app.ui.ErrorPage
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.IslandChip
import com.shiguangdao.app.ui.IslandTextBubble
import com.shiguangdao.app.ui.LoadingPage
import com.shiguangdao.app.ui.MemoryStrip
import com.shiguangdao.app.ui.PillButton
import com.shiguangdao.app.ui.SubPage
import com.shiguangdao.app.ui.ThinkingBubble
import com.shiguangdao.app.ui.UserBubble
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.shared.ArchiveView
import com.shiguangdao.shared.MemoryView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 存档聊天里的一行 */
private sealed interface ArchiveItem {
    data class Island(val text: String) : ArchiveItem
    data class User(val text: String) : ArchiveItem
    data class Memory(val memory: MemoryView) : ArchiveItem
    data object Thinking : ArchiveItem
    data class Error(val message: String) : ArchiveItem
    data class Summary(val count: Int) : ArchiveItem
}

/**
 * 存档页（聊天式）：小岛按 ArchiveView.next 一问一问地问，可点 chip 也可打字；
 * 每答完一问显示小岛回应和“小岛记下了：…”；全部答完给总结卡，跳记忆页。
 */
@Composable
fun ArchiveScreen(tripId: Long, onBack: () -> Unit, onOpenMemories: () -> Unit) {
    var view by remember(tripId) { mutableStateOf<ArchiveView?>(null) }
    var loadError by remember(tripId) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    // 乐观显示的答案（提交中或提交失败待重试）
    var pendingAnswer by remember(tripId) { mutableStateOf<String?>(null) }
    var sending by remember(tripId) { mutableStateOf(false) }
    var sendError by remember(tripId) { mutableStateOf<String?>(null) }
    var input by remember(tripId) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(tripId, reload) {
        loadError = null
        try {
            view = IslandApi.archive(tripId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = errorText(e)
        }
    }

    fun submit(answer: String) {
        val v = view ?: return
        val q = v.next ?: return
        if (sending || answer.isBlank()) return
        pendingAnswer = answer
        sendError = null
        sending = true
        input = ""
        scope.launch {
            try {
                view = IslandApi.answer(tripId, q.key, answer)
                pendingAnswer = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendError = errorText(e)
            } finally {
                sending = false
            }
        }
    }

    val v = view
    val finished = v != null && (v.done || v.next == null)
    val items = remember(v, pendingAnswer, sending, sendError) {
        buildList<ArchiveItem> {
            if (v == null) return@buildList
            v.answered.forEach { turn ->
                add(ArchiveItem.Island(turn.question))
                add(ArchiveItem.User(turn.answer))
                if (turn.reply.isNotBlank()) add(ArchiveItem.Island(turn.reply))
                turn.memories.forEach { add(ArchiveItem.Memory(it)) }
            }
            val next = v.next
            if (next != null && !v.done) {
                add(ArchiveItem.Island(next.text))
                pendingAnswer?.let { add(ArchiveItem.User(it)) }
                if (sending) add(ArchiveItem.Thinking)
                sendError?.let { add(ArchiveItem.Error(it)) }
            } else {
                add(ArchiveItem.Summary(v.answered.sumOf { it.memories.size }))
            }
        }
    }

    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) listState.animateScrollToItem(items.size - 1)
    }

    val title = v?.let { "存档 · ${it.city}" } ?: "存档"
    val next = v?.next
    SubPage(
        title = title,
        onBack = onBack,
        titleNote = "AI 生成",
        bottomBar = if (v != null && !finished && next != null) {
            {
                Column(Modifier.fillMaxWidth()) {
                    if (next.chips.isNotEmpty()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            next.chips.forEach { chip ->
                                IslandChip(chip, onClick = { if (!sending) submit(chip) })
                            }
                        }
                    }
                    ChatInputBar(
                        value = input,
                        onValueChange = { input = it },
                        onSend = { submit(input.trim()) },
                        placeholder = "也可以自己说说",
                        enabled = !sending,
                    )
                }
            }
        } else null,
    ) {
        when {
            v == null && loadError != null -> ErrorPage(loadError!!) { reload++ }
            v == null -> LoadingPage()
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(items) { _, item ->
                    when (item) {
                        is ArchiveItem.Island -> IslandTextBubble(item.text)
                        is ArchiveItem.User -> UserBubble(item.text)
                        is ArchiveItem.Memory -> MemoryStrip("小岛记下了：", item.memory)
                        ArchiveItem.Thinking -> ThinkingBubble()
                        is ArchiveItem.Error -> ErrorBubble(item.message) { pendingAnswer?.let { submit(it) } }
                        is ArchiveItem.Summary -> SummaryCard(item.count, onOpenMemories)
                    }
                }
            }
        }
    }
}

/** 全部答完的总结卡 */
@Composable
private fun SummaryCard(count: Int, onOpenMemories: () -> Unit) {
    IslandCard(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(20.dp)) {
        Text("存好啦，下次排行程会参考这 $count 件事", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(14.dp))
        PillButton("看看小岛记得的", onOpenMemories)
    }
}
