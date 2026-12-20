package com.shiguangdao.app.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.ui.ErrorPage
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.LoadingPage
import com.shiguangdao.app.ui.PersonAvatar
import com.shiguangdao.app.ui.PillButton
import com.shiguangdao.app.ui.SubPage
import com.shiguangdao.app.ui.TagPill
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.MemoryView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 一组记忆：组名 + 组标题旁的头像 + 条目 */
private data class MemoryGroup(val key: String, val title: String, val avatars: List<String>, val items: List<MemoryView>)

/**
 * 记忆页“小岛记得的”：按 两个人 / 我 / 伴侣 分组（who 换成名字），
 * 每条可删；删掉后排行程不再参考（服务端软删）。
 */
@Composable
fun MemoryScreen(session: DemoSession, onBack: () -> Unit) {
    var list by remember(session.userId) { mutableStateOf<List<MemoryView>?>(null) }
    var loadError by remember(session.userId) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<MemoryView?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(session.userId, reload) {
        loadError = null
        try {
            list = IslandApi.memories()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = errorText(e)
        }
    }

    SubPage(title = "小岛记得的", onBack = onBack) {
        val current = list
        when {
            current == null && loadError != null -> ErrorPage(loadError!!) { reload++ }
            current == null -> LoadingPage()
            current.isEmpty() -> EmptyMemories(session)
            else -> {
                val groups = listOf(
                    MemoryGroup("both", "两个人", listOf(session.partner.avatar, session.me.avatar), current.filter { it.who == "both" }),
                    MemoryGroup("me", session.me.name, listOf(session.me.avatar), current.filter { it.who == "me" }),
                    MemoryGroup("partner", session.partner.name, listOf(session.partner.avatar), current.filter { it.who == "partner" }),
                ).filter { it.items.isNotEmpty() }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    actionError?.let { msg ->
                        item(key = "error") { Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    }
                    groups.forEach { group ->
                        item(key = "h_${group.key}") { GroupHeader(group.title, group.avatars, group.items.size) }
                        items(group.items, key = { it.id }) { m -> MemoryCard(m) { toDelete = m } }
                    }
                }
            }
        }
    }

    toDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { if (!deleting) toDelete = null },
            containerColor = Island.Paper,
            title = { Text("删掉这条？", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(m.text, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("删掉后，排行程不再参考这条", style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
                }
            },
            confirmButton = {
                PillButton(if (deleting) "正在删…" else "删掉", enabled = !deleting, onClick = {
                    deleting = true
                    actionError = null
                    scope.launch {
                        try {
                            IslandApi.deleteMemory(m.id)
                            list = list?.filterNot { it.id == m.id }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            actionError = "没删掉“${m.text}”：${errorText(e)}"
                        } finally {
                            deleting = false
                            toDelete = null
                        }
                    }
                })
            },
            dismissButton = {
                PillButton("留着", filled = false, enabled = !deleting, onClick = { toDelete = null })
            },
        )
    }
}

/** 组标题：头像（两个人时重叠，自己在前）+ 名字 + 条数 */
@Composable
private fun GroupHeader(title: String, avatars: List<String>, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            avatars.forEachIndexed { i, a ->
                PersonAvatar(a, 28.dp, Modifier.padding(start = (i * 18).dp), ring = i > 0)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Text("$count 件", style = MaterialTheme.typography.bodySmall)
    }
}

/** 单条记忆：类型标签、正文、来源，右上角删除 */
@Composable
private fun MemoryCard(m: MemoryView, onDelete: () -> Unit) {
    IslandCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                TagPill(m.kindLabel, color = Island.MountainLight)
                Spacer(Modifier.height(8.dp))
                Text(m.text, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
                Text(m.source, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "删掉这条", tint = Island.Ink)
            }
        }
    }
}

/** 空状态：两个人的头像 + 一句话 */
@Composable
private fun EmptyMemories(session: DemoSession) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(session.me.avatar, 72.dp)
            PersonAvatar(session.partner.avatar, 72.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "还没记住什么，出去玩一趟回来聊聊吧",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 280.dp),
        )
    }
}
