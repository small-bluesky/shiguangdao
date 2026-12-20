package com.shiguangdao.server.demo

import com.shiguangdao.server.config.Paths
import com.shiguangdao.server.http.installErrorMapping
import com.shiguangdao.server.mvp.Cities
import com.shiguangdao.server.mvp.MvpService
import com.shiguangdao.server.mvp.RecognitionService
import com.shiguangdao.server.mvp.exec
import com.shiguangdao.server.mvp.insertId
import com.shiguangdao.server.mvp.mvpRoutes
import com.shiguangdao.server.mvp.query
import com.shiguangdao.shared.BestTime
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.sql.Connection
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import javax.sql.DataSource

private const val TOOLS = "D:/LTH/shiguangdaoMVP/tools"

/** 覆盖写一行服务状态（时间、状态、启动命令） */
fun writeStatus(state: String) {
    val f = File("$TOOLS/_dl/server_status.md")
    f.parentFile.mkdirs()
    val cmd = "cd D:\\LTH\\sgd-wt-server && set JAVA_HOME=D:\\LTH\\shiguangdaoMVP\\tools\\jdk-21.0.13.1+2 && gradlew :server:runDemo -Dsgd.keysFile=D:/LTH/shiguangdaoMVP/local.properties"
    // 第一行是运行状态，下面是自测记录，只换第一行
    val rest = if (f.isFile) f.readLines(Charsets.UTF_8).drop(1) else emptyList()
    f.writeText((listOf("${LocalDateTime.now().withNano(0)} | $state | $cmd") + rest).joinToString("\n") + "\n", Charsets.UTF_8)
}

/**
 * 演示服务：内嵌 PG（数据目录在 tools/pg-demo，每次启动清空）→ schema.sql → seed.json → 0.0.0.0:8080。
 */
fun main() {
    writeStatus("启动中")
    // 上次没正常退出会留下旧数据目录，initdb 会拒绝；旧目录挪进回收站
    File("$TOOLS/pg-demo").takeIf { it.isDirectory && !it.list().isNullOrEmpty() }?.let {
        check(java.awt.Desktop.getDesktop().moveToTrash(it)) { "旧的 pg-demo 挪不进回收站：$it" }
    }
    val pg = EmbeddedPostgres.builder()
        .setDataDirectory(File("$TOOLS/pg-demo"))
        .setCleanDataDirectory(true)
        .setOverrideWorkingDirectory(File("$TOOLS/pg-bin"))
        .setPort(System.getProperty("sgd.pgPort")?.toIntOrNull() ?: 54329)
        .setServerConfig("fsync", "off")
        .start()
    val ds = pg.postgresDatabase
    val schema = Thread.currentThread().contextClassLoader.getResource("db/schema.sql")!!.readText(Charsets.UTF_8)
    ds.connection.use { c -> c.createStatement().use { it.execute(schema) } }
    val seedFile = Paths.seedFile()
    val seed = Json { ignoreUnknownKeys = true }.decodeFromString(Seed.serializer(), seedFile.readText(Charsets.UTF_8))
    val counts = loadSeed(ds, seed)
    println("种子已载入：$counts")

    val today = System.getProperty("sgd.today")?.let { LocalDate.parse(it) }
    val mvp = MvpService(ds) { today ?: LocalDate.now() }
    val rec = RecognitionService(mvp)
    val port = System.getProperty("sgd.port")?.toIntOrNull() ?: 8080
    File("$TOOLS/_dl/server.pid").writeText(ProcessHandle.current().pid().toString())
    Runtime.getRuntime().addShutdownHook(Thread { writeStatus("已停止"); runCatching { pg.close() } })
    embeddedServer(Netty, port = port, host = "0.0.0.0") {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }) }
        installErrorMapping()
        routing { get("/health") { call.respondText("""{"status":"ok","service":"shiguangdao-demo"}""") } }
        mvpRoutes(mvp, rec)
    }.also {
        it.start(wait = false)
        writeStatus("运行中 0.0.0.0:$port（PID ${ProcessHandle.current().pid()}，种子 $counts）")
        println("演示服务已启动：0.0.0.0:$port")
    }
    Thread.currentThread().join()
}

/** 种用户、空间、成员，再载入 seed.json；返回计数 */
fun loadSeed(ds: DataSource, seed: Seed): String = ds.connection.use { c ->
    c.autoCommit = false
    val json = Json { encodeDefaults = true }
    val uid = mapOf(
        "gengeng" to c.insertId("""insert into "user" (phone_hash, nickname, avatar, home_adcode) values ('demo-gengeng', '耿耿', 'light', 310000)"""),
        "yuhuai" to c.insertId("""insert into "user" (phone_hash, nickname, avatar, home_adcode) values ('demo-yuhuai', '余淮', 'dark', 310000)"""),
    )
    val space = c.insertId("insert into space default values")
    c.exec("insert into member (space_id, user_id, display_name) values (?, ?, '耿耿'), (?, ?, '余淮')", space, uid["gengeng"], space, uid["yuhuai"])
    val spotByPoi = mutableMapOf<String, Long>()
    val sourceIdByRow = mutableMapOf<Int, Long>()
    for (s in seed.sources) {
        val by = uid.getValue(s.savedBy)
        val at = OffsetDateTime.parse(s.savedAt)
        val sid = c.insertId("""insert into source (space_id, kind, short_url, title, wish, author, created_by, created_at)
            values (?, 'link', ?, ?, ?, ?, ?, ?)""", space, s.shortUrl, s.title?.take(200), s.wish?.take(200), s.author?.take(60), by, at)
        sourceIdByRow[s.row] = sid
        for (p in s.places) {
            Cities.put(p.poi.cityAdcode, p.poi.city)
            val id = spotByPoi.getOrPut(p.poi.id) {
                c.insertId("""insert into spot (space_id, city_adcode, name, kind, dish, how, best_time, amap_poi_id, poi_lng, poi_lat,
                    lng, lat, status, candidates, source_id, created_at) values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)""",
                    space, p.poi.cityAdcode, p.name.take(30), p.kind, p.dish?.take(40), p.how?.take(30),
                    p.bestTime?.let { json.encodeToString(BestTime.serializer(), it) }, p.poi.id.take(32),
                    p.poi.lng, p.poi.lat, p.poi.lng, p.poi.lat, p.status,
                    if (p.candidates.isEmpty()) null else json.encodeToString(ListSerializer(String.serializer()), p.candidates.map { it.name }),
                    sid, at)
            }
            c.exec("insert into spot_want (spot_id, user_id, created_at) values (?, ?, ?) on conflict do nothing", id, by, at)
        }
    }
    for (m in seed.memories) {
        val scope = if (m.who == "both") "both" else "member"
        c.exec("""insert into memory (space_id, scope, member_id, kind, value, text, source_type, source_ref, recorded_at)
            values (?, ?, ?, ?, ?, ?, 'link_note', ?, ?)""", space, scope, if (scope == "both") null else uid.getValue(m.who),
            m.kind.lowercase(), m.value, m.text.take(60), "source:${sourceIdByRow[m.sourceRow]}", OffsetDateTime.parse(m.recordedAt))
    }
    for (t in seed.trips) {
        val pace = when (t.pace) { "EASY" -> "轻松"; "INTENSE" -> "暴走"; else -> "正常" }
        val tid = c.insertId("""insert into trip (space_id, city_adcode, start_date, days, pace, status, version, created_by)
            values (?, ?, ?, ?, ?, ?, 1, ?)""", space, t.cityAdcode, LocalDate.parse(t.startDate), t.days.toShort(), pace, t.status, uid.getValue(t.createdBy))
        t.stops.forEach { s ->
            c.exec("""insert into trip_stop (trip_id, version, day, seq, spot_id, arrive, leave, mode, steps_est) values (?, 1, ?, ?, ?, ?, ?, ?, ?)""",
                tid, s.day.toShort(), s.seq.toShort(), spotByPoi.getValue(s.poiId), s.arrive, s.leave, s.mode.take(4), s.steps)
        }
        t.skips.forEach { s -> c.exec("insert into trip_skip (trip_id, version, spot_id, reason) values (?, 1, ?, ?)", tid, spotByPoi.getValue(s.poiId), s.reason) }
    }
    c.commit()
    val n = c.query("select (select count(*) from spot), (select count(*) from spot_want), (select count(*) from memory), (select count(*) from trip)") {
        "spot ${it.getInt(1)} / want ${it.getInt(2)} / memory ${it.getInt(3)} / trip ${it.getInt(4)}"
    }.first()
    n
}

@Suppress("unused")
private fun Connection.noop() = Unit
