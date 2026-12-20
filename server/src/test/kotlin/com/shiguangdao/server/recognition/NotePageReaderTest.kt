package com.shiguangdao.server.recognition

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * T2.4.1 读页面编排用例（MockEngine）：短链 302 → 笔记页 → 解析；异常路径 partial。
 */
class NotePageReaderTest {

    private val notePageHtml =
        "<html><script>window.__INITIAL_STATE__={\"note\":{\"noteDetailMap\":{\"6b0f03e1000000002c0399ff\":{\"note\":{\"noteId\":\"6b0f03e1000000002c0399ff\",\"title\":\"香港两天一夜\",\"desc\":\"前言\",\"type\":\"normal\",\"time\":1796146145000,\"user\":{\"nickname\":\"作者\"},\"imageList\":[{\"urlDefault\":\"http://img/1\"}]}}}}}</script></html>"

    private fun mockReader(config: MockEngineConfig.() -> Unit): NotePageReader {
        val client = HttpClient(MockEngine) {
            followRedirects = false
            engine(config)
        }
        return NotePageReader(client)
    }

    @Test
    fun `短链 302 展开后读出笔记`() = runTest {
        val reader = mockReader {
            addHandler { request ->
                if (request.url.toString().contains("xhslink.com")) {
                    respond(
                        "",
                        HttpStatusCode.Found,
                        headersOf(
                            "Location",
                            "https://www.xiaohongshu.com/discovery/item/6b0f03e1000000002c0399ff?xsec_token=tok",
                        ),
                    )
                } else {
                    respond(notePageHtml, HttpStatusCode.OK)
                }
            }
        }
        val result = reader.read("https://xhslink.com/o/j42ObCSbc8")
        assertEquals("香港两天一夜", result.note.title)
        assertEquals("前言", result.note.desc)
        assertEquals("作者", result.note.author)
        assertTrue(!result.note.partial)
        assertTrue(result.ms >= 0)
    }

    @Test
    fun `短链无重定向返回 partial`() = runTest {
        val reader = mockReader {
            addHandler { respond("ok", HttpStatusCode.OK) }
        }
        val result = reader.read("https://xhslink.com/o/abc")
        assertTrue(result.note.partial)
    }

    @Test
    fun `笔记页非 200 返回 partial`() = runTest {
        val reader = mockReader {
            addHandler { request ->
                if (request.url.toString().contains("xhslink.com")) {
                    respond(
                        "",
                        HttpStatusCode.Found,
                        headersOf("Location", "https://www.xiaohongshu.com/discovery/item/6b0f03e1000000002c0399ff"),
                    )
                } else {
                    respond("forbidden", HttpStatusCode.Forbidden)
                }
            }
        }
        val result = reader.read("https://xhslink.com/o/abc")
        assertTrue(result.note.partial)
        assertEquals("6b0f03e1000000002c0399ff", result.note.noteId)
    }

    @Test
    fun `网络异常返回 partial 不抛出`() = runTest {
        val reader = mockReader {
            addHandler { error("模拟网络故障") }
        }
        val result = reader.read("https://xhslink.com/o/abc")
        assertTrue(result.note.partial)
    }
}