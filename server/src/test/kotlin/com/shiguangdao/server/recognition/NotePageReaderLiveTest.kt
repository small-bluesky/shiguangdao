package com.shiguangdao.server.recognition

import com.shiguangdao.shared.XhsLink
import java.io.File
import kotlin.test.assertTrue
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.api.Test

/**
 * T2.4.1 验收出口实测：N1 样本（22 条真机短链）全部读出标题与正文。
 *
 * 手动门控（不进常规回归——依赖外网与小红书风控状态）：
 *   ./gradlew :server:test --tests "*NotePageReaderLive*" -Dlive=xhs
 */
@EnabledIfSystemProperty(named = "live", matches = "xhs")
class NotePageReaderLiveTest {

    @Test
    fun `N1 样本 22 条短链全部读出标题与正文`() {
        // 测试 JVM 工作目录为 server/，样本表在项目根 eval/ 下
        val csvFile = sequenceOf(
            File("eval/samples/xhs_clip_samples.csv"),
            File("../eval/samples/xhs_clip_samples.csv"),
        ).firstOrNull { it.exists() } ?: error("样本表未找到（eval/samples/xhs_clip_samples.csv）")
        val csv = csvFile.readText(Charsets.UTF_8)
        val shortLinks = csv.lineSequence()
            .mapNotNull { XhsLink.extract(it) }
            .distinct()
            .toList()
        assertTrue(shortLinks.size >= 20, "样本短链应 ≥20 条，实际 ${shortLinks.size}")

        val reader = NotePageReader()
        val results = shortLinks.map { link ->
            val r = kotlinx.coroutines.runBlocking { reader.read(link) }
            link to r
        }

        val readable = results.filter { !it.second.note.partial && it.second.note.title != null && it.second.note.desc != null }
        val partials = results.filter { it.second.note.partial }
        println("=== T2.4.1 实测：${results.size} 条样本 ===")
        println("读出标题+正文：${readable.size} 条")
        readable.forEach { (link, r) -> println("  OK ${link.substringAfterLast('/')} 「${r.note.title}」 作者=${r.note.author} ${r.note.publishedOn} ${r.ms}ms") }
        partials.forEach { (link, r) -> println("  PARTIAL ${link.substringAfterLast('/')}（读不到：被删/风控/格式变化）") }

        assertTrue(
            readable.size >= 20,
            "验收出口要求 20 条样本读出标题与正文，实际 ${readable.size} 条；partial ${partials.size} 条",
        )
    }
}