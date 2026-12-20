package com.shiguangdao.app.map

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 地图页：顶部“想去 · 去过 · 城市”统计 + 高德地图图钉（由地图与存链接子任务实现） */
@Composable
fun MapScreen(modifier: Modifier = Modifier) {
    Text("地图", modifier = modifier)
}
