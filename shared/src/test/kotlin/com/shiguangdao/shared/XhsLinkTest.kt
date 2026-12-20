package com.shiguangdao.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class XhsLinkTest {

    private val sample = "哈尔滨+吉林｜雾凇季吃喝玩乐 10 站 冰雪大世界、老昌春饼、雾凇岛… " +
        "http://xhslink.com/a/Xh9kQ2 复制后打开【小红书】查看笔记！"

    @Test
    fun `完整分享文字提取短链`() {
        assertEquals("http://xhslink.com/a/Xh9kQ2", XhsLink.extract(sample))
    }

    @Test
    fun `2025-07 起无 http 前缀的格式也能提取`() {
        val noProto = "青岛两日游 http 去掉的新格式 xhslink.com/m/AbCdEf12 复制后打开【小红书】查看笔记！"
        assertEquals("xhslink.com/m/AbCdEf12", XhsLink.extract(noProto))
    }

    @Test
    fun `xhslink-cn 域名也能提取`() {
        val cnDomain = "测试笔记 xhslink.cn/a/xyz123 复制后打开【小红书】查看笔记！"
        assertEquals("xhslink.cn/a/xyz123", XhsLink.extract(cnDomain))
    }

    @Test
    fun `没有小红书字样返回 null`() {
        val noBrand = "随便一句话 http://xhslink.com/a/Xh9kQ2 不是分享文字"
        assertNull(XhsLink.extract(noBrand))
    }

    @Test
    fun `普通文本返回 null`() {
        assertNull(XhsLink.extract("今天天气不错"))
    }

    @Test
    fun `其他平台链接返回 null`() {
        assertNull(XhsLink.extract("看看这个 https://www.baidu.com/s?wd=小红书 笑死"))
    }

    @Test
    fun `空字符串返回 null`() {
        assertNull(XhsLink.extract(""))
    }
}