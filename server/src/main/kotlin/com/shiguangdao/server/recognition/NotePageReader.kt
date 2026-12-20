package com.shiguangdao.server.recognition

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess

/**
 * 读笔记页面（T2.4.1，技术文档 §4.3）：短链 302 展开 → 笔记页 HTML → 初始数据提取。
 *
 * 单篇解析：一次调用读一篇（用户触发），不做批量、不做定时抓取（技术文档 §1.3）。
 * 只存提取结果：正文与图片 URL 仅在请求内存里流转（送模型抽取），不落库不落盘。
 *
 * 2026-12-20 实测（N1 样本，22 条真机短链）：
 * - 短链 302 的 Location 直接携带 xsec_token 与 note_id，无需签名（x-s/x-t）与 cookie；
 * - https 直连 xhslink.com 在本机 TLS 握手失败，http 302 正常——统一降级 http 请求短链
 *   （生产环境若 https 可达可配置切回）。
 *
 * 读页面预算 3 秒（技术文档 §4.5），超时按读不到处理（partial）。
 */
class NotePageReader(
    private val http: HttpClient = defaultHttpClient(),
    /** 每次对外请求前调用（演示与种子数据走 [XhsGate]：记日志、限 26 次、间隔 3 秒）；抛异常即不发 */
    private val beforeRequest: suspend (String) -> Unit = {},
) {

    data class ReadResult(
        val note: NotePageParser.ParsedNote,
        val ms: Long, // 读页面耗时（记入 usage_log，T2.4.11 汇总）
    )

    suspend fun read(shortUrl: String): ReadResult {
        val start = System.currentTimeMillis()
        val note = runCatching { readInternal(shortUrl) }
            .getOrElse { e ->
                // 诊断日志（生产可降级为 log.debug；不计用户内容，只记异常类名与状态）
                System.err.println("[NotePageReader] 读取失败 $shortUrl: ${e::class.simpleName}: ${e.message}")
                NotePageParser.ParsedNote(noteId = "", title = null, desc = null, imageUrls = emptyList(), author = null, publishedOn = null, isVideo = false, partial = true)
            }
        return ReadResult(note = note, ms = System.currentTimeMillis() - start)
    }

    private suspend fun readInternal(shortUrl: String): NotePageParser.ParsedNote {
        // 短链统一 http（实测依据见类注释）
        val url = shortUrl.replace(Regex("^https://"), "http://")
        beforeRequest(url)
        val redirect = http.get(url) {}
        val location = redirect.headers[HttpHeaders.Location]
            ?: return partialOf(null)
        val noteId = NotePageParser.extractNoteId(location) ?: ""
        beforeRequest(location)
        val page = http.get(location) {
            header(HttpHeaders.UserAgent, UA)
        }
        if (!page.status.isSuccess()) return partialOf(noteId)
        return NotePageParser.parse(page.bodyAsText(), noteId)
    }

    private fun partialOf(noteId: String?) = NotePageParser.ParsedNote(
        noteId = noteId ?: "",
        title = null,
        desc = null,
        imageUrls = emptyList(),
        author = null,
        publishedOn = null,
        isVideo = false,
        partial = true,
    )

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        fun defaultHttpClient(): HttpClient = HttpClient(CIO) {
            install(HttpTimeout) {
                requestTimeoutMillis = 3000 // 读页面预算 3 秒（技术文档 §4.5）
                connectTimeoutMillis = 3000
            }
            expectSuccess = false
            followRedirects = false // 短链 302 手动处理（要拿 Location 里的 xsec_token）
        }
    }
}