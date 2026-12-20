package com.shiguangdao.app.savelink

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiguangdao.shared.XhsLink

/**
 * 存链接页（T2.3.1）。
 * 粘贴入口：标准输入框 + 系统粘贴菜单（四厂商 SecurityPasteView 粘贴控件在 T2.8.2 真机轮次适配）；
 * 截图选择：系统照片选择器 PickMultipleVisualMedia(9)，上限 9 张由系统选择器强制（F1-R7）。
 * 「识别」提交在 T2.3.3 接轮询（当前 mock）。
 */
@Composable
fun SaveLinkScreen(
    initialText: String? = null,
    onRecognize: (kind: SaveKind, link: String?, imageCount: Int) -> Unit,
) {
    var text by remember { mutableStateOf(initialText ?: "") }
    var imageCount by remember { mutableStateOf(0) }

    val link = XhsLink.extract(text)
    val canRecognize = link != null || imageCount > 0

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9),
    ) { uris -> imageCount = uris.size }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("存链接", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("粘贴小红书分享文字（标题 + 链接）") },
            shape = RoundedCornerShape(14.dp),
            minLines = 2,
        )

        if (text.isNotBlank() && link == null) {
            Text(
                "没认出小红书链接：复制的文字要带「小红书」和短链",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        OutlinedButton(
            onClick = {
                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (imageCount == 0) "＋ 选截图（最多 9 张）" else "已选 $imageCount 张截图，点我重选")
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = {
                if (link != null) {
                    onRecognize(SaveKind.LINK, link, 0)
                } else if (imageCount > 0) {
                    onRecognize(SaveKind.SCREENSHOT, null, imageCount)
                }
            },
            enabled = canRecognize,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (link != null) "识别这篇笔记" else "识别 $imageCount 张截图")
        }

        HintCard()
    }
}

enum class SaveKind { LINK, SCREENSHOT }

@Composable
private fun HintCard() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "识别免费，不扣旅行币。\n" +
                "只存提取出的地点、拍法和特色菜，不存笔记原文和图片。",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp),
        )
    }
}