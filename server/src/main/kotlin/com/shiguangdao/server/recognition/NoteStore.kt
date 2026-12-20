package com.shiguangdao.server.recognition

import com.shiguangdao.server.config.Paths
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 笔记正文（浏览器以普通访客身份读到后写进 tools/xhs_cache/<短码>.json；仓库里不放别人的原文）。
 */
@Serializable
data class NoteBody(
    val shortCode: String,
    val shortUrl: String? = null,
    val row: Int? = null,
    val noteId: String? = null,
    val type: String? = null,
    val title: String? = null,
    val desc: String? = null,
    val tags: List<String> = emptyList(),
    val author: String? = null,
    val ipLocation: String? = null,
    val imageUrls: List<String> = emptyList(),
    val videoCover: String? = null,
    val fetchedAt: String? = null,
    val via: String? = null,
) {
    val hasText: Boolean get() = !title.isNullOrBlank() || !desc.isNullOrBlank()
}

/** 正文来源：按短链（或短码）取笔记正文，取不到返回 null */
fun interface NoteSource {
    fun get(shortUrlOrCode: String): NoteBody?

    companion object {
        /** 取短链最后一段作短码：http://xhslink.com/o/ABC → ABC */
        fun shortCode(shortUrlOrCode: String): String =
            shortUrlOrCode.trim().trimEnd('/').substringAfterLast('/').substringBefore('?')
    }
}

/** 只查缓存目录，不发任何小红书请求 */
class CacheNoteSource(private val dir: File = Paths.xhsCache()) : NoteSource {
    private val json = Json { ignoreUnknownKeys = true }

    override fun get(shortUrlOrCode: String): NoteBody? {
        val f = File(dir, "${NoteSource.shortCode(shortUrlOrCode)}.json")
        if (!f.isFile) return null
        return runCatching { json.decodeFromString(NoteBody.serializer(), f.readText(Charsets.UTF_8)) }
            .onFailure { System.err.println("[NoteCache] ${f.name} 解析失败：${it.message}") }
            .getOrNull()
    }
}
