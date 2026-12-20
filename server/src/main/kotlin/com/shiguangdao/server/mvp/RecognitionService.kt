package com.shiguangdao.server.mvp

import com.shiguangdao.server.amap.AmapPoi
import com.shiguangdao.server.http.ApiException
import com.shiguangdao.server.http.notFound
import com.shiguangdao.server.recognition.CacheNoteSource
import com.shiguangdao.server.recognition.LocatedPlace
import com.shiguangdao.server.recognition.NoteImages
import com.shiguangdao.server.recognition.NoteSource
import com.shiguangdao.server.recognition.PlacePipeline
import com.shiguangdao.shared.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 识别（链接与截图同一条路）：笔记正文（缓存）+ 配图 + 分享文字 + 留言 → 大模型抽地点 → 高德落点 → 打 tag。
 * 识别任务只在内存里（演示服务每次启动重新种）。
 */
class RecognitionService(private val mvp: MvpService, private val notes: NoteSource = CacheNoteSource()) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seq = AtomicLong(1000)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val json = Json { encodeDefaults = true }

    class Job(val id: Long, val uid: Long, val req: RecognitionSubmit) {
        @Volatile var status = "pending"
        @Volatile var partial = false
        @Volatile var title: String? = null
        @Volatile var author: String? = null
        @Volatile var places: List<LocatedPlace> = emptyList()
        @Volatile var tags: List<String> = emptyList()
    }

    fun submit(uid: Long, req: RecognitionSubmit): RecognitionAccepted {
        if (req.kind == "link" && req.shortUrl.isNullOrBlank() && req.shareText.isNullOrBlank())
            throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "没收到链接")
        if (req.kind == "screenshot" && req.images.isEmpty())
            throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "没收到截图")
        mvp.me(uid)
        val job = Job(seq.incrementAndGet(), uid, req)
        jobs[job.id] = job
        scope.launch {
            runCatching { run(job) }.onFailure {
                System.err.println("[Recognition ${job.id}] 失败：${it.message}")
                job.status = "failed"
            }
        }
        return RecognitionAccepted(job.id)
    }

    private suspend fun run(job: Job) {
        val req = job.req
        val shortUrl = req.shortUrl ?: req.shareText?.let { Regex("""https?://\S+""").find(it)?.value }
        val note = if (req.kind == "link" && shortUrl != null) notes.get(shortUrl) else null
        val images = when {
            req.kind == "screenshot" -> req.images.take(4)
            note != null -> NoteImages.local(note.shortCode)
            else -> emptyList()
        }
        val input = PlacePipeline.extractionInput(note, req.shareText, req.wish)
        val extracted = PlacePipeline.extract(input.ifBlank { "（只有截图）" }, images)
        val located = extracted.mapNotNull { runCatching { PlacePipeline.locate(it, null) }.getOrNull() }
            .distinctBy { it.poi.id }
        located.forEach { Cities.put(it.poi.cityAdcode, it.poi.city) }
        job.title = note?.title ?: req.shareText?.let { PlacePipeline.shareText(it).lineSequence().firstOrNull()?.take(60) }
        job.author = note?.author
        job.partial = req.kind == "link" && (note == null || !note.hasText)
        job.places = located
        job.tags = mvp.sql.tx { c -> val me = mvp.me(job.uid); located.map { tagOf(c, me, it) } }
        job.status = "done"
    }

    private fun tagOf(c: Connection, me: Me, p: LocatedPlace): String {
        val wants = c.query("""select w.user_id from spot s join spot_want w on w.spot_id = s.id
            where s.space_id = ? and (s.amap_poi_id = ? or (s.name = ? and s.city_adcode = ?))""",
            me.spaceId, p.poi.id, p.place.name.take(30), p.poi.cityAdcode) { it.getLong(1) }.toSet()
        return when {
            wants.isEmpty() -> "new"
            me.userId in wants && me.partnerId in wants -> "both"
            me.userId in wants -> "mine"
            else -> "partner"
        }
    }

    fun result(uid: Long, id: Long): RecognitionResult {
        val job = jobs[id]?.takeIf { it.uid == uid || mvp.me(uid).partnerId == it.uid } ?: throw notFound("没有这条识别")
        val places = job.places.mapIndexed { i, p ->
            RecognitionPlace(p.place.name, p.poi.city, p.place.kind, p.place.dish, p.place.how, p.place.bestTime, p.status,
                p.candidates.map { "${it.name}" }, job.tags.getOrElse(i) { "new" })
        }
        return RecognitionResult(job.status, job.partial, job.title, job.author, null, places,
            job.places.map { it.poi.city }.distinct())
    }

    suspend fun save(uid: Long, id: Long, req: RecognitionSave): RecognitionSaved {
        val job = jobs[id]?.takeIf { it.uid == uid } ?: throw notFound("没有这条识别")
        if (job.status != "done") throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "还在识别，稍等一下")
        val me = mvp.me(uid)
        val wish = req.wish ?: job.req.wish
        val drafts = if (!wish.isNullOrBlank()) mvp.extractMemories("存笔记时写的留言，笔记：${job.title ?: ""}", wish) else emptyList()
        return mvp.sql.tx { c ->
            val sourceId = c.insertId("""insert into source (space_id, kind, short_url, title, wish, author, created_by)
                values (?, ?, ?, ?, ?, ?, ?)""", me.spaceId, job.req.kind, job.req.shortUrl?.take(500), job.title?.take(200),
                wish?.take(200), job.author?.take(60), uid)
            val ids = req.selected.mapNotNull { sel ->
                val p = job.places.getOrNull(sel.placeIndex) ?: return@mapNotNull null
                val chosen = sel.candidateIndex?.let { p.candidates.getOrNull(it) }
                val placed = if (chosen != null) LocatedPlace(p.place.copy(name = chosen.name.take(30), specific = true), chosen, "confirmed", emptyList()) else p
                upsertSpot(c, me.spaceId, uid, placed, sourceId)
            }
            val memId = drafts.firstOrNull()?.let { d ->
                mvp.addMemory(c, me.spaceId, d.scope, uid, d.kind, null, d.text, "link_note", "source:$sourceId")
            }
            RecognitionSaved(ids, memId)
        }
    }

    /** 同一 POI 已有就只加“想去”（对方已想去即成 both），没有就新建 */
    fun upsertSpot(c: Connection, spaceId: Long, uid: Long, p: LocatedPlace, sourceId: Long?): Long {
        val existing = c.query("select id from spot where space_id = ? and amap_poi_id = ?", spaceId, p.poi.id) { it.getLong(1) }.firstOrNull()
        val id = existing ?: c.insertId("""insert into spot (space_id, city_adcode, name, kind, dish, how, best_time, amap_poi_id,
                poi_lng, poi_lat, lng, lat, status, candidates, source_id)
                values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)""",
            spaceId, p.poi.cityAdcode, p.place.name.take(30), p.place.kind, p.place.dish?.take(40), p.place.how?.take(30),
            p.place.bestTime?.let { json.encodeToString(BestTime.serializer(), it) }, p.poi.id.take(32),
            p.poi.lng, p.poi.lat, p.poi.lng, p.poi.lat, p.status,
            if (p.candidates.isEmpty()) null else json.encodeToString(ListSerializer(String.serializer()), p.candidates.map { it.name }),
            sourceId)
        c.exec("insert into spot_want (spot_id, user_id) values (?, ?) on conflict do nothing", id, uid)
        Cities.put(p.poi.cityAdcode, p.poi.city)
        return id
    }

    @Suppress("unused")
    private fun now() = OffsetDateTime.now(ZoneId.of("Asia/Shanghai"))
    @Suppress("unused")
    private fun poiName(p: AmapPoi) = p.name
}
