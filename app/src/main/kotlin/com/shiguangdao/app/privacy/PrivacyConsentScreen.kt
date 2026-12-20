package com.shiguangdao.app.privacy

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.ui.IslandCard
import com.shiguangdao.app.ui.PillButton

/**
 * 隐私同意页：首次启动、未同意时显示。“同意”进入 App 并按序初始化 SDK（高德最先）；“不同意”退出。
 * 只写这一版实际会做的事：存哪些数据、什么时候读剪贴板、用了哪个第三方 SDK。
 */
@Composable
fun PrivacyConsentScreen(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(40.dp))
            Image(painterResource(R.drawable.island_logo), contentDescription = null, modifier = Modifier.size(96.dp))
            Spacer(Modifier.height(16.dp))
            Text("用之前，先看一下隐私说明", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp))
            IslandCard(Modifier.fillMaxWidth()) {
                Item("存什么", "你们存的地点、行程、存档里的回答，和小岛记下的事。")
                Spacer(Modifier.height(14.dp))
                Item("剪贴板", "回到 App 时读一次，只认小红书链接，不存原文。")
                Spacer(Modifier.height(14.dp))
                Item("第三方", "地图用高德 SDK，你同意后才启动。")
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("不同意", onClick = onDecline, filled = false, modifier = Modifier.weight(1f))
            PillButton("同意", onClick = onAgree, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Item(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(body, style = MaterialTheme.typography.bodyMedium)
}
