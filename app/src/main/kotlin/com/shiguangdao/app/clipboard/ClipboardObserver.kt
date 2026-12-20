package com.shiguangdao.app.clipboard

import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import com.shiguangdao.shared.XhsLink

/**
 * 剪贴板观察器（T2.5.1）：ON_START 读一次，两段式读取 + 短链识别 + 去重提示。
 *
 * 两段式（技术文档 §3.3）：
 * 1. getPrimaryClipDescription 看是否文本——Android 12 起这一步不弹系统提示
 * 2. 是文本才 getPrimaryClip 取内容——这一步会弹「已读取剪贴板」
 * 非小红书内容：丢弃、不上传、不存（F1-R5）。
 */
class ClipboardObserver(
    private val clipboard: ClipboardManager,
    deduperStore: HintHashStore,
) {
    /** 开关由「我的 › 设置」控制（F1-R4），App 层持有 */
    var enabled: Boolean = true

    private val deduper = ClipHintDeduper(deduperStore)

    /**
     * ON_START 时调用（由 App 的 ProcessLifecycleOwner 接线，技术文档 §3.3）。
     * @return 命中且首次出现时返回短链（弹提示条），其余返回 null
     */
    fun onForeground(): String? {
        if (!enabled) return null
        // 第一段：只看描述，不取内容（不弹提示）
        val description = clipboard.primaryClipDescription ?: return null
        val isText = description.hasMimeType("text/plain")
        if (!isText) return null
        // 第二段：取内容（Android 12 起弹系统提示）
        val clip = clipboard.primaryClip ?: return null
        val text = clip.getItemAt(0)?.coerceToText(null)?.toString() ?: return null
        // 短链识别（shared 正则）；非小红书返回 null，直接丢弃
        val link = XhsLink.extract(text) ?: return null
        // 本机只存哈希去重；原文不存
        return if (deduper.shouldPrompt(link)) link else null
    }

    companion object {
        /** SharedPreferences 实现（生产用）：只存哈希 StringSet */
        class PrefsHintHashStore(context: Context) : HintHashStore {
            private val prefs: SharedPreferences =
                context.getSharedPreferences("clip_hints", Context.MODE_PRIVATE)

            override fun contains(hash: String): Boolean = hints().contains(hash)

            override fun add(hash: String) {
                prefs.edit().putStringSet(KEY, hints() + hash).apply()
            }

            private fun hints(): Set<String> = prefs.getStringSet(KEY, emptySet()) ?: emptySet()

            private companion object {
                const val KEY = "seen_hashes"
            }
        }
    }
}