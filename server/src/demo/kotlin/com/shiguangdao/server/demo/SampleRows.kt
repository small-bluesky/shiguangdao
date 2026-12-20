package com.shiguangdao.server.demo

import com.shiguangdao.server.config.Paths
import java.io.File

/** 样本表一行（行号按 CSV 数据行从 0 数，表头与 # 注释行不计） */
data class SampleRow(val index: Int, val raw: String, val shortUrl: String, val userNote: String)

object SampleRows {
    /** 种子用的行：浏览器以访客身份读到全文的笔记（#2 维港、#3 香港一天路线、#5 香港 18 个机位、#16 西安隆记肉夹馍） */
    val SEED_ROWS = listOf(2, 3, 5, 16)

    /** 留给现场演示存链接的行（穷苦大学生香港两天一夜） */
    const val LIVE_ROW = 0

    /** 谁存的 */
    val SAVED_BY: Map<Int, String> = mapOf(2 to "gengeng", 3 to "gengeng", 5 to "yuhuai", 16 to "yuhuai")

    /** 落点限定的城市 */
    fun city(row: Int): String = if (row == 16) "西安" else "香港"

    /** 样本表留言为空时用的留言 */
    val WISH: Map<Int, String> = mapOf(3 to "喜欢citywalk，慢慢溜达吃点吃的")

    fun load(): Map<Int, SampleRow> {
        val f = File(Paths.repoRoot(), "eval/samples/xhs_clip_samples.csv")
        val lines = f.readLines(Charsets.UTF_8).filter { it.isNotBlank() && !it.startsWith("#") }
        val data = lines.drop(1) // 表头
        return data.mapIndexed { i, line ->
            val cols = parseCsvLine(line)
            i to SampleRow(i, cols[0], cols[1], cols.getOrElse(2) { "" })
        }.toMap()
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                q && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> q = !q
                !q && c == ',' -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}
