package com.shiguangdao.app.recognize

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.shiguangdao.shared.RecognitionPlace
import com.shiguangdao.shared.RecognitionResult

/**
 * 识别结果页（T2.4.7 + T2.4.8，对齐原型 v2.2 交互）。
 * 自上而下：原笔记卡 → 留言框 → 按城市分段的地点列表（勾选/状态标签）→ 存储按钮。
 * 勾选规则（F1-R17/R18）：你存过的置灰不可勾；对方存过的默认勾上；新点默认勾上。
 * 降级（T2.4.8）：partial 且无地点 → 「这篇读不全，截图补一下」；补截图结果并入同一列表，
 * 勾选状态按地点名保持（initialChecked 由会话层传入）。
 */
@Composable
fun RecognitionResultScreen(
    result: RecognitionResult,
    initialChecked: Map<String, Boolean> = emptyMap(),
    onCheckedChange: (Map<String, Boolean>) -> Unit = {},
    onSupplement: (imageCount: Int) -> Unit = {},
    onSave: (selectedIndexes: List<Int>, wish: String?) -> Unit,
) {
    // 勾选状态：index → 是否勾选（mine 不可勾不进表）；补截图后按 name 恢复会话勾选
    val checked = remember(result) {
        val defaults = result.places.withIndex()
            .filter { it.value.tag != "mine" }
            .associate { (index, place) -> index to (initialChecked[place.name] ?: true) }
        mutableStateOf(defaults)
    }
    var wish by remember { mutableStateOf("") }

    val checkedCount = checked.value.count { it.value }
    val grouped = result.places.withIndex().groupBy { it.value.city ?: "其他" }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9),
    ) { uris -> if (uris.isNotEmpty()) onSupplement(uris.size) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NoteCard(result)
        if (result.partial && result.places.isEmpty()) {
            PartialCard {
                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        WishInput(wish) { wish = it }
        grouped.forEach { (city, places) ->
            Text(
                "识别到 ${places.size} 个地点 · $city",
                style = MaterialTheme.typography.titleSmall,
            )
            places.forEach { (index, place) ->
                PlaceRow(
                    place = place,
                    checked = checked.value[index] == true,
                    onToggle = {
                        if (place.tag != "mine") {
                            checked.value = checked.value.toMutableMap().apply {
                                put(index, !(checked.value[index] ?: false))
                            }
                            // 按地点名上报会话层（补截图后恢复用）
                            onCheckedChange(
                                result.places.withIndex()
                                    .filter { it.value.tag != "mine" }
                                    .associate { (i, p) -> p.name to (checked.value[i] == true) },
                            )
                        }
                    },
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        Text(
            "存为 我想去，余淮在地图上能看到",
            style = MaterialTheme.typography.labelSmall,
        )
        Button(
            onClick = {
                onSave(checked.value.filter { it.value }.keys.toList(), wish.ifBlank { null })
            },
            enabled = checkedCount > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("存 $checkedCount 个")
        }
    }
}

/** 读不全提示卡（F1-R11：不阻断，可补截图或直接存已认出的） */
@Composable
private fun PartialCard(onPickImages: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("这篇读不全", style = MaterialTheme.typography.titleSmall)
                Text(
                    "笔记被删或被风控。截图补一下，认出的地点照样能存。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = onPickImages) { Text("选截图") }
        }
    }
}

@Composable
private fun NoteCard(result: RecognitionResult) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row {
                Text(result.title ?: "小红书笔记", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text("原文 ›", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            val authorLine = listOfNotNull(result.author, result.publishedOn).joinToString(" · ")
            if (authorLine.isNotBlank()) {
                Text(authorLine, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun WishInput(wish: String, onChange: (String) -> Unit) {
    Column {
        Text("为啥想去？跟小岛说一句 不写也行", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = wish,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("比如：这家苹果糖下次去青岛要吃") },
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
        )
    }
}

@Composable
private fun PlaceRow(place: RecognitionPlace, checked: Boolean, onToggle: () -> Unit) {
    val disabled = place.tag == "mine"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (disabled) 0.5f else 1f)
            .clickable { onToggle() },
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = !disabled)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(place.name, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.size(6.dp))
                    Text(place.kind, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
                val summary = place.dish?.let { "推荐：$it" } ?: place.how ?: ""
                if (summary.isNotBlank()) {
                    Text(summary, style = MaterialTheme.typography.bodySmall)
                }
                if (place.status == "pending") {
                    Text(
                        "找到 ${place.candidates.size} 个同名位置，选一个 ›",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            TagBadge(place.tag)
        }
    }
}

@Composable
private fun TagBadge(tag: String) {
    val label = when (tag) {
        "mine" -> "你存过"
        "partner" -> "余淮存过"
        "both" -> "你们存过"
        else -> "新"
    }
    Surface(
        shape = CircleShape,
        color = when (tag) {
            "new" -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.secondaryContainer
        },
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}