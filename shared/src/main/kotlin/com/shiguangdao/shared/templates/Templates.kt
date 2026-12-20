package com.shiguangdao.shared.templates

/**
 * 文案模板框架（T1.4.5）：模板 + 数据拼装，数字/日期/地名出自数据库；
 * 禁用词扫描（§4.4-4：出现即失败），eval 的文案检查复用本表。
 */
object Templates {

    /** 禁用词表（PRD 2.3：不写放在哪都能用的话） */
    val BANNED_WORDS = listOf("为你精选", "专属", "宝藏", "氛围感", "快来看看", "小岛为你")

    /** 扫描文案，返回命中的禁用词（空列表 = 通过） */
    fun scanBanned(text: String): List<String> = BANNED_WORDS.filter { text.contains(it) }

    /** 模板变量替换："{who}想去的「{spot}」没排进" + mapOf("who" to "余淮", "spot" to "啤酒博物馆") */
    fun render(template: String, vars: Map<String, Any>): String {
        var out = template
        vars.forEach { (k, v) -> out = out.replace("{$k}", v.toString()) }
        return out
    }

    // ---- 常用模板（文字由模板拼，事实来自数据）----

    /** 没排进的原因（F4-R15），reason 文案由 SkipReason 对应模板生成 */
    const val SKIP_FAR = "{who}想去的「{spot}」没排进。在{direction}，放 D{day1} 赶不上{anchor}，放 D{day2} 要多绕 {minutes} 分钟车程。"

    /** 记忆播报（F5-R6） */
    const val MEMORY_RECORDED = "记下了：{text}。以后排行程按这个来。"

    /** 天气提醒（F3-R12） */
    const val WEATHER_HIT = "{city} {date} 预报{weather}。你们都存了「{spot}」，{hint}"
}