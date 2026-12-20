package com.shiguangdao.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 出发页（T2.7.1 骨架，mock 数据）。
 * 结构与原型 v2.2 对齐：头部 → 问小岛 → 剪贴板提示条 → 仪表盘 → 出行轮播 → 小岛提醒。
 * 问小岛 M3 激活；轮播与提醒容器后续任务填充。
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onSaveLink: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        HomeHeader(spaceName = state.spaceName, onSaveLink = onSaveLink)
        Spacer(Modifier.height(10.dp))
        AskBar(onAsk = { /* M3 激活（T4.2.3） */ })
        state.clipHintLink?.let { link ->
            Spacer(Modifier.height(10.dp))
            ClipHintBar(link = link, onDismiss = { /* 状态由 VM 持有，骨架期由调用方重渲染 */ })
        }
        Spacer(Modifier.height(10.dp))
        DashboardCard(state.dashboard)
        Spacer(Modifier.height(10.dp))
        // 出行轮播容器（T2.7.3 填充：假期候选卡 + 已排行程卡）
        PlaceholderCard(title = "🧳 出行卡片", body = "轮播（T2.7.3 实现）")
        Spacer(Modifier.height(10.dp))
        // 小岛提醒容器（M3 填充：四类提醒列表）
        PlaceholderCard(title = "🔔 小岛提醒", body = "提醒列表（M3 实现）")
    }
}

@Composable
private fun HomeHeader(spaceName: String, onSaveLink: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "拾光岛",
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(spaceName, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
        IconButton(onClick = onSaveLink) {
            Icon(Icons.Filled.Add, contentDescription = "存链接")
        }
    }
}

/** 问小岛输入框（M3 激活；占位文案照 PRD） */
@Composable
private fun AskBar(onAsk: () -> Unit) {
    OutlinedTextField(
        value = "",
        onValueChange = {},
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("问小岛：元旦 3 天去哪？") },
        shape = RoundedCornerShape(20.dp),
        singleLine = true,
        readOnly = true, // 骨架期只展示；T4.2.3 接对话页
    )
}

/** 剪贴板提示条（T2.5.2 完善说明页；骨架期展示链接 + 关闭） */
@Composable
private fun ClipHintBar(link: String, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("剪贴板里有一条小红书链接", style = MaterialTheme.typography.labelMedium)
            Text(link, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1)
            Text("识别", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { /* T2.3.3 */ })
            Spacer(Modifier.size(8.dp))
            Icon(Icons.Filled.Close, contentDescription = "关闭", modifier = Modifier
                .size(16.dp)
                .clickable { onDismiss() })
        }
    }
}

/** 仪表盘两行（F3-R7/R8） */
@Composable
private fun DashboardCard(d: HomeUiState.Dashboard) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("你们存的", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${d.totalSpots}", fontSize = 24.sp, fontWeight = FontWeight.Black)
                        Text(" 个点", style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        "去过 ${d.visited} · 还没去 ${d.notVisited} · ${d.cityCount} 座城",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Ring(percent = d.visitedPercent, sizeDp = 46)
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "还没去的：${d.topCities.joinToString(" · ")} · 去地图看 ›",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** 去过比例环形图 */
@Composable
private fun Ring(percent: Int, sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percent%", fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text("去过", fontSize = 8.sp)
        }
    }
}

@Composable
private fun PlaceholderCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodySmall)
        }
    }
}