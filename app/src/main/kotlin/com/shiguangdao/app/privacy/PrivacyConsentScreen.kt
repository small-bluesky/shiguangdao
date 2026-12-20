package com.shiguangdao.app.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 隐私政策同意页（T1.1.2）。
 * 首次启动、用户未同意时显示；「同意」进入 App 并触发 SDK 初始化；「不同意」退出。
 */
@Composable
fun PrivacyConsentScreen(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("欢迎使用拾光岛", style = MaterialTheme.typography.headlineMedium)
        Text("使用前，请阅读并同意《隐私政策》", style = MaterialTheme.typography.bodyMedium)

        Text(
            text = PRIVACY_SUMMARY,
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                Text("不同意并退出")
            }
            Button(onClick = onAgree, modifier = Modifier.weight(1f)) {
                Text("同意并继续")
            }
        }
    }
}

private const val PRIVACY_SUMMARY = """
我们收集的信息：
· 手机号（仅存哈希，用于双人空间和旅行币账户）
· 你存的收藏点位、行程、与小岛的对话记忆

我们在什么时机读剪贴板：
· App 回到前台时读一次，只识别小红书分享链接；识别后不存原文。「我的 › 设置」里可关闭。

第三方 SDK 清单（高德地图、阿里云推送、号码认证、微信支付、支付宝）各自收集什么，见《隐私政策》全文。

你可以随时在「我的 › 设置」里关闭剪贴板识别和推送；注销账户会删除你的全部数据。
"""