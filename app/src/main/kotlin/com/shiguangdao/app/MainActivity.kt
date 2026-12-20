package com.shiguangdao.app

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.shiguangdao.app.home.HOME_MOCK
import com.shiguangdao.app.home.HomeScreen
import com.shiguangdao.app.privacy.PrivacyConsentScreen
import com.shiguangdao.app.savelink.SaveLinkScreen

/**
 * 单 Activity 入口（T1.1.2 + T2.7.1）。
 * 未同意隐私政策 → 隐私协议页（无 SDK 初始化）；
 * 同意后 → 底栏三 Tab：出发（骨架）/ 地图（占位）/ 我的（占位）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gate = (application as ShiguangdaoApp).privacyGate
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (gate.isAgreed()) {
                        MainTabs(home = HOME_MOCK)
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
}

private enum class Tab(val label: String) { GO("出发"), MAP("地图"), ME("我的") }

@Composable
private fun MainTabs(home: com.shiguangdao.app.home.HomeUiState) {
    var current by remember { mutableStateOf(Tab.GO) }
    var clipHint by remember { mutableStateOf<String?>(null) }
    var showSaveLink by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab && !showSaveLink,
                        onClick = { current = tab; showSaveLink = false },
                        icon = {},
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Surface(modifier = Modifier.padding(padding)) {
            when {
                showSaveLink -> SaveLinkScreen(
                    onRecognize = { _, _, _ -> /* T2.3.3 识别提交与轮询（mock 管线） */ },
                )
                current == Tab.GO -> HomeScreen(
                    state = home.copy(clipHintLink = clipHint),
                    onSaveLink = { showSaveLink = true },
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