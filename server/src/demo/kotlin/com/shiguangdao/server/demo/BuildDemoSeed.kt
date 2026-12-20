package com.shiguangdao.server.demo

import com.shiguangdao.server.amap.AmapPoi
import com.shiguangdao.server.config.Paths
import com.shiguangdao.server.mvp.MemoryExtractor
import com.shiguangdao.server.mvp.MvpService
import com.shiguangdao.server.mvp.SpotRow
import com.shiguangdao.server.recognition.CacheNoteSource
import com.shiguangdao.server.recognition.ExtractedPlace
import com.shiguangdao.server.recognition.NoteImages
import com.shiguangdao.server.recognition.PlacePipeline
import com.shiguangdao.shared.Pace
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.postgresql.ds.PGSimpleDataSource
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.system.exitProcess

private fun AmapPoi.seed() = SeedPoi(id, name, lng, lat, cityAdcode, city)

/**
 * 种子构建：3 篇香港笔记 → tools/xhs_cache 里浏览器读到的正文 + 当场下载的配图 + 分享文字 + 留言
 * → 大模型抽地点（文字 + 看图）→ 高德落点 → 12-13 香港一天用 solver + 高德矩阵排 → seed.json。
 */
fun main(): Unit = runBlocking {
    val rows = SampleRows.load()
    val cache = CacheNoteSource()
    val sources = mutableListOf<SeedSource>()
    val memories = mutableListOf<SeedMemory>()
    // 已经抽过并落了点的行直接沿用，不再花大模型和高德配额
    val prev = Paths.seedFile().takeIf { it.isFile }?.let { Json { ignoreUnknownKeys = true }.decodeFromString(Seed.serializer(), it.readText(Charsets.UTF_8)) }
    SampleRows.SEED_ROWS.forEachIndexed { i, r ->
        val kept = prev?.sources?.firstOrNull { it.row == r && it.places.isNotEmpty() }
        if (kept != null) {
            // 抽取结果沿用；落点按缓存重新筛城市（提示接口的 citylimit 对“香港”不总生效）
            val city = SampleRows.city(r)
            val places = kept.places.mapNotNull { sp ->
                val ep = ExtractedPlace(sp.name, city, sp.kind, sp.dish, sp.how, sp.bestTime, sp.status == "confirmed")
                runCatching { PlacePipeline.locate(ep, city) }.getOrNull()
                    ?.let { lp -> sp.copy(status = lp.status, poi = lp.poi.seed(), candidates = lp.candidates.map { it.seed() }) }
            }.distinctBy { it.poi.id }
            sources += kept.copy(places = places)
            memories += prev.memories.filter { it.sourceRow == r }
            println("#$r 沿用：${kept.title}（${places.size} 个地点）")
            return@forEachIndexed
        }
        val row = rows.getValue(r)
        val note = cache.get(row.shortUrl)
        if (note == null || !note.hasText) {
            System.err.println("#$r 缓存里没有正文（${Paths.xhsCache()}），不进种子")
            return@forEachIndexed
        }
        val wish = row.userNote.ifBlank { SampleRows.WISH[r] ?: "" }
        val images = NoteImages.local(note.shortCode)
        val input = PlacePipeline.extractionInput(note, row.raw, wish)
        val places = PlacePipeline.extract(input, images)
            .mapNotNull { p -> runCatching { PlacePipeline.locate(p, SampleRows.city(r)) }.onFailure { System.err.println("  落点失败 ${p.name}: ${it.message}") }.getOrNull() }
            .distinctBy { it.poi.id }
        val savedAt = OffsetDateTime.of(2026, 12, 1 + i * 3, 21, 30, 0, 0, ZoneOffset.ofHours(8)).toString()
        println("#$r ${note.title} 图${images.size} → " + places.joinToString { "${it.place.name}(${it.place.kind},${it.status})" })
        sources += SeedSource(
            row = r, shortUrl = row.shortUrl, title = note.title, author = note.author, wish = wish.ifBlank { null },
            savedBy = SampleRows.SAVED_BY.getValue(r), savedAt = savedAt, imageCount = images.size,
            places = places.map { p ->
                SeedPlace(p.place.name, p.place.kind, p.place.dish, p.place.how, p.place.bestTime, p.status, p.poi.seed(), p.candidates.map { it.seed() })
            },
        )
        if (wish.isNotBlank()) {
            MemoryExtractor.extract("存笔记时写的留言，笔记：${note.title}", wish).forEach { d ->
                memories += SeedMemory(if (d.scope == "both") "both" else SampleRows.SAVED_BY.getValue(r), d.kind.name, null, d.text, r, savedAt)
                println("   留言记忆：${d.kind} ${d.text}")
            }
        }
    }
    if (sources.isEmpty()) { System.err.println("没有可用正文，种子没生成"); exitProcess(3) }

    // 12-13 香港一天（已回来、未存档）：#3 路线里的前 6 个确认点，真实 solver + 高德矩阵，9 点出门
    val route = sources.firstOrNull { it.row == 3 }?.places?.filter { it.status == "confirmed" }?.take(6) ?: emptyList()
    val spotRows = route.mapIndexed { i, p ->
        // 那天是照着这篇路线从早走到晚，复原时不套“上午”这类时段
        SpotRow((i + 1).toLong(), p.poi.cityAdcode, p.name, p.kind, p.dish, p.how, null, p.poi.lng, p.poi.lat, p.status,
            false, setOf(1L), "", null)
    }
    val trips = if (spotRows.isEmpty()) emptyList() else {
        val legs = com.shiguangdao.server.amap.Amap.matrix(spotRows.map { com.shiguangdao.server.amap.Amap.Pt(it.id, it.lng, it.lat) })
        println("12-13 路程矩阵：" + legs.entries.joinToString { (o, m) -> "$o→" + m.entries.joinToString("/") { "${it.key}:${it.value.meters}m${it.value.seconds}s${it.value.mode}" } })
        val solved = MvpService(PGSimpleDataSource()).solve(null, spotRows, emptyList(), LocalDate.of(2026, 12, 13), 1, Pace.NORMAL)
        val idToPoi = spotRows.associate { it.id to route[(it.id - 1).toInt()].poi.id }
        val trip = SeedTrip(
            cityAdcode = route.first().poi.cityAdcode, startDate = "2026-12-13", days = 1, pace = "NORMAL", status = "done",
            createdBy = "gengeng",
            stops = solved.result.stops.map { SeedStop(it.day, it.seq, idToPoi.getValue(it.spotId), it.arrive, it.leave, it.mode, it.stepsEst) },
            skips = solved.result.skipped.map { SeedSkip(idToPoi.getValue(it.first), it.second.name) },
        )
        println("12-13 香港：" + trip.stops.joinToString { "${it.arrive} ${route.first { p -> p.poi.id == it.poiId }.name}" } +
            "；共 ${trip.stops.sumOf { it.steps }} 步；跳过 ${trip.skips}")
        listOf(trip)
    }

    val seed = Seed(OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0).toString(), sources, memories, trips)
    val out = Paths.seedFile()
    out.parentFile.mkdirs()
    out.writeText(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(Seed.serializer(), seed), Charsets.UTF_8)
    println("写入 ${out.path}：${sources.size} 篇，${sources.sumOf { it.places.size }} 个地点，${memories.size} 条留言记忆")
    exitProcess(0)
}
