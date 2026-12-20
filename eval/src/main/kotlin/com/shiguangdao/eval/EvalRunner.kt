package com.shiguangdao.eval

/**
 * 评测入口骨架（T1.5.1）。
 * 四个 runner：识别（12.1）、意图（12.2）、排程（12.3）、记忆（12.4）。
 * 验收出口：模型或提示词变更 → 自动重跑识别测试集并产出对比报告。
 */
enum class EvalSuite { RECOGNITION, INTENT, SCHEDULING, MEMORY }

data class EvalReport(
    val suite: EvalSuite,
    val total: Int,
    val passed: Int,
    val metrics: Map<String, String>,
)

interface EvalRunner {
    val suite: EvalSuite
    fun run(): EvalReport
}

/** 文案禁用词扫描（§4.4-4：出现即失败） */
object BannedWords {
    val list = listOf("为你精选", "专属", "宝藏", "氛围感", "快来看看", "小岛为你")

    fun scan(text: String): List<String> = list.filter { text.contains(it) }
}