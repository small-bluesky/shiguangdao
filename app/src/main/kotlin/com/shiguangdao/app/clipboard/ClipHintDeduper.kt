package com.shiguangdao.app.clipboard

/**
 * 剪贴板提示去重（T2.5.1）：本机只存文字哈希，同一段不重复提示（F1-A4）。
 * 不存原文、不上传（§4.3-3）。
 */
interface HintHashStore {
    fun contains(hash: String): Boolean
    fun add(hash: String)
}

/** 内存实现（单测用） */
class InMemoryHintHashStore : HintHashStore {
    private val set = mutableSetOf<String>()
    override fun contains(hash: String) = hash in set
    override fun add(hash: String) { set += hash }
}

/** 提示去重器：同一内容只提示一次 */
class ClipHintDeduper(private val store: HintHashStore) {

    /**
     * 这段剪贴板文字要不要弹提示条。
     * 首次见 → true 并记哈希；重复 → false。
     */
    fun shouldPrompt(text: String): Boolean {
        val hash = hashOf(text)
        if (store.contains(hash)) return false
        store.add(hash)
        return true
    }

    companion object {
        /** 与存储层共用同一算法（Prefs 实现写 SharedPreferences 的 StringSet） */
        fun hashOf(text: String): String =
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}