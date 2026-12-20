package com.shiguangdao.app.privacy

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

/**
 * 高德隐私接口初始化器（T1.1.2 骨架，实际 SDK 调用在 T2.6.1 接入）。
 *
 * 技术文档 §3.2 顺序（接入后启用）：
 * 1. MapsInitializer.updatePrivacyShow(context, true, true)
 * 2. MapsInitializer.updatePrivacyAgree(context, true)
 * 3. ServiceSettings.updatePrivacyShow / updatePrivacyAgree 同名两步
 * 顺序错了地图白屏（12-19 核验）。
 */
class AmapPrivacyInitializer : SdkInitializer {
    override val name: String = "amap-privacy"

    override fun initialize() {
        // T2.6.1 接入高德 SDK 后替换为真实的四个隐私接口调用
        Log.i(TAG, "高德隐私接口占位调用（SDK 未接入，T2.6.1 生效）")
    }

    companion object {
        private const val TAG = "Shiguangdao.Init"
    }
}

/** SharedPreferences 实现（生产用） */
class PrefsPrivacyStore(context: Context) : PrivacyStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("privacy", Context.MODE_PRIVATE)

    override fun isAgreed(): Boolean = prefs.getBoolean(KEY_AGREED, false)

    override fun setAgreed() {
        prefs.edit().putBoolean(KEY_AGREED, true).apply()
    }

    companion object {
        private const val KEY_AGREED = "agreed"
    }
}