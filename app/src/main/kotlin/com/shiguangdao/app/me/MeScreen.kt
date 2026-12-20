package com.shiguangdao.app.me

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.ui.ErrorPage
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.LoadingPage
import com.shiguangdao.app.ui.PersonAvatar
import com.shiguangdao.app.ui.SubPage
import com.shiguangdao.app.ui.TagPill
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.app.ui.monthDay
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.weekday
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.TripSummary
import kotlinx.coroutines.CancellationException

/**
 * “我的”：两人头像和名字；入口：小岛记得的（条数）、我们的行程、回忆录（v1.1 开放，不可点）、
 * 以伴侣身份看看（切换登录另一个人，全部数据重载）。不放旅行币。
 */
@Composable
fun MeScreen(
    session: DemoSession,
    onOpenMemories: () -> Unit,
    onOpenTrips: () -> Unit,
    onSwitch: () -> Unit,
    switching: Boolean,
    modifier: Modifier = Modifier,
) {
    // 记忆条数：加载中或没拿到时不显示数字（记忆页里会写清原因）
    var memoryCount by remember(session.userId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(session.userId) {
        memoryCount = try {
            IslandApi.memories().size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Island.Cream)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        // 两人头像：伴侣在后，自己在前
        Box(Modifier.align(Alignment.CenterHorizontally)) {
            PersonAvatar(session.partner.avatar, 72.dp)
            PersonAvatar(session.me.avatar, 72.dp, Modifier.padding(start = 54.dp), ring = true)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "${session.me.name} 和 ${session.partner.name}",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(28.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EntryRow(
                title = "小岛记得的",
                trailing = memoryCount?.let { "$it 件" },
                onClick = onOpenMemories,
            )
            EntryRow(title = "我们的行程", onClick = onOpenTrips)
            EntryRow(
                title = "回忆录",
                trailing = "v1.1 开放",
                onClick = null,
                locked = true,
            )
            EntryRow(
                title = if (switching) "正在切换…" else "以${session.partner.name}身份看看",
                onClick = if (switching) null else onSwitch,
                leadingAvatar = session.partner.avatar,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 入口行：标题 + 右侧补充 + ›；locked 时灰色带锁、不可点 */
@Composable
private fun EntryRow(
    title: String,
    onClick: (() -> Unit)?,
    trailing: String? = null,
    locked: Boolean = false,
    leadingAvatar: String? = null,
) {
    val textColor: Color = if (locked) Island.InkFaint else Island.Ink
    IslandCard(
        Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingAvatar != null) {
                PersonAvatar(leadingAvatar, 28.dp)
                Spacer(Modifier.width(10.dp))
            }
            if (locked) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = Island.InkFaint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = textColor, modifier = Modifier.weight(1f))
            if (trailing != null) {
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = if (locked) Island.InkFaint else Island.InkSoft)
                Spacer(Modifier.width(4.dp))
            }
            if (!locked) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.Ink)
            }
        }
    }
}

/** 行程状态 → 中文与填色 */
private fun statusLabel(status: String): Pair<String, Color> = when (status) {
    "DONE" -> "回来了" to Island.Blush
    "ARCHIVED" -> "已存档" to Island.MountainLight
    else -> "待出发" to Island.Sea
}

/** 我们的行程列表 → 点一条进行程页 */
@Composable
fun TripsListScreen(onBack: () -> Unit, onOpenTrip: (Long) -> Unit) {
    var trips by remember { mutableStateOf<List<TripSummary>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loadError = null
        try {
            trips = IslandApi.trips()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = errorText(e)
        }
    }

    SubPage(title = "我们的行程", onBack = onBack) {
        val list = trips
        when {
            list == null && loadError != null -> ErrorPage(loadError!!) { reload++ }
            list == null -> LoadingPage()
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("还没有行程，去问问小岛吧", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(list, key = { it.id }) { t ->
                    val (label, color) = statusLabel(t.status)
                    IslandCard(
                        Modifier.fillMaxWidth(),
                        onClick = { onOpenTrip(t.id) },
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.city, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${monthDay(t.startDate)} ${weekday(t.startDate)} 起 · ${t.days} 天",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TagPill(label, color)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.Ink)
                        }
                    }
                }
            }
        }
    }
}
