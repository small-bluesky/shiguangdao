package com.shiguangdao.server.recognition

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 笔记页解析器（T2.4.1，技术文档 §4.3）。
 *
 * 从笔记页 HTML 的 `window.__INITIAL_STATE__` 初始数据里提取：
 * 标题、正文、图片列表、作者、发布时间。只存提取结果，不存正文原文、不存图片文件。
 *
 * 2026-12-20 实测（N1 样本 j42ObCSbc8）：
 * - 初始数据为未转义原始 JSON，但含 JS 表达式 `new Set([])` 与字面量 `undefined`，需清洗后解析；
 * - 笔记对象位于 note.noteDetailMap[noteId].note，字段 title/desc/type/user.nickname/time(毫秒)/imageList。
 */
object NotePageParser {

    /** 解析结果（partial=true 时作者/发布时间置空，正文尽力而为） */
    data class ParsedNote(
        val noteId: String,
        val title: String?,
        val desc: String?,
        val imageUrls: List<String>,
        val author: String?,
        val publishedOn: String?, // yyyy-MM-dd
        val isVideo: Boolean,
        val partial: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** 从 302 Location 提取笔记 ID（/discovery/item/{id} 或 /explore/{id}） */
    fun extractNoteId(location: String): String? =
        Regex("""/(?:discovery/item|explore)/([0-9a-f]{16,32})""").find(location)?.groupValues?.get(1)

    /** 解析笔记页 HTML；读不到（被删/风控/格式变化）返回 partial=true */
    fun parse(html: String, noteIdHint: String? = null): ParsedNote {
        val raw = Regex("""window\.__INITIAL_STATE__=(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1)
            if (raw == null) return partial(noteIdHint ?: "")
        val note = try {
            val root = json.parseToJsonElement(cleanJsLiterals(raw)).jsonObject
            val detailMap = root["note"]?.jsonObjectOrNull()?.get("noteDetailMap")?.jsonObjectOrNull()
                ?: return partial(noteIdHint ?: "")
            val entry = detailMap[noteIdHint ?: ""]?.jsonObjectOrNull()
                ?: detailMap.values.firstOrNull()?.jsonObjectOrNull()
                ?: return partial(noteIdHint ?: "")
            entry["note"]?.jsonObjectOrNull() ?: return partial(noteIdHint ?: "")
        } catch (_: Exception) {
            return partial(noteIdHint ?: "")
        }

        val noteId = note["noteId"]?.jsonPrimitiveOrNull()?.content ?: noteIdHint ?: ""
        val title = note["title"]?.jsonPrimitiveOrNull()?.content?.takeIf { it.isNotBlank() }
        val desc = note["desc"]?.jsonPrimitiveOrNull()?.content?.takeIf { it.isNotBlank() }
        val type = note["type"]?.jsonPrimitiveOrNull()?.content ?: "normal"
        val isVideo = type == "video"
        val author = note["user"]?.jsonObjectOrNull()?.get("nickname")?.jsonPrimitiveOrNull()?.content
        val publishedOn = note["time"]?.jsonPrimitiveOrNull()?.content?.toLongOrNull()
            ?.let { LocalDate.ofInstant(Instant.ofEpochMilli(it), ZoneId.of("Asia/Shanghai")).toString() }
        val imageUrls = extractImageUrls(note)

        // 视频笔记：v1 只读标题和封面文字（技术文档 §4.3），封面=第一张图，正文不送模型
        val effectiveDesc = if (isVideo) null else desc
        val effectiveImages = if (isVideo) imageUrls.take(1) else imageUrls

        // 标题与正文都读不到 → 视为读不到（partial）
        val readable = title != null || effectiveDesc != null
        return ParsedNote(
            noteId = noteId,
            title = title,
            desc = effectiveDesc,
            imageUrls = effectiveImages,
            author = if (readable) author else null,
            publishedOn = if (readable) publishedOn else null,
            isVideo = isVideo,
            partial = !readable,
        )
    }

    /** 清洗初始数据里的 JS 字面量（实测 2026-12-20：new Set([]) 与 undefined 会出现） */
    private fun cleanJsLiterals(raw: String): String = raw
        .replace(Regex("""new Set\(\[[^\]]*\]\)"""), "[]")
        .replace(":undefined", ":null")

    private fun extractImageUrls(note: Map<String, JsonElement>): List<String> {
        val array = note["imageList"]?.jsonArrayOrNull() ?: return emptyList()
        return array.mapNotNull { img ->
            val obj = (img as? JsonElement)?.jsonObjectOrNull() ?: return@mapNotNull null
            obj["urlDefault"]?.jsonPrimitiveOrNull()?.content?.takeIf { it.isNotBlank() }
                ?: obj["url"]?.jsonPrimitiveOrNull()?.content?.takeIf { it.isNotBlank() }
                ?: obj["original"]?.jsonPrimitiveOrNull()?.content?.takeIf { it.isNotBlank() }
        }
    }

    private fun partial(noteId: String) = ParsedNote(
        noteId = noteId,
        title = null,
        desc = null,
        imageUrls = emptyList(),
        author = null,
        publishedOn = null,
        isVideo = false,
        partial = true,
    )

    // ---- JsonElement 宽松取值辅助（页面结构可能变化，全部容错） ----

    private fun JsonElement.jsonObjectOrNull(): Map<String, JsonElement>? =
        try { jsonObject } catch (_: Exception) { null }

    private fun JsonElement.jsonArrayOrNull(): List<JsonElement>? =
        try { jsonArray } catch (_: Exception) { null }

    private fun JsonElement.jsonPrimitiveOrNull(): kotlinx.serialization.json.JsonPrimitive? =
        try { jsonPrimitive.takeIf { it !is kotlinx.serialization.json.JsonNull } } catch (_: Exception) { null }
}