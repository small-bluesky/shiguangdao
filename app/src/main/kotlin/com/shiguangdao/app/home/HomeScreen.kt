package com.shiguangdao.app.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.ui.Dot
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.IslandChip
import com.shiguangdao.app.ui.PersonAvatar
import com.shiguangdao.app.ui.PillButton
import com.shiguangdao.app.ui.SectionTitle
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.theme.Pill
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.HomeCard
import com.shiguangdao.shared.HomeView
import java.time.LocalTime

/** 按本地时间问候：5–11 早上好、11–14 中午好、14–18 下午好、其余晚上好 */
fun greeting(now: LocalTime = LocalTime.now()): String = when (now.hour) {
    in 5..10 -> "早上好"
    in 11..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}

/**
 * 首页“出发”：只突出三件事——问小岛、存链接、提醒与灵感。
 * home 为空时主卡位置显示加载或出错，顶部问候照常（名字来自登录会话）。
 */
@Composable
fun HomeScreen(
    session: DemoSession,
    home: HomeView?,
    error: String?,
    onRetry: () -> Unit,
    clipLink: String?,
    onAsk: (text: String?, send: Boolean) -> Unit,
    onOpenMemories: () -> Unit,
    onSaveLink: (initialText: String?) -> Unit,
    onCard: (HomeCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    Column(
        modifier
            .fillMaxSize()
            .background(Island.Cream)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Header(session)
        Spacer(Modifier.height(18.dp))

        when {
            home != null -> AskCard(home, maxHeight = screenH * 0.45f, onAsk = onAsk, onOpenMemories = onOpenMemories)
            error != null -> IslandCard(Modifier.fillMaxWidth()) {
                Text(error, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                PillButton("重试", onRetry, small = true)
            }
            else -> Box(Modifier.fillMaxWidth().height(screenH * 0.4f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = Island.MountainDeep, strokeWidth = 3.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        SaveLinkCard(clipLink, onSaveLink)

        val cards = home?.cards.orEmpty().take(3)
        if (cards.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("提醒与灵感")
            Spacer(Modifier.height(6.dp))
            cards.forEach { card ->
                ReminderCard(card, onClick = { onCard(card) })
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Header(session: DemoSession) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.island_logo), contentDescription = null, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Hi，${session.me.name}", style = MaterialTheme.typography.headlineSmall)
            Text(greeting(), style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
        }
        // 两个重叠头像：伴侣在后，自己在前
        Box(Modifier.width(70.dp).height(44.dp)) {
            PersonAvatar(session.partner.avatar, 40.dp, Modifier.align(Alignment.CenterEnd))
            PersonAvatar(session.me.avatar, 44.dp, Modifier.align(Alignment.CenterStart), ring = true)
        }
    }
}

@Composable
private fun AskCard(home: HomeView, maxHeight: Dp, onAsk: (String?, Boolean) -> Unit, onOpenMemories: () -> Unit) {
    IslandCard(
        Modifier.fillMaxWidth().heightIn(max = maxHeight),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 14.dp),
    ) {
        Image(
            painterResource(R.drawable.island_hero),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 150.dp),
        )
        Text("想去哪儿，跟小岛说说", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        // 胶囊输入框：点了进问小岛并弹键盘
        Row(
            Modifier
                .fillMaxWidth()
                .clip(Pill)
                .background(Island.CreamDeep)
                .clickable { onAsk(null, false) }
                .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("元旦去哪儿、周末怎么过", style = MaterialTheme.typography.bodyLarge, color = Island.InkFaint, modifier = Modifier.weight(1f), maxLines = 1)
            Box(Modifier.size(34.dp).clip(CircleShape).background(Island.MountainLight), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Search, contentDescription = "问小岛", tint = Island.Ink, modifier = Modifier.size(18.dp))
            }
        }
        if (home.quickAsks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                home.quickAsks.take(3).forEach { q -> IslandChip(q, onClick = { onAsk(q, true) }) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.clip(Pill).clickable(onClick = onOpenMemories).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("小岛记得你们 ${home.memoryCount} 件事", style = MaterialTheme.typography.labelMedium, color = Island.InkSoft)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.InkSoft, modifier = Modifier.size(18.dp))
        }
    }
}

/** 存链接：平时是入口；剪贴板里有小红书链接时换成“刚复制了一条小红书链接 + 存进来” */
@Composable
private fun SaveLinkCard(clipLink: String?, onSaveLink: (String?) -> Unit) {
    IslandCard(
        Modifier.fillMaxWidth(),
        onClick = { onSaveLink(clipLink) },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Island.CreamDeep), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = Island.Ink)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (clipLink != null) {
                    Text("刚复制了一条小红书链接", style = MaterialTheme.typography.titleMedium)
                    Text(clipLink, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text("存一个想去的地方", style = MaterialTheme.typography.titleMedium)
                    Text("粘贴小红书链接，或选几张截图", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (clipLink != null) {
                Spacer(Modifier.width(8.dp))
                PillButton("存进来", onClick = { onSaveLink(clipLink) }, small = true)
            } else {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Island.Ink)
            }
        }
    }
}

@Composable
private fun ReminderCard(card: HomeCard, onClick: () -> Unit) {
    val dot = when (card.kind) {
        "trip" -> Island.Sea
        "archive" -> Island.Blush
        else -> Island.Sun
    }
    IslandCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(dot, 10.dp, Modifier.offset(y = 1.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.body, style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            PillButton(card.actionLabel, onClick = onClick, small = true)
        }
    }
}
