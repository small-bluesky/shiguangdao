package com.shiguangdao.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.shiguangdao.app.home.HOME_MOCK
import com.shiguangdao.app.home.HomeScreen
import com.shiguangdao.app.privacy.PrivacyConsentScreen
import com.shiguangdao.app.recognize.MockRecognitionApi
import com.shiguangdao.app.recognize.RecognizeFlow
import com.shiguangdao.app.recognize.RecognizeUiState
import com.shiguangdao.app.recognize.RecognizingScreen
import com.shiguangdao.app.savelink.SaveLinkScreen
import kotlinx.coroutines.launch

/**
 * 单 Activity 入口（T1.1.2 + T2.7.1 + T2.3.2/3.3）。
 * 未同意隐私政策 → 隐私协议页（无 SDK 初始化）；
 * 同意后 → 底栏三 Tab；系统分享（ACTION_SEND）直接落存链接页并带入内容。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gate = (application as ShiguangdaoApp).privacyGate
        // T2.3.2 分享接收：从小红书分享面板进来，文字直接带入存链接页
        val sharedText = extractSharedText(intent)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (gate.isAgreed()) {
                        MainTabs(home = HOME_MOCK, sharedText = sharedText)
                    } else {
                        PrivacyConsentScreen(
                            onAgree = { gate.agree() },
                            onDecline = { finish() },
                        )
                    }
                }
            }
        }
    }

    private fun extractSharedText(intent: Intent?): String? =
        intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)
            ?.takeIf { it.isNotBlank() }
}

private enum class Tab(val label: String) { GO("出发"), MAP("地图"), ME("我的") }

@Composable
private fun MainTabs(home: com.shiguangdao.app.home.HomeUiState, sharedText: String? = null) {
    var current by remember { mutableStateOf(Tab.GO) }
    var clipHint by remember { mutableStateOf<String?>(null) }
    var showSaveLink by remember { mutableStateOf(sharedText != null) }
    var saveLinkInitial by remember { mutableStateOf(sharedText) }
    var recognizeState by remember { mutableStateOf<RecognizeUiState>(RecognizeUiState.Idle) }
    // T2.4.8 会话勾选状态：补截图后按地点名恢复（F1-R11 勾选保持）
    var sessionChecked by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    val flow = remember { RecognizeFlow(MockRecognitionApi()) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab && !showSaveLink && recognizeState == RecognizeUiState.Idle,
                        onClick = {
                            current = tab
                            showSaveLink = false
                            recognizeState = RecognizeUiState.Idle
                        },
                        icon = {},
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Surface(modifier = Modifier.padding(padding)) {
            when {
                recognizeState != RecognizeUiState.Idle -> RecognizingScreen(
                    state = recognizeState,
                    onRetry = { /* 重跑由 SaveLinkScreen 重新发起 */ },
                    onClose = { recognizeState = RecognizeUiState.Idle },
                    onSave = { indexes, wish ->
                        // mock 保存：N3 联调时换 POST /v1/recognitions/{id}/save（结构已定，shared RecognitionSave）
                        recognizeState = RecognizeUiState.Saved(indexes.size, wish)
                    },
                    sessionChecked = sessionChecked,
                    onCheckedChange = { sessionChecked = it },
                    onSupplement = { imageCount ->
                        // 补截图：partialOf 关联原任务（T2.4.8），结果并入同一列表
                        val originId = (recognizeState as? RecognizeUiState.Done)?.recognitionId
                        scope.launch {
                            flow.run(
                                kind = "screenshot",
                                shortUrl = null,
                                imageCount = imageCount,
                                partialOf = originId,
                            ) { state -> recognizeState = state }
                        }
                    },
                )
                showSaveLink -> SaveLinkScreen(
                    initialText = saveLinkInitial,
                    onRecognize = { kind, link, count ->
                        scope.launch {
                            flow.run(
                                kind = if (kind.name == "LINK") "link" else "screenshot",
                                shortUrl = link,
                                imageCount = count,
                            ) { state -> recognizeState = state }
                        }
                    },
                )
                current == Tab.GO -> HomeScreen(
                    state = home.copy(clipHintLink = clipHint),
                    onSaveLink = {
                        saveLinkInitial = null
                        showSaveLink = true
                    },
                )
                current == Tab.MAP -> Placeholder("地图（T2.6 实现）")
                current == Tab.ME -> Placeholder("我的（T2.2.4 登录流后完善）")
            }
        }
    }
}

@Composable
private fun Placeholder(text: String) {
    Text(text)
}