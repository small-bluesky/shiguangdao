package com.shiguangdao.server.mvp

import com.shiguangdao.server.llm.Qwen
import com.shiguangdao.server.llm.Qwen.s

/**
 * 文案口吻（12-20 用户定）：克制专业的亲切。先给结论或具体动作，带真实数字、地名、时间；
 * 句尾最多一个“啦/吧”；不解释、不啰嗦、不防御、不客套。
 * 大模型改写后用规则复查：命中禁用词或超长就让模型重写一次，仍不合格用规则模板句。
 */
object Copy {
    private val BANNED = listOf(
        "呢", "哦", "亲", "宝", "！", "!", "~", "～", "温馨提示", "为您", "您", "智能", "专属", "精心", "完美", "一站式",
        "仅供参考", "可能不够准确", "建议出行前", "抱歉", "不好意思", "如有需要", "根据你们的偏好", "以下是", "为你推荐",
        "希望", "祝你", "哈哈",
    )

    const val STYLE = """口吻：克制专业的亲切。先给结论或具体动作，带上真实的数字、地名、时间。
称呼用“你”或“你俩”。句尾最多一个“啦”或“吧”，不是每句都要。
不解释、不铺垫、不客套、不道歉、不说“仅供参考”。不用“呢、哦、亲、宝、为您、智能、专属、精心、完美、一站式”，不用感叹号和波浪号。"""

    fun violations(text: String, maxLen: Int): List<String> {
        val v = BANNED.filter { text.contains(it) }.toMutableList()
        if (text.length > maxLen) v += "超过 $maxLen 字"
        if (Regex("[啦吧]").findAll(text).count() > 1) v += "啦/吧 用了多次"
        return v
    }

    fun ok(text: String, maxLen: Int) = text.isNotBlank() && violations(text, maxLen).isEmpty()

    /**
     * 改写一句话：给事实和规则模板，大模型改写；不合格重写一次；还不合格用模板。
     * @param good 好例子 @param bad 坏例子
     */
    suspend fun rewrite(task: String, facts: String, template: String, maxLen: Int, good: String, bad: String): String {
        val schema = Qwen.obj("text" to Qwen.str(maxLen))
        val system = """你是情侣出行助手“小岛”。$task
$STYLE
只能用给出的事实，不加事实里没有的地名、数字、评价。不超过 $maxLen 字。
好例子：$good
坏例子：$bad"""
        var user = "事实：$facts\n参考句：$template"
        repeat(2) {
            val out = runCatching { Qwen.structured(system, user, "copy", schema, temperature = 0.4).s("text") }.getOrNull()?.trim()
            // 数字必须出自事实或参考句，防止照抄好例子里的数
            val known = Regex("""\d+(\.\d+)?""").findAll(facts + template).map { it.value }.toSet()
            val strayNums = out?.let { o -> Regex("""\d+(\.\d+)?""").findAll(o).map { it.value }.filter { it !in known }.toList() } ?: emptyList()
            if (out != null && ok(out, maxLen) && strayNums.isEmpty()) return out
            if (out != null) user += "\n上一版“$out”不合格：${(violations(out, maxLen) + strayNums.map { "事实里没有 $it" }).joinToString("、")}。重写。"
        }
        return template
    }
}
