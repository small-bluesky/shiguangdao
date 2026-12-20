package com.shiguangdao.app.savelink

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 存链接全流程：粘贴链接 / 选截图 → 识别中 → 勾选存入（由地图与存链接子任务实现）。
 * initialText：剪贴板或系统分享带入的文字；onSaved(count)：存入几个地点。
 */
@Composable
fun SaveLinkFlow(
    initialText: String?,
    onClose: () -> Unit,
    onSaved: (count: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Text("存一个想去的地方", modifier = modifier)
}
