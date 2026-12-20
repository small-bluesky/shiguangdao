package com.shiguangdao.app

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import com.shiguangdao.app.clipboard.ClipLifecycleObserver
import com.shiguangdao.app.clipboard.ClipboardObserver
import com.shiguangdao.app.clipboard.PrefsHintHashStore
import com.shiguangdao.app.privacy.AmapPrivacyInitializer
import com.shiguangdao.app.privacy.PrefsPrivacyStore
import com.shiguangdao.app.privacy.PrivacyGate

/**
 * 拾光岛 Application（T1.1.2 两阶段初始化 + T2.5.1 剪贴板接线）。
 *
 * 阶段一（本类 onCreate）：只读同意状态，不初始化任何 SDK。
 * 阶段二（PrivacyGate.initAll）：已同意才按序初始化；高德隐私接口必须最先。
 * 剪贴板：ON_START 读一次（两段式 + 哈希去重），命中时写入提示条状态。
 */
class ShiguangdaoApp : Application() {

    lateinit var privacyGate: PrivacyGate
        private set

    lateinit var clipboardObserver: ClipboardObserver
        private set

    override fun onCreate() {
        super.onCreate()
        privacyGate = PrivacyGate(
            store = PrefsPrivacyStore(this),
            initializers = listOf(
                // 高德隐私接口必须第一位（技术文档 §3.2：顺序错地图白屏）
                AmapPrivacyInitializer(),
                // 后续 SDK（推送、号码认证等）按接入顺序追加在此
            ),
        )
        clipboardObserver = ClipboardObserver(
            clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager,
            deduperStore = PrefsHintHashStore(this),
        )
        // ON_START 剪贴板观察（提示条状态由 UI 层从 currentHint 读取渲染）
        ClipLifecycleObserver(clipboardObserver) { link ->
            ClipLifecycleObserver.currentHint.set(link)
            Log.i(INIT_TAG, "剪贴板命中小红书短链，提示条更新")
        }.attach()
        // 已同意（老用户/重启）→ 冷启动即初始化；未同意 → 等用户在隐私协议页点同意
        val initialized = privacyGate.initAll()
        Log.i(INIT_TAG, "onCreate: privacyAgreed=${privacyGate.isAgreed()}, initialized=$initialized")
    }

    companion object {
        const val INIT_TAG = "Shiguangdao.Init"
    }
}