package com.shiguangdao.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shiguangdao.app.privacy.PrivacyConsentScreen

/**
 * 单 Activity 入口（T1.1.2 两阶段）。
 * 未同意隐私政策 → 停在隐私协议页，本进程无任何 SDK 初始化；
 * 同意（或老用户）→ 进主界面（M1 逐步替换为出发页）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gate = (application as ShiguangdaoApp).privacyGate
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (gate.isAgreed()) {
                        HomePlaceholder()
                    } else {
                        PrivacyConsentScreen(
                            onAgree = { gate.agree(); setContent { MaterialTheme { Surface(modifier = Modifier.fillMaxSize()) { HomePlaceholder() } } } },
                            onDecline = { finish() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePlaceholder() {
    Text("拾光岛")
}