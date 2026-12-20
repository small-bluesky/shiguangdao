package com.shiguangdao.app.recognize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 识别流程 UI（T2.3.3）：加载态（三步文案轮换）、失败态（错误文案 + 重试）、
 * 完成态（简版结果列表；完整结果页含留言/跨城分段/勾选在 T2.4.7）。
 */
@Composable
fun RecognizingScreen(
    state: RecognizeUiState,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onSave: (selectedIndexes: List<Int>, wish: String?) -> Unit = { _, _ -> },
    sessionChecked: Map<String, Boolean> = emptyMap(),
    onCheckedChange: (Map<String, Boolean>) -> Unit = {},
    onSupplement: (imageCount: Int) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            is RecognizeUiState.Idle -> {}
            is RecognizeUiState.Submitting -> Loading("正在提交…")
            is RecognizeUiState.Polling -> Loading(POLL_STEPS.getOrElse(state.step) { POLL_STEPS.first() })
            is RecognizeUiState.Failed -> Failed(state.message, onRetry, onClose)
            is RecognizeUiState.Done -> RecognitionResultScreen(
                result = state.result,
                initialChecked = sessionChecked,
                onCheckedChange = onCheckedChange,
                onSupplement = onSupplement,
                onSave = onSave,
            )
            is RecognizeUiState.Saved -> Saved(state, onClose)
        }
    }
}

@Composable
private fun Saved(state: RecognizeUiState.Saved, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("存好了", style = MaterialTheme.typography.titleMedium)
        Text("新加 ${state.count} 个点，地图上能看到", style = MaterialTheme.typography.bodyMedium)
        state.wish?.let {
            Text("记下了你说的：「$it」，下次推荐会参考", style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = onClose) { Text("回到出发页") }
    }
}

@Composable
private fun Loading(stepText: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(modifier = Modifier.height(24.dp))
        Column {
            Text("小岛在读这篇笔记", style = MaterialTheme.typography.titleMedium)
            Text(stepText, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Failed(message: String, onRetry: () -> Unit, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry) { Text("再试一次") }
                Button(onClick = onClose) { Text("知道了") }
            }
        }
    }
}

@Composable
private fun Done(state: RecognizeUiState.Done) {
    val result = state.result
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("识别完成", style = MaterialTheme.typography.titleMedium)
        result.title?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        result.places.forEach { place ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row {
                        Text(place.name, fontWeight = FontWeightBold)
                        Spacer(Modifier.weight(1f))
                        Text(place.city ?: "", style = MaterialTheme.typography.labelSmall)
                    }
                    place.dish?.let { Text("推荐：$it", style = MaterialTheme.typography.bodySmall) }
                    place.how?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (place.status == "pending") {
                        Text(
                            "找到 ${place.candidates.size} 个同名位置，待确认",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
        Text(
            "共 ${result.places.size} 个地点（完整结果页在 T2.4.7）",
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

private val FontWeightBold = androidx.compose.ui.text.font.FontWeight.Bold