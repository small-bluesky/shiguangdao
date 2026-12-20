package com.shiguangdao.app.clipboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T2.5.1 验收出口（去重逻辑部分）：
 * 同链接二次回前台不重复提示；不同链接各提示一次；哈希不暴露原文。
 */
class ClipHintDeduperTest {

    @Test
    fun `首次见到的内容提示`() {
        val d = ClipHintDeduper(InMemoryHintHashStore())
        assertTrue(d.shouldPrompt("http://xhslink.com/a/Xh9kQ2"))
    }

    @Test
    fun `同一链接第二次不重复提示`() {
        val d = ClipHintDeduper(InMemoryHintHashStore())
        d.shouldPrompt("http://xhslink.com/a/Xh9kQ2")
        assertFalse(d.shouldPrompt("http://xhslink.com/a/Xh9kQ2"))
    }

    @Test
    fun `不同链接各自提示`() {
        val d = ClipHintDeduper(InMemoryHintHashStore())
        assertTrue(d.shouldPrompt("http://xhslink.com/a/AAA"))
        assertTrue(d.shouldPrompt("http://xhslink.com/a/BBB"))
    }

    @Test
    fun `哈希是摘要不含原文`() {
        val text = "http://xhslink.com/a/Secret123"
        val h = ClipHintDeduper.hashOf(text)
        assertFalse(h.contains("Secret123"), "哈希不应包含明文")
        assertEquals(64, h.length, "SHA-256 十六进制应为 64 字符")
    }

    @Test
    fun `相同文本哈希稳定`() {
        assertEquals(ClipHintDeduper.hashOf("abc"), ClipHintDeduper.hashOf("abc"))
    }
}