package com.shiguangdao.app.demo

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

/**
 * 录演示用（只在 debug 包）：
 * adb shell am broadcast -a com.shiguangdao.app.DEMO -p com.shiguangdao.app --es type "文字"  → 逐字打进当前聚焦的输入框
 * adb shell am broadcast -a com.shiguangdao.app.DEMO -p com.shiguangdao.app --es clip "文字"  → 写进系统剪贴板
 */
class DemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("type")?.takeIf { it.isNotEmpty() }?.let { DemoTyper.type(it) }
        intent.getStringExtra("clip")?.takeIf { it.isNotEmpty() }?.let {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("demo", it))
        }
    }
}
