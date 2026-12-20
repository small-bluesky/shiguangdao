package com.shiguangdao.server.recognition

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

/**
 * T2.4.1 笔记页解析用例：正常/视频/读不到/JS 字面量清洗/noteId 提取。
 * 构造 HTML 均按 2026-12-20 实测的页面结构（__INITIAL_STATE__ + noteDetailMap）。
 */
class NotePageParserTest {

    private fun pageHtml(stateJson: String) =
        "<html><head><script>window.__INITIAL_STATE__=$stateJson</script></head><body></body></html>"

    private fun stateJson(
        noteId: String = "6b0f03e1000000002c0399ff",
        title: String? = "穷苦大学生香港两天一夜小结",
        desc: String? = "前言：有问题可以发在plq",
        type: String = "normal",
        time: Long = 1796146145000L,
        nickname: String = "超级无敌暴龙呆猫",
        images: String = """[{"urlDefault":"http://img/1"},{"urlDefault":"http://img/2"},{"url":"http://img/3"}]""",
    ): String {
        val titleJson = title?.let { "\"$it\"" } ?: "null"
        val descJson = desc?.let { "\"$it\"" } ?: "null"
        return """{"note":{"noteDetailMap":{"$noteId":{"note":{"noteId":"$noteId","title":$titleJson,"desc":$descJson,"type":"$type","time":$time,"user":{"nickname":"$nickname"},"imageList":$images}}}}}"""
    }

    @Test
    fun `正常笔记解析出标题正文作者发布时间与图片`() {
        val html = pageHtml(stateJson())
        val note = NotePageParser.parse(html, "6b0f03e1000000002c0399ff")
        assertEquals("6b0f03e1000000002c0399ff", note.noteId)
        assertEquals("穷苦大学生香港两天一夜小结", note.title)
        assertEquals("前言：有问题可以发在plq", note.desc)
        assertEquals("超级无敌暴龙呆猫", note.author)
        assertEquals("2026-12-02", note.publishedOn) // 1796146145000 → Asia/Shanghai 日期
        assertEquals(3, note.imageUrls.size)
        assertEquals("http://img/1", note.imageUrls[0])
        assertTrue(!note.partial)
        assertTrue(!note.isVideo)
    }

    @Test
    fun `视频笔记只读标题和封面`() {
        val html = pageHtml(stateJson(type = "video"))
        val note = NotePageParser.parse(html, "6b0f03e1000000002c0399ff")
        assertEquals("穷苦大学生香港两天一夜小结", note.title)
        assertNull(note.desc, "视频笔记正文不送模型（技术文档 4.3）")
        assertEquals(1, note.imageUrls.size, "只保留封面（第一张图）")
        assertTrue(note.isVideo)
    }

    @Test
    fun `被删或风控页面返回 partial 且作者发布时间置空`() {
        val html = "<html><body>笔记不存在</body></html>"
        val note = NotePageParser.parse(html, "abc123")
        assertTrue(note.partial)
        assertNull(note.author)
        assertNull(note.publishedOn)
        assertNull(note.title)
        assertNull(note.desc)
    }

    @Test
    fun `初始数据含 new Set 与 undefined 字面量仍可解析`() {
        // 实测页面出现的 JS 表达式（2026-12-20）
        val state = """{"note":{"pendingNoteIds":new Set([]),"loading":undefined,"noteDetailMap":{"6b0f03e1000000002c0399ff":{"note":{"noteId":"6b0f03e1000000002c0399ff","title":"带JS字面量的笔记","desc":"正文","type":"normal","time":1796146145000,"user":{"nickname":"作者"},"imageList":[]}}}}}"""
        val note = NotePageParser.parse(pageHtml(state), "6b0f03e1000000002c0399ff")
        assertEquals("带JS字面量的笔记", note.title)
        assertEquals("正文", note.desc)
        assertTrue(!note.partial)
    }

    @Test
    fun `从 302 Location 提取笔记 ID`() {
        assertEquals(
            "6b0f03e1000000002c0399ff",
            NotePageParser.extractNoteId(
                "https://www.xiaohongshu.com/discovery/item/6b0f03e1000000002c0399ff?xsec_token=abc",
            ),
        )
        assertEquals(
            "6b0f03e1000000002c0399aa",
            NotePageParser.extractNoteId("https://www.xiaohongshu.com/explore/6b0f03e1000000002c0399aa"),
        )
        assertNull(NotePageParser.extractNoteId("https://www.xiaohongshu.com/other"))
    }

    @Test
    fun `noteId 提示不匹配时回退第一个笔记条目`() {
        val html = pageHtml(stateJson())
        val note = NotePageParser.parse(html, "000000000000000000000000dead")
        assertEquals("6b0f03e1000000002c0399ff", note.noteId, "回退取 noteDetailMap 第一项")
        assertEquals("穷苦大学生香港两天一夜小结", note.title)
    }

    @Test
    fun `标题与正文都为空视为读不到`() {
        val html = pageHtml(stateJson(title = null, desc = null))
        val note = NotePageParser.parse(html, "6b0f03e1000000002c0399ff")
        assertTrue(note.partial)
        assertNull(note.author)
        assertNull(note.publishedOn)
    }

    @Test
    fun `图片缺失 urlDefault 时回退 url 与 original`() {
        val images = """[{"url":"http://img/a"},{"original":"http://img/b"}]"""
        val note = NotePageParser.parse(pageHtml(stateJson(images = images)), "6b0f03e1000000002c0399ff")
        assertEquals(listOf("http://img/a", "http://img/b"), note.imageUrls)
    }
}