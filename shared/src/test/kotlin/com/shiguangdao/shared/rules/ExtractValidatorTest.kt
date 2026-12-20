package com.shiguangdao.shared.rules

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.SpotKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExtractValidatorTest {

    private val body = "哈尔滨+吉林｜雾凇季吃喝玩乐 10 站。先去冰雪大世界，主塔正面16:30亮灯后拍。" +
        "老昌春饼的春饼、熏肉、酸辣汤必点，饭点排队翻台快。"

    private fun place(
        name: String,
        evidence: String,
        kind: SpotKind = SpotKind.SCENIC,
        how: String? = null,
        dish: String? = null,
    ) = ExtractedPlace(name = name, kind = kind, dish = dish, how = how, evidence = evidence)

    @Test
    fun `evidence 在正文中保留`() {
        val out = ExtractValidator.validate(
            listOf(place("冰雪大世界", "主塔正面16:30亮灯后拍")),
            body,
        )
        assertEquals(1, out.size)
        assertEquals("冰雪大世界", out[0].name)
    }

    @Test
    fun `evidence 不在正文中丢弃`() {
        val out = ExtractValidator.validate(
            listOf(
                place("冰雪大世界", "主塔正面16:30亮灯后拍"),
                place("编造的地点", "原文里根本没有这句话"),
            ),
            body,
        )
        assertEquals(1, out.size)
        assertEquals("冰雪大世界", out[0].name)
    }

    @Test
    fun `evidence 在 ocr_text 中也算依据`() {
        val out = ExtractValidator.validate(
            listOf(place("雾凇岛", "雾凇岛清晨的雾气最重")),
            body,
            ocrText = "图片里的文字：雾凇岛清晨的雾气最重",
        )
        assertEquals(1, out.size)
    }

    @Test
    fun `evidence 为空白丢弃`() {
        val out = ExtractValidator.validate(listOf(place("某地", "")), body)
        assertTrue(out.isEmpty())
    }

    @Test
    fun `how 超 30 字截断`() {
        val longHow = "a".repeat(50)
        val out = ExtractValidator.validate(
            listOf(place("冰雪大世界", "主塔正面16:30亮灯后拍", how = longHow)),
            body,
        )
        assertEquals(30, out[0].how!!.length)
    }

    @Test
    fun `dish 超 40 字截断`() {
        val longDish = "菜".repeat(60)
        val out = ExtractValidator.validate(
            listOf(place("老昌春饼", "春饼、熏肉、酸辣汤必点", kind = SpotKind.FOOD, dish = longDish)),
            body,
        )
        assertEquals(40, out[0].dish!!.length)
    }

    @Test
    fun `单篇地点数不超过 30`() {
        val many = (1..50).map { place("地点$it", "主塔正面16:30亮灯后拍") }
        val out = ExtractValidator.validate(many, body)
        assertEquals(30, out.size)
    }

    @Test
    fun `best_time 原样保留`() {
        val out = ExtractValidator.validate(
            listOf(
                place("冰雪大世界", "主塔正面16:30亮灯后拍")
                    .copy(bestTime = BestTime(months = listOf(12, 1, 2), daypart = "傍晚", weather = "雪")),
            ),
            body,
        )
        assertEquals(listOf(12, 1, 2), out[0].bestTime!!.months)
        assertEquals("傍晚", out[0].bestTime!!.daypart)
    }
}