package com.shiguangdao.shared.rules

import com.shiguangdao.shared.BestTime
import com.shiguangdao.shared.SpotKind

/** 模型抽取出的单个地点（对应 extract.schema.json 的 places 项） */
data class ExtractedPlace(
    val name: String,
    val city: String? = null,
    val kind: SpotKind,
    val dish: String? = null,
    val how: String? = null,
    val bestTime: BestTime? = null,
    val evidence: String,
)

/**
 * 模型输出校验（T1.4.3，技术文档 4.1 第 4 步）：
 * evidence 必须是正文或 ocr_text 的子串，否则丢弃这个地点；
 * 摘要超 30 字截断；单篇地点数不超过 30。
 */
object ExtractValidator {

    const val MAX_PLACES = 30
    const val MAX_NAME = 30
    const val MAX_CITY = 20
    const val MAX_DISH = 40
    const val MAX_HOW = 30

    /**
     * @param sourceText 笔记正文文字（读笔记页面所得）
     * @param ocrText 图片文字（截图/图片识别所得），可为 null
     */
    fun validate(
        places: List<ExtractedPlace>,
        sourceText: String,
        ocrText: String? = null,
    ): List<ExtractedPlace> {
        val corpus = if (ocrText.isNullOrEmpty()) sourceText else sourceText + "\n" + ocrText
        return places.asSequence()
            .take(MAX_PLACES)
            .filter { it.evidence.isNotBlank() && corpus.contains(it.evidence) }
            .map { p ->
                p.copy(
                    name = p.name.take(MAX_NAME),
                    city = p.city?.take(MAX_CITY),
                    dish = p.dish?.take(MAX_DISH),
                    how = p.how?.take(MAX_HOW),
                )
            }
            .toList()
    }
}