package com.shiguangdao.server.mvp

import com.shiguangdao.server.amap.Amap
import com.shiguangdao.server.auth.AppTokenService
import com.shiguangdao.server.http.ApiException
import com.shiguangdao.server.http.notFound
import com.shiguangdao.server.llm.Qwen
import com.shiguangdao.server.llm.Qwen.i
import com.shiguangdao.server.llm.Qwen.list
import com.shiguangdao.server.llm.Qwen.s
import com.shiguangdao.shared.*
import com.shiguangdao.solver.CandidateSpot
import com.shiguangdao.solver.IlsSolver
import com.shiguangdao.solver.Leg
import com.shiguangdao.solver.SolveRequest
import com.shiguangdao.solver.SolveResult
import com.shiguangdao.solver.TravelMatrix
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.sql.ResultSet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import javax.sql.DataSource
import kotlin.math.ceil

/** 城市名（城市级 adcode → 名字）；高德落点时补充 */
object Cities {
    private val names = ConcurrentHashMap(mapOf(
        310000 to "上海", 320100 to "南京", 610100 to "西安", 810000 to "香港",
        610500 to "渭南", 610800 to "榆林",
    ))
    fun name(adcode: Int): String = names[adcode] ?: adcode.toString()
    fun put(adcode: Int, name: String) { if (name.isNotBlank()) names.putIfAbsent(adcode, name) }
    fun adcodeOf(name: String): Int? = names.entries.firstOrNull { name.contains(it.value) || it.value.contains(name) }?.key
}

data class DraftMemory(val kind: MemoryKind, val scope: String, val text: String)

/** 大模型抽记忆（只抽，不取值；取值走 Rules） */
object MemoryExtractor {
    private val memSchema = Qwen.obj(
        "memories" to Qwen.arr(Qwen.obj(
            "kind" to Qwen.enum("START_TIME", "STEP_CAP", "QUEUE_TOLERANCE", "SUNSET_WAIT", "INTEREST", "FOOD", "LODGING", "OTHER"),
            "scope" to Qwen.enum("both", "me"),
            "text" to Qwen.str(20),
        ), maxItems = 2),
    )

    /** 大模型从一句话里抽 0–2 条出行偏好（只抽，不取值） */
    suspend fun extract(context: String, said: String): List<DraftMemory> {
        val system = """你从情侣出行对话里抽“下次出行用得上的稳定偏好”，0 到 2 条，没有就返回空数组。
kind：START_TIME 几点出门 | STEP_CAP 一天走多少 | QUEUE_TOLERANCE 排队 | SUNSET_WAIT 等日落 | INTEREST 喜欢的玩法 | FOOD 吃 | LODGING 住 | OTHER。
scope：说的是两个人一起的用 both，只是说话人自己的用 me。
text：不超过 20 字，具体，像便签。好例子：“喜欢 citywalk，边逛边吃”“第一站别早于 10 点”。坏例子：“用户偏好城市漫步类旅行体验”。
一次性的安排（某天想去某地）、对某篇笔记的评价、单纯想去某个地方，都不算偏好。"""
        val out = Qwen.structured(system, "场景：$context\n说的话：$said", "memories", memSchema)
        return out.list("memories").mapNotNull { m ->
            val kind = m.s("kind")?.let { runCatching { MemoryKind.valueOf(it) }.getOrNull() } ?: return@mapNotNull null
            val text = m.s("text") ?: return@mapNotNull null
            DraftMemory(kind, m.s("scope") ?: "both", text.take(20))
        }
    }

}

data class Me(val userId: Long, val spaceId: Long, val name: String, val avatar: String,
              val partnerId: Long, val partnerName: String, val partnerAvatar: String) {
    val person get() = PersonView(userId, name, avatar)
    val partner get() = PersonView(partnerId, partnerName, partnerAvatar)
}

data class SpotRow(
    val id: Long, val cityAdcode: Int, val name: String, val kind: String, val dish: String?, val how: String?,
    val bestTime: BestTime?, val lng: Double, val lat: Double, val status: String, val visited: Boolean,
    val wants: Set<Long>, val sourceTitle: String?, val wish: String?,
)

data class MemRow(
    val id: Long, val scope: String, val memberId: Long?, val kind: MemoryKind, val value: String?, val text: String,
    val sourceType: String, val sourceRef: String?, val recordedAt: OffsetDateTime,
)

/**
 * MVP 演示接口的业务实现（记住 / 运用 / 学习）。
 * 选城、排程、记忆取值全由规则和 solver 定；大模型只抽取（意图、槽位、记忆）和改写措辞。
 */
class MvpService(ds: DataSource, private val today: () -> LocalDate = { LocalDate.now() }) {
    val sql = Sql(ds)
    private val json = Json { ignoreUnknownKeys = true }
    private val zone = ZoneId.of("Asia/Shanghai")
    private val mmdd = DateTimeFormatter.ofPattern("MM-dd")

    /** 行程实际用上的记忆（排程时算出；演示服务内存保存） */
    val tripUsed = ConcurrentHashMap<Long, List<Long>>()
    /** 存档每问的小岛回应（tripId:userId:key → reply） */
    private val archiveReplies = ConcurrentHashMap<String, String>()

    // ------------------------------------------------------------------ 登录与身份

    fun demoLogin(who: String): DemoSession {
        val phone = when (who) {
            "gengeng" -> "demo-gengeng"; "yuhuai" -> "demo-yuhuai"
            else -> throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "who 只能是 gengeng 或 yuhuai")
        }
        val uid = sql.query("""select id from "user" where phone_hash = ?""", phone) { it.getLong(1) }.firstOrNull()
            ?: throw notFound("演示账号还没准备好")
        val me = me(uid)
        return DemoSession(AppTokenService.issue(uid), uid, me.spaceId, me.person, me.partner)
    }

    fun me(uid: Long): Me = sql.tx { c -> me(c, uid) }

    private fun me(c: Connection, uid: Long): Me {
        val rows = c.query("""
            select m.space_id, m.user_id, m.display_name, u.avatar from member m join "user" u on u.id = m.user_id
            where m.space_id = (select space_id from member where user_id = ? and left_at is null) and m.left_at is null
        """.trimIndent(), uid) { Triple(it.getLong(1), it.getLong(2), it.getString(3) to it.getString(4)) }
        val mine = rows.firstOrNull { it.second == uid } ?: throw ApiException("FORBIDDEN", HttpStatusCode.Forbidden, "还没加入空间")
        val other = rows.firstOrNull { it.second != uid } ?: throw ApiException("FORBIDDEN", HttpStatusCode.Forbidden, "另一半还没加入")
        return Me(uid, mine.first, mine.third.first, mine.third.second, other.second, other.third.first, other.third.second)
    }

    // ------------------------------------------------------------------ 读数据

    fun spots(c: Connection, spaceId: Long): List<SpotRow> = c.query("""
        select s.id, s.city_adcode, s.name, s.kind, s.dish, s.how, s.best_time::text bt, coalesce(s.lng, s.poi_lng) lng,
               coalesce(s.lat, s.poi_lat) lat, s.status, src.title, src.wish,
               (s.visited_at is not null or exists (select 1 from trip_stop ts join trip t on t.id = ts.trip_id
                    where ts.spot_id = s.id and ts.version = t.version and t.status in ('done', 'archived'))) visited,
               (select string_agg(w.user_id::text, ',') from spot_want w where w.spot_id = s.id) wants
        from spot s left join source src on src.id = s.source_id
        where s.space_id = ? order by s.id
    """.trimIndent(), spaceId) { r ->
        SpotRow(
            id = r.getLong("id"), cityAdcode = r.getInt("city_adcode"), name = r.getString("name"), kind = r.getString("kind"),
            dish = r.getString("dish"), how = r.getString("how"),
            bestTime = r.getString("bt")?.let { runCatching { json.decodeFromString(BestTime.serializer(), it) }.getOrNull() },
            lng = r.getDouble("lng"), lat = r.getDouble("lat"), status = r.getString("status"), visited = r.getBoolean("visited"),
            wants = r.getString("wants")?.split(",")?.map { it.toLong() }?.toSet() ?: emptySet(),
            sourceTitle = r.getString("title"), wish = r.getString("wish"),
        )
    }

    fun activeMemories(c: Connection, spaceId: Long): List<MemRow> = c.query("""
        select id, scope, member_id, kind, value, text, source_type, source_ref, recorded_at from memory
        where space_id = ? and deleted_at is null and superseded_by is null order by recorded_at, id
    """.trimIndent(), spaceId) { memRow(it) }

    private fun memRow(r: ResultSet) = MemRow(
        id = r.getLong("id"), scope = r.getString("scope"), memberId = r.longOrNull("member_id"),
        kind = MemoryKind.valueOf(r.getString("kind").uppercase()), value = r.getString("value"), text = r.getString("text"),
        sourceType = r.getString("source_type"), sourceRef = r.getString("source_ref"),
        recordedAt = r.getObject("recorded_at", OffsetDateTime::class.java),
    )

    fun wantOf(me: Me, wants: Set<Long>): String = when {
        me.userId in wants && me.partnerId in wants -> "both"
        me.userId in wants -> "me"
        else -> "partner"
    }

    fun memoryView(c: Connection, me: Me, m: MemRow): MemoryView {
        val who = when { m.scope == "both" -> "both"; m.memberId == me.userId -> "me"; else -> "partner" }
        val whoName = when (who) { "both" -> "你俩"; "me" -> me.name; else -> me.partnerName }
        val date = m.recordedAt.atZoneSameInstant(zone).format(mmdd)
        val source = when (m.sourceType) {
            "archive" -> {
                val tripId = m.sourceRef?.split(":")?.getOrNull(1)?.toLongOrNull()
                val t = tripId?.let { id -> c.query("select city_adcode, start_date from trip where id = ?", id) { it.getInt(1) to it.getObject(2, LocalDate::class.java) }.firstOrNull() }
                if (t != null) "存档 · ${Cities.name(t.first)} ${t.second.format(mmdd)}" else "存档 · $date"
            }
            "link_note" -> "存链接留言 · $date"
            "trip_edit" -> "跟小岛说的 · $date"
            else -> "收藏统计 · $date"
        }
        return MemoryView(m.id, who, whoName, m.kind.name, kindLabel(m.kind), m.text, source,
            m.recordedAt.atZoneSameInstant(zone).toLocalDateTime().withNano(0).toString())
    }

    private fun kindLabel(k: MemoryKind) = when (k) {
        MemoryKind.START_TIME -> "出发时间"; MemoryKind.STEP_CAP -> "步数"; MemoryKind.QUEUE_TOLERANCE -> "排队"
        MemoryKind.SUNSET_WAIT -> "日落"; MemoryKind.INTEREST -> "喜好"; MemoryKind.FOOD -> "吃"
        MemoryKind.LODGING -> "住"; MemoryKind.OTHER -> "其他"
    }

    // ------------------------------------------------------------------ 记忆写入

    /** 写一条记忆：同 scope（同人）同 kind 的旧记忆被覆盖（参数型）；返回新 id */
    fun addMemory(c: Connection, spaceId: Long, scope: String, memberId: Long?, kind: MemoryKind, value: String?,
                  text: String, sourceType: String, sourceRef: String?): Long {
        val mid = if (scope == "both") null else memberId
        val id = c.insertId("""insert into memory (space_id, scope, member_id, kind, value, text, source_type, source_ref)
            values (?, ?, ?, ?, ?, ?, ?, ?)""", spaceId, if (scope == "both") "both" else "member", mid,
            kind.name.lowercase(), value?.take(60), text.take(60), sourceType, sourceRef?.take(80))
        if (Rules.supersedes(kind)) {
            c.exec("""update memory set superseded_by = ? where space_id = ? and kind = ? and scope = ?
                and coalesce(member_id, 0) = ? and id <> ? and superseded_by is null and deleted_at is null""",
                id, spaceId, kind.name.lowercase(), if (scope == "both") "both" else "member", mid ?: 0L, id)
        }
        return id
    }

    suspend fun extractMemories(context: String, said: String): List<DraftMemory> = MemoryExtractor.extract(context, said)

    // ------------------------------------------------------------------ 首页

    private fun newYear(t: LocalDate) = LocalDate.of(t.year + if (t.monthValue == 12) 1 else 0, 1, 1)

    fun home(uid: Long): HomeView = sql.tx { c ->
        val me = me(c, uid)
        val mems = activeMemories(c, me.spaceId)
        val spots = spots(c, me.spaceId)
        val trips = tripRows(c, me.spaceId)
        val t = today()
        val cards = mutableListOf<HomeCard>()
        trips.filter { it.status == "planned" && !it.startDate.isBefore(t) && !it.startDate.isAfter(t.plusDays(7)) }
            .sortedBy { it.startDate }.take(1).forEach { tr ->
                val first = c.query("""select s.name, ts.arrive from trip_stop ts join spot s on s.id = ts.spot_id
                    where ts.trip_id = ? and ts.version = ? order by ts.day, ts.seq limit 1""", tr.id, tr.version) { it.getString(1) to it.getString(2) }.firstOrNull()
                cards += HomeCard("trip", "${tr.startDate.monthValue}月${tr.startDate.dayOfMonth}日去${Cities.name(tr.city)}",
                    first?.let { "第一站${it.first}，${it.second} 到" } ?: "${tr.days} 天", "看行程", tripId = tr.id)
            }
        trips.filter { it.status == "done" }.sortedByDescending { it.startDate }.take(1).forEach { tr ->
            cards += HomeCard("archive", "${Cities.name(tr.city)}回来了", "聊两句存个档吧", "去存档", tripId = tr.id)
        }
        val ranked = rankCities(spots, mems, me)
        val daysToNy = java.time.temporal.ChronoUnit.DAYS.between(t, newYear(t))
        ranked.firstOrNull()?.let { top ->
            val both = top.bothNames.take(2)
            val body = if (both.isNotEmpty()) "你俩都存了${both.joinToString("和")}" else "${top.city}存了 ${top.wantTotal} 个地方"
            val title = if (daysToNy in 1..30) "元旦还有 $daysToNy 天，去${top.city}？" else "下次去${top.city}？"
            cards += HomeCard("idea", title, body, "问小岛", ask = "元旦去${top.city}怎么排？")
        }
        val quick = mutableListOf("元旦三天想出去玩，去哪儿？")
        ranked.firstOrNull()?.let { quick += "元旦去${it.city}怎么排？" }
        if (mems.any { it.kind == MemoryKind.INTEREST && it.text.contains("citywalk", true) }) quick += "周末想 citywalk，去哪儿？"
        HomeView(me.person, me.partner, mems.size, quick.take(3), cards.take(3))
    }

    // ------------------------------------------------------------------ 地图

    fun map(uid: Long): MapView = sql.tx { c ->
        val me = me(c, uid)
        val spots = spots(c, me.spaceId)
        val pins = spots.map { s ->
            SpotPin(s.id, s.name, Cities.name(s.cityAdcode), s.cityAdcode, s.kind, s.lng, s.lat, wantOf(me, s.wants), s.visited, s.sourceTitle, s.wish)
        }
        val cities = spots.groupBy { it.cityAdcode }.map { (code, list) ->
            CityPin(Cities.name(code), code, list.map { it.lng }.average(), list.map { it.lat }.average(),
                list.count { !it.visited }, list.count { it.visited })
        }
        MapView(MapStats(spots.count { !it.visited }, spots.count { it.visited }, cities.size), pins, cities)
    }

    // ------------------------------------------------------------------ 选城（规则）

    data class CityRank(val city: String, val adcode: Int, val bothWant: Int, val wantTotal: Int, val hits: List<String>,
                        val score: Int, val bothNames: List<String>, val mineNames: List<String>, val partnerNames: List<String>)

    fun rankCities(spots: List<SpotRow>, mems: List<MemRow>, me: Me): List<CityRank> =
        spots.groupBy { it.cityAdcode }.mapNotNull { (code, list) ->
            val open = list.filter { !it.visited }
            if (open.isEmpty()) return@mapNotNull null // 全去过的城市排除
            val both = open.filter { it.wants.size >= 2 }
            val kinds = open.map { it.kind }.toSet()
            val hits = mems.filter { it.kind in setOf(MemoryKind.INTEREST, MemoryKind.FOOD) }
                .filter { Rules.interestHit(it.text, kinds, open.map { s -> s.name }) }.map { it.text }
            CityRank(Cities.name(code), code, both.size, open.size, hits, Rules.cityScore(both.size, open.size, hits.size),
                both.map { it.name }, open.filter { me.userId in it.wants && me.partnerId !in it.wants }.map { it.name },
                open.filter { me.partnerId in it.wants && me.userId !in it.wants }.map { it.name })
        }.sortedWith(compareByDescending<CityRank> { it.score }.thenByDescending { it.bothWant })

    // ------------------------------------------------------------------ 问小岛

    private val askSchema = Qwen.obj(
        "intent" to Qwen.enum("where", "plan", "adjust", "remember", "other"),
        "city" to Qwen.strOrNull(),
        "days" to Qwen.intOrNull(),
        "start_date" to Qwen.strOrNull(),
        "remember" to Qwen.strOrNull(),
    )

    suspend fun ask(uid: Long, req: AskRequest): AskReply {
        val text = req.text.trim()
        val now = req.now?.let { runCatching { LocalDateTime.parse(it.take(16)) }.getOrNull() }
        val onTrip = req.tripId?.let { id -> sql.tx { c -> tripRows(c, me(c, uid).spaceId).firstOrNull { it.id == id } } }
        if (onTrip != null && now != null && onTrip.covers(now.toLocalDate())) return adjust(uid, onTrip, now, req)
        val t = today()
        val ny = newYear(t)
        val system = """你给情侣出行助手分意图、抽槽位。今天是 $t。
intent：where 问去哪儿玩 | plan 让排某个城市的行程 | adjust 旅途中想改今天的安排（累了、想歇、换地方） | remember 让记住一件事或一个习惯 | other 其他。
city：提到的城市（只写城市名），没有写 null。days：几天，没说写 null。
start_date：出发日期 yyyy-MM-dd；“元旦”指 $ny，“周末”指最近的周六；没说写 null。
remember：要记住的那句话原文，不是 remember 写 null。"""
        val slots = Qwen.structured(system, text, "ask", askSchema)
        val me = me(uid)
        return when (slots.s("intent")) {
            "where" -> askWhere(me, slots.i("days"))
            "plan" -> {
                val (spots, mems) = sql.tx { c -> spots(c, me.spaceId) to activeMemories(c, me.spaceId) }
                val city = slots.s("city")?.let { Cities.adcodeOf(it) } ?: rankCities(spots, mems, me).firstOrNull()?.adcode
                    ?: return AskReply("other", "还没有收藏，先存几篇笔记吧")
                val days = (slots.i("days") ?: 2).coerceIn(1, 3)
                val start = slots.s("start_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: t.plusDays(((6 - t.dayOfWeek.value + 7) % 7).toLong().coerceAtLeast(1))
                val trip = plan(uid, PlanRequest(city, start.toString(), days))
                val n = trip.plan.sumOf { it.stops.size }
                AskReply("plan", "排好啦，${trip.city} ${trip.days} 天 $n 站", trip = trip)
            }
            "adjust" -> {
                val at = now ?: LocalDateTime.now(zone)
                val all = sql.tx { c -> tripRows(c, me.spaceId) }.filter { it.status == "planned" }
                val tr = all.firstOrNull { it.covers(at.toLocalDate()) } ?: all.lastOrNull()
                    ?: return AskReply("other", "还没有排好的行程，先排一趟吧")
                adjust(uid, tr, if (tr.covers(at.toLocalDate())) at else tr.startDate.atTime(at.toLocalTime()), req)
            }
            "remember" -> {
                val said = slots.s("remember") ?: text
                val drafts = extractMemories("用户直接跟小岛说", said)
                if (drafts.isEmpty()) return AskReply("remember", "这句没听出要记什么，换个说法试试")
                val stamp = OffsetDateTime.now(zone)
                val view = sql.tx { c ->
                    val d = drafts.first()
                    val (value, txt) = ruleValue(d.kind, said, d.text, null)
                    val id = addMemory(c, me.spaceId, d.scope, uid, d.kind, value, txt, "trip_edit", "ask:${stamp.toLocalDateTime().withNano(0)}")
                    memoryView(c, me, activeMemories(c, me.spaceId).first { it.id == id })
                }
                AskReply("remember", "记下啦，${view.text}", memory = view)
            }
            else -> AskReply("other", "可以问我去哪儿、怎么排，或者让我记一件事", followUps = listOf("元旦三天想出去玩，去哪儿？"))
        }
    }

    /** 记忆取值由规则定：STEP_CAP 取话里的步数（没有就按本趟单日最多步数 × 0.8），START_TIME 取话里的时间 */
    private fun ruleValue(kind: MemoryKind, said: String, text: String, maxDaySteps: Int?): Pair<String?, String> = when (kind) {
        MemoryKind.STEP_CAP -> {
            val cap = Regex("""(\d+(?:\.\d+)?)\s*万""").find(said)?.groupValues?.get(1)?.toDouble()?.let { (it * 10000).toInt() }
                ?: Regex("""(\d{4,5})\s*步""").find(said)?.groupValues?.get(1)?.toInt()
                ?: maxDaySteps?.takeIf { it > 0 }?.let { Rules.stepCapFromTrip(it) }
            if (cap != null) cap.toString() to Rules.stepCapText(cap) else null to text
        }
        MemoryKind.START_TIME -> {
            val hhmm = Rules.startTimeFrom(said)
            if (hhmm != null) hhmm to Rules.startTimeText(hhmm) else null to text
        }
        else -> null to text
    }

    private suspend fun askWhere(me: Me, days: Int?): AskReply {
        val (spots, mems) = sql.tx { c -> spots(c, me.spaceId) to activeMemories(c, me.spaceId) }
        val ranked = rankCities(spots, mems, me).filter { it.adcode != 310000 }.take(3)
        val out = ranked.map { r ->
            val facts = buildList {
                if (r.bothNames.isNotEmpty()) add("你俩都存了：${r.bothNames.take(3).joinToString("、")}")
                if (r.mineNames.isNotEmpty()) add("${me.name}存了：${r.mineNames.take(2).joinToString("、")}")
                if (r.partnerNames.isNotEmpty()) add("${me.partnerName}存了：${r.partnerNames.take(2).joinToString("、")}")
                r.hits.firstOrNull()?.let { add("记得的偏好：$it") }
            }.joinToString("；")
            val template = when {
                r.bothNames.size >= 2 -> "你俩都存了${r.bothNames[0]}和${r.bothNames[1]}"
                r.bothNames.size == 1 -> "你俩都存了${r.bothNames[0]}"
                r.partnerNames.isNotEmpty() -> "${me.partnerName}存了${r.partnerNames.first()}"
                else -> "你存了${r.mineNames.firstOrNull() ?: "${r.wantTotal} 个地方"}"
            }.take(20)
            val reason = Copy.rewrite(
                task = "把选城理由改写成一句话，说明为什么推荐${r.city}。",
                facts = "${r.city}：$facts", template = template, maxLen = 20,
                good = "你俩都存了大唐不夜城和陕历博", bad = "西安历史文化底蕴深厚，非常适合情侣出游哦！",
            )
            CitySuggestion(r.city, r.adcode, reason, r.bothWant, r.wantTotal, Rules.TRAVEL_FROM_SHANGHAI[r.adcode])
        }
        if (out.isEmpty()) return AskReply("where", "还没有收藏，先存几篇笔记吧")
        val d = days ?: 3
        val text = if (out.size >= 2) "${out[0].city}和${out[1].city}，先看${out[0].city}" else "去${out[0].city}吧"
        return AskReply("where", text, cities = out, followUps = out.take(2).map { "${it.city}${d}天怎么排？" })
    }

    // ------------------------------------------------------------------ 旅途中调整

    /** 休息块不对应收藏，不进 trip_stop（外键指向 spot），按行程版本放内存 */
    data class RestBlock(val version: Int, val day: Int, val arrive: String, val leave: String, val lng: Double, val lat: Double, val note: String?)
    val restBlocks = ConcurrentHashMap<Long, RestBlock>()
    /** 因为下午歇着挪不进去的站：tripId → (版本, 站点) */
    val restSkips = ConcurrentHashMap<Long, Pair<Int, List<Long>>>()

    private data class StopRec(val day: Int, val seq: Int, val spotId: Long, val arrive: String, val leave: String, val mode: String, val steps: Int)

    private val eveningName = Regex("夜景|夜市|维多利亚港|维港|星光大道|海滨|观景台|庙街|不夜城|码头")
    private fun shortName(n: String) = n.replace(Regex("""[（(].*"""), "").trim()
    private fun hhmm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
    private fun clock(m: Int): String {
        val h = m / 60; val h12 = if (h > 12) h - 12 else h
        return when (m % 60) { 0 -> "$h12 点"; 30 -> "$h12 点半"; else -> "$h12:%02d".format(m % 60) }
    }

    /**
     * 旅途中“累了、下午想歇”：now 之前的站算走过；今天剩下的站交给 solver 往后几天排，排不下的记“今天下午歇着”；
     * 今天插休息块，晚上从这座城市的收藏里挑适合晚上去的，外卖从美食收藏里挑。挑选全按规则，大模型只把事实写成话。
     */
    private suspend fun adjust(uid: Long, tr: TripRow, now: LocalDateTime, req: AskRequest): AskReply {
        val me = me(uid)
        val day = java.time.temporal.ChronoUnit.DAYS.between(tr.startDate, now.toLocalDate()).toInt() + 1
        val nowMin = now.hour * 60 + now.minute
        val (spots, stops) = sql.tx { c ->
            spots(c, me.spaceId) to c.query("select day, seq, spot_id, arrive, leave, mode, steps_est from trip_stop where trip_id = ? and version = ? order by day, seq",
                tr.id, tr.version) { StopRec(it.getInt(1), it.getInt(2), it.getLong(3), it.getString(4), it.getString(5), it.getString(6), it.getInt(7)) }
        }
        val byId = spots.associateBy { it.id }
        val today = stops.filter { it.day == day }
        val done = today.filter { (Rules.parseHhmm(it.arrive) ?: 0) < nowMin }
        val moved = today.filter { (Rules.parseHhmm(it.arrive) ?: 0) >= nowMin }
        val lng = req.lng; val lat = req.lat
        val citySpots = spots.filter { it.cityAdcode == tr.city }
        // 设备位置不在这座城市（离最近的收藏超过 30 公里）就不用，改用上一站
        val deviceHere = if (lng != null && lat != null && citySpots.any { Amap.straightMeters(lng, lat, it.lng, it.lat) < 30_000 }) lng to lat else null
        val here = deviceHere
            ?: done.lastOrNull()?.let { byId.getValue(it.spotId).lng to byId.getValue(it.spotId).lat }
            ?: citySpots.firstOrNull()?.let { it.lng to it.lat }
            ?: throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "没拿到你现在的位置")
        fun km(s: SpotRow) = Amap.straightMeters(here.first, here.second, s.lng, s.lat) / 1000.0
        val doneIds = done.map { it.spotId }.toSet()
        val pool = spots.filter { it.cityAdcode == tr.city && !it.visited && it.id !in doneIds }

        // 晚上去处：适合晚上的（时段是夜景/日落，或维港、星光大道这类）优先，两个人都存过的加分，近的优先
        fun nightScore(s: SpotRow): Double {
            val night = s.bestTime?.daypart in setOf("夜景", "日落", "晚上") || eveningName.containsMatchIn(s.name)
            return (if (night) 3.0 else 0.0) + (if (s.wants.size >= 2) 2.0 else 0.0) - km(s) / 2
        }
        val evening = pool.filter { it.kind != "美食" }.maxByOrNull { nightScore(it) }
        // 外卖：美食收藏里，存的时候留言提到店名或菜的优先，近的优先
        fun foodScore(s: SpotRow): Double {
            val w = s.wish ?: ""
            val named = w.contains(shortName(s.name).take(3)) || (s.dish != null && w.contains(s.dish))
            return (if (named) 3.0 else 0.0) - km(s) / 3
        }
        val takeaway = pool.filter { it.kind == "美食" && km(it) <= 8.0 }.maxByOrNull { foodScore(it) }

        // 去晚上那站的路：高德算（境外配额用完时按直线估）
        val hereId = -1L
        val eveLeg = evening?.let { e ->
            Amap.matrix(listOf(Amap.Pt(hereId, here.first, here.second), Amap.Pt(e.id, e.lng, e.lat)))[hereId]?.get(e.id)
        }
        val eveArrive = 19 * 60 + 30
        val eveMinutes = eveLeg?.let { ceil(it.seconds / 60.0).toInt() } ?: 0
        val restStart = maxOf(13 * 60 + 30, (nowMin + 20 + 29) / 30 * 30)
        val restEnd = ((eveArrive - eveMinutes) / 10 * 10).coerceAtLeast(restStart + 60)

        // 节奏记忆先写，后面几天重排就用上
        val stamp = OffsetDateTime.now(zone)
        val memText = if (nowMin < 15 * 60) "逛到中午容易累，下午留空" else "逛一天容易累，晚上早点歇"
        val (memId, memView) = sql.tx { c ->
            val id = addMemory(c, me.spaceId, "member", uid, MemoryKind.OTHER, "EASY", memText, "trip_edit", "ask:${stamp.toLocalDateTime().withNano(0)}")
            id to memoryView(c, me, activeMemories(c, me.spaceId).first { it.id == id })
        }

        // 今天下午的站 + 后面几天原有的站 → solver 重排后面几天
        val laterIds = stops.filter { it.day > day }.map { it.spotId }
        val toPlace = (moved.map { it.spotId } + laterIds).distinct().filter { it != evening?.id }.mapNotNull { byId[it] }
        val mems = sql.tx { c -> activeMemories(c, me.spaceId) }
        val pace = runCatching { Pace.valueOf(paceEn(tr.pace)) }.getOrDefault(Pace.NORMAL)
        val restDays = tr.days - day
        val solved = if (restDays > 0 && toPlace.isNotEmpty()) solve(me, toPlace, mems, tr.startDate.plusDays(day.toLong()), restDays, pace) else null
        val placedLater = solved?.result?.stops?.map { it.spotId }?.toSet() ?: emptySet()
        val restSkipped = moved.map { it.spotId }.filter { it != evening?.id && it !in placedLater }

        val newVersion = tr.version + 1
        sql.tx { c ->
            val oldSkips = c.query("select spot_id, reason from trip_skip where trip_id = ? and version = ?", tr.id, tr.version) { it.getLong(1) to it.getString(2) }
            fun put(d: Int, seq: Int, spotId: Long, a: String, l: String, mode: String, steps: Int) =
                c.exec("""insert into trip_stop (trip_id, version, day, seq, spot_id, arrive, leave, mode, steps_est)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)""", tr.id, newVersion, d.toShort(), seq.toShort(), spotId, a, l, mode.take(4), steps)
            stops.filter { it.day < day }.forEach { put(it.day, it.seq, it.spotId, it.arrive, it.leave, it.mode, it.steps) }
            done.forEach { put(it.day, it.seq, it.spotId, it.arrive, it.leave, it.mode, it.steps) }
            evening?.let { e ->
                val steps = if (eveLeg?.mode == "walk") (eveLeg.meters / 0.7).toInt() else 300
                put(day, done.size + 1, e.id, hhmm(eveArrive), hhmm(eveArrive + 60), eveLeg?.mode ?: "walk", steps)
            }
            solved?.result?.stops?.forEach { put(it.day + day, it.seq, it.spotId, it.arrive, it.leave, it.mode, it.stepsEst) }
            val newSkips = (solved?.result?.skipped ?: emptyList()).map { it.first to it.second.name }
            val scheduled = (doneIds + placedLater + listOfNotNull(evening?.id)).toSet()
            (newSkips + oldSkips).filter { it.first !in scheduled && it.first !in restSkipped }.distinctBy { it.first }.forEach { (id, r) ->
                c.exec("insert into trip_skip (trip_id, version, spot_id, reason) values (?, ?, ?, ?) on conflict do nothing", tr.id, newVersion, id, r)
            }
            c.exec("update trip set version = ? where id = ?", newVersion, tr.id)
        }
        restSkips[tr.id] = newVersion to restSkipped
        restBlocks[tr.id] = RestBlock(newVersion, day, hhmm(restStart), hhmm(restEnd), here.first, here.second,
            takeaway?.let { "午饭叫${shortName(it.name)}" })
        tripUsed[tr.id] = ((tripUsed[tr.id] ?: emptyList()) + (solved?.params?.usedIds ?: emptyList()) + memId).distinct()

        // 事实 → 话
        fun who(s: SpotRow) = when { s.wants.size >= 2 -> "你俩都存过"; me.userId in s.wants -> "你存过"; else -> "${me.partnerName}存过" }
        val picks = buildList {
            takeaway?.let { f ->
                val why = listOfNotNull(f.wish?.let { "你存的时候说“${it.take(20)}”" } ?: who(f), "离你 %.1f 公里".format(km(f))).joinToString("，")
                add(AskPick(f.id, shortName(f.name), "takeaway", "现在", why, f.lng, f.lat))
            }
            evening?.let { e ->
                val way = eveLeg?.let { l -> (if (l.mode == "walk") "走过去" else "打车") + (if (l.estimated) "约" else "") + " $eveMinutes 分钟" }
                val why = listOfNotNull(who(e), way).joinToString("，")
                add(AskPick(e.id, shortName(e.name), "evening", hhmm(eveArrive), why, e.lng, e.lat))
            }
        }
        val movedNames = moved.mapNotNull { byId[it.spotId]?.name }.filter { it != evening?.name }.map { shortName(it) }
        val facts = buildList {
            add("现在 ${hhmm(nowMin)}，下午回酒店歇着，${hhmm(restStart)} 到 ${hhmm(restEnd)}")
            picks.firstOrNull { it.role == "takeaway" }?.let { add("午饭叫外卖：${it.name}（${it.why}）") }
            picks.firstOrNull { it.role == "evening" }?.let { add("晚上 ${clock(eveArrive)}去${it.name}（${it.why}）") }
            if (movedNames.isNotEmpty() && restDays > 0) add("下午原定的${movedNames.take(2).joinToString("、")}挪到第 ${day + 1} 天")
        }.joinToString("；")
        val template = buildString {
            append("下午回酒店歇着吧。")
            picks.firstOrNull { it.role == "takeaway" }?.let { append("午饭叫${it.name}，${it.why}。") }
            picks.firstOrNull { it.role == "evening" }?.let { append("晚上 ${clock(eveArrive)}去${it.name}，${it.why}。") }
        }
        val text = Copy.rewrite(
            task = "旅途中对方说累了想歇，按给出的安排回一段话：先说下午歇着，再说午饭叫哪家、为什么，再说晚上几点去哪、怎么去。",
            facts = facts, template = template, maxLen = 90,
            good = "下午回酒店歇着吧。午饭叫筷子记，你存那篇时说想试试他家的套餐，离你 2.3 公里。晚上 7 点半去维多利亚港，你存过，走过去 12 分钟。",
            bad = "辛苦啦！别担心，小岛为您精心规划了完美的下午安排哦~",
        ).let { t -> if (takeaway == null && (t.contains("午饭") || t.contains("外卖"))) template else t }
        return AskReply("adjust", text, memory = memView, trip = trip(uid, tr.id), picks = picks)
    }

    // ------------------------------------------------------------------ 排程

    data class TripRow(val id: Long, val city: Int, val startDate: LocalDate, val days: Int, val pace: String, val status: String, val version: Int) {
        fun covers(d: LocalDate) = !d.isBefore(startDate) && !d.isAfter(startDate.plusDays((days - 1).toLong()))
    }

    private fun tripRows(c: Connection, spaceId: Long) = c.query(
        "select id, city_adcode, start_date, days, pace, status, version from trip where space_id = ? order by id", spaceId,
    ) { TripRow(it.getLong(1), it.getInt(2), it.getObject(3, LocalDate::class.java), it.getInt(4), it.getString(5), it.getString(6), it.getInt(7)) }

    fun paceCn(p: Pace) = when (p) { Pace.EASY -> "轻松"; Pace.NORMAL -> "正常"; Pace.INTENSE -> "暴走" }
    private fun paceEn(cn: String) = when (cn) { "轻松" -> "EASY"; "暴走" -> "INTENSE"; else -> "NORMAL" }

    /** 候选：同省未去过的收藏（同城优先，最多 40 个） */
    fun candidatesFor(spots: List<SpotRow>, city: Int): List<SpotRow> =
        spots.filter { !it.visited && it.cityAdcode / 10000 == city / 10000 }
            .sortedWith(compareByDescending<SpotRow> { it.cityAdcode == city }.thenByDescending { it.wants.size }.thenBy { it.id })
            .take(40)

    suspend fun plan(uid: Long, req: PlanRequest): TripView {
        val me = me(uid)
        val pace = runCatching { Pace.valueOf(req.pace) }.getOrDefault(Pace.NORMAL)
        val start = runCatching { LocalDate.parse(req.startDate) }.getOrElse {
            throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "日期写成 2027-01-01 这样")
        }
        val days = req.days.coerceIn(1, 3)
        val (spots, mems) = sql.tx { c -> spots(c, me.spaceId) to activeMemories(c, me.spaceId) }
        val cands = candidatesFor(spots, req.cityAdcode)
        if (cands.isEmpty()) throw ApiException("SOLVE_FAILED", HttpStatusCode.BadRequest, "${Cities.name(req.cityAdcode)}还没有没去过的收藏")
        val solved = solve(me, cands, mems, start, days, pace)
        val tripId = sql.tx { c ->
            val id = c.insertId("""insert into trip (space_id, city_adcode, start_date, days, pace, status, version, created_by)
                values (?, ?, ?, ?, ?, 'planned', 1, ?)""", me.spaceId, req.cityAdcode, start, days.toShort(), paceCn(pace), uid)
            saveStops(c, id, solved.result)
            id
        }
        tripUsed[tripId] = solved.params.usedIds
        return trip(uid, tripId)
    }

    data class Solved(val result: SolveResult, val params: MemoryParams)

    suspend fun solve(me: Me?, cands: List<SpotRow>, mems: List<MemRow>, start: LocalDate, days: Int, pace: Pace): Solved {
        val legs = Amap.matrix(cands.map { Amap.Pt(it.id, it.lng, it.lat) })
        val travel = TravelMatrix(legs.mapValues { (_, m) ->
            m.mapValues { (_, l) -> Leg(ceil(l.seconds / 60.0).toInt(), if (l.mode == "walk") l.meters else 0, l.mode) }
        })
        val params = Rules.memoryParams(mems.map { MemFact(it.id, it.kind, it.value) }, pace)
        val pace = params.pace ?: pace
        val candidates = cands.map { s ->
            val want = when {
                s.wants.size >= 2 -> WantOwner.BOTH
                me != null && me.userId in s.wants -> WantOwner.ME
                else -> WantOwner.PARTNER
            }
            CandidateSpot(
                Spot(id = s.id, spaceId = 0, cityAdcode = s.cityAdcode, name = s.name,
                    kind = SpotKind.entries.first { it.label == s.kind }, bestTime = s.bestTime,
                    poiLng = s.lng, poiLat = s.lat, lng = s.lng, lat = s.lat,
                    status = if (s.status == "pending") SpotStatus.PENDING else SpotStatus.CONFIRMED, createdAt = ""),
                want,
            )
        }
        val result = IlsSolver().solve(SolveRequest(
            days = days, pace = pace, startDate = start, arriveMinutes = 0, candidates = candidates, travel = travel,
            stepCapOverride = params.stepCap, dayStartMinutes = params.dayStartMinutes,
        ))
        return Solved(result, params)
    }

    fun saveStops(c: Connection, tripId: Long, result: SolveResult) {
        result.stops.forEach { s ->
            c.exec("""insert into trip_stop (trip_id, version, day, seq, spot_id, arrive, leave, mode, steps_est)
                values (?, 1, ?, ?, ?, ?, ?, ?, ?)""", tripId, s.day.toShort(), s.seq.toShort(), s.spotId, s.arrive, s.leave, s.mode.take(4), s.stepsEst)
        }
        result.skipped.forEach { (spotId, reason) ->
            c.exec("insert into trip_skip (trip_id, version, spot_id, reason) values (?, 1, ?, ?) on conflict do nothing", tripId, spotId, reason.name)
        }
    }

    fun trips(uid: Long): List<TripSummary> = sql.tx { c ->
        val me = me(c, uid)
        tripRows(c, me.spaceId).sortedByDescending { it.id }.map {
            TripSummary(it.id, Cities.name(it.city), it.startDate.toString(), it.days, it.status.uppercase())
        }
    }

    fun trip(uid: Long, tripId: Long): TripView = sql.tx { c ->
        val me = me(c, uid)
        val tr = tripRows(c, me.spaceId).firstOrNull { it.id == tripId } ?: throw notFound("没有这个行程")
        val spots = spots(c, me.spaceId).associateBy { it.id }
        data class StopRow(val day: Int, val seq: Int, val spotId: Long, val arrive: String, val leave: String, val mode: String, val steps: Int)
        val stops = c.query("select day, seq, spot_id, arrive, leave, mode, steps_est from trip_stop where trip_id = ? and version = ? order by day, seq",
            tripId, tr.version) { StopRow(it.getInt(1), it.getInt(2), it.getLong(3), it.getString(4), it.getString(5), it.getString(6), it.getInt(7)) }
        val plan = (1..tr.days).map { d ->
            val date = tr.startDate.plusDays((d - 1).toLong())
            val list = stops.filter { it.day == d }
            val views = list.map { st ->
                val s = spots.getValue(st.spotId)
                TripStopView(s.id, s.name, s.kind, st.arrive, st.leave, modeName(st.mode),
                    wantOf(me, s.wants), stopNote(s, date, st.arrive), s.lng, s.lat)
            }
            val rest = restBlocks[tripId]?.takeIf { it.version == tr.version && it.day == d }
                ?.let { TripStopView(0, "回酒店歇着", "REST", it.arrive, it.leave, "transit", "me", it.note, it.lng, it.lat) }
            TripDay(d, date.toString(), (views + listOfNotNull(rest)).sortedBy { it.arrive }, list.sumOf { it.steps })
        }
        val skipped = c.query("select spot_id, reason from trip_skip where trip_id = ? and version = ?", tripId, tr.version) {
            it.getLong(1) to SkipReason.valueOf(it.getString(2))
        }.mapNotNull { (id, r) -> spots[id]?.let { SkippedSpot(id, it.name, Rules.skipText(r)) } } +
            (restSkips[tripId]?.takeIf { it.first == tr.version }?.second ?: emptyList()).mapNotNull { id -> spots[id]?.let { SkippedSpot(id, it.name, "今天下午歇着") } }
        val usedIds = tripUsed[tripId] ?: emptyList()
        val allMem = c.query("select id, scope, member_id, kind, value, text, source_type, source_ref, recorded_at from memory where space_id = ?", me.spaceId) { memRow(it) }
        val used = usedIds.mapNotNull { id -> allMem.firstOrNull { it.id == id } }.map { memoryView(c, me, it) }
        TripView(tr.id, Cities.name(tr.city), tr.city, tr.startDate.toString(), tr.days, paceEn(tr.pace), tr.status.uppercase(),
            tr.version, plan, skipped, used)
    }

    private fun stopNote(s: SpotRow, date: LocalDate, arrive: String): String? {
        val dp = s.bestTime?.daypart
        if (dp == "日落") Sunset.sunsetMinutes(s.lat, s.lng, date)?.let { return "日落 %02d:%02d".format(it / 60, it % 60) }
        if (s.kind == "美食") return if ((Rules.parseHhmm(arrive) ?: 0) < 900) "午饭" else "晚饭"
        if (s.status == "pending") return "店名待确认"
        if (dp == "夜景") return "看夜景"
        if (dp == "日出") return "看日出"
        return null
    }

    // ------------------------------------------------------------------ 存档

    /** 库里 mode 只存 4 个字（walk/driv/tran），对外还原成契约里的 walk/drive/transit */
    private fun modeName(m: String) = when (m) { "driv" -> "drive"; "walk" -> "walk"; else -> "transit" }

    private val questions = listOf("favorite", "skip", "pace", "next")

    private fun question(c: Connection, key: String, tr: TripRow): ArchiveQuestion {
        val names = c.query("select s.name from trip_stop ts join spot s on s.id = ts.spot_id where ts.trip_id = ? and ts.version = ? order by ts.day, ts.seq",
            tr.id, tr.version) { it.getString(1) }
        return when (key) {
            "favorite" -> ArchiveQuestion(key, "这趟最喜欢哪一站？", names.take(3))
            "skip" -> ArchiveQuestion(key, "有没有哪一站下次不想去了？", names.take(3) + "都挺好")
            "pace" -> ArchiveQuestion(key, "这次节奏怎么样？", listOf("刚刚好", "有点赶，走太多了", "太松了"))
            else -> ArchiveQuestion("next", "下次出门，想让小岛记住点什么？", listOf("早上起不来，第一站别太早", "想多留点时间吃饭", "日落一定要等"))
        }
    }

    fun archive(uid: Long, tripId: Long): ArchiveView = sql.tx { c -> archiveView(c, me(c, uid), tripId) }

    private fun archiveView(c: Connection, me: Me, tripId: Long): ArchiveView {
        val tr = tripRows(c, me.spaceId).firstOrNull { it.id == tripId } ?: throw notFound("没有这个行程")
        val answers = c.query("select q_key, answer from archive_answer where trip_id = ? and user_id = ? order by created_at",
            tripId, me.userId) { it.getString(1) to it.getString(2) }.toMap()
        val mems = c.query("""select id, scope, member_id, kind, value, text, source_type, source_ref, recorded_at from memory
            where space_id = ? and source_ref like ? and deleted_at is null""", me.spaceId, "archive:$tripId:%") { memRow(it) }
        val turns = questions.filter { it in answers }.map { k ->
            ArchiveTurn(k, question(c, k, tr).text, answers.getValue(k), archiveReplies["$tripId:${me.userId}:$k"] ?: "记下啦",
                mems.filter { it.sourceRef == "archive:$tripId:$k" }.map { memoryView(c, me, it) })
        }
        val nextKey = questions.firstOrNull { it !in answers }
        return ArchiveView(tripId, Cities.name(tr.city), turns, nextKey?.let { question(c, it, tr) }, nextKey == null)
    }

    suspend fun answerArchive(uid: Long, tripId: Long, req: ArchiveAnswerRequest): ArchiveView {
        val me = me(uid)
        val key = req.key
        if (key !in questions) throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "没有这一问")
        val (tr, maxDaySteps, stopNames) = sql.tx { c ->
            val tr = tripRows(c, me.spaceId).firstOrNull { it.id == tripId } ?: throw notFound("没有这个行程")
            if (tr.status == "planned") throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "这趟还没出发，回来再存档吧")
            val steps = c.query("select coalesce(max(s), 0) from (select sum(steps_est) s from trip_stop where trip_id = ? and version = ? group by day) x",
                tripId, tr.version) { it.getInt(1) }.first()
            val names = c.query("select s.name from trip_stop ts join spot s on s.id = ts.spot_id where ts.trip_id = ? and ts.version = ? order by ts.day, ts.seq",
                tripId, tr.version) { it.getString(1) }
            Triple(tr, steps, names)
        }
        val qText = sql.tx { c -> question(c, key, tr).text }
        // 1) 大模型抽 0–2 条；2) 规则补齐并定值
        val drafts = extractMemories("刚从${Cities.name(tr.city)}回来存档。站点：${stopNames.joinToString("、")}。问题：$qText", req.answer).toMutableList()
        if (key == "pace" && Rules.paceTooMuch(req.answer) && drafts.none { it.kind == MemoryKind.STEP_CAP }) drafts += DraftMemory(MemoryKind.STEP_CAP, "both", "")
        if (Rules.startTimeFrom(req.answer) != null && drafts.none { it.kind == MemoryKind.START_TIME }) drafts += DraftMemory(MemoryKind.START_TIME, "both", "")
        val finals = drafts
            .filter { !(it.kind == MemoryKind.STEP_CAP && key == "pace" && !Rules.paceTooMuch(req.answer)) }
            .map { d -> val (v, t) = ruleValue(d.kind, req.answer, d.text, maxDaySteps); Triple(d, v, t) }
            .filter { it.third.isNotBlank() }
            .filter { it.first.kind !in setOf(MemoryKind.STEP_CAP, MemoryKind.START_TIME) || it.second != null }
            .sortedByDescending { it.first.kind in setOf(MemoryKind.STEP_CAP, MemoryKind.START_TIME) }
            .distinctBy { it.first.kind }.take(2)
        val start = finals.firstOrNull { it.first.kind == MemoryKind.START_TIME }
        val cap = finals.firstOrNull { it.first.kind == MemoryKind.STEP_CAP }
        val template = when {
            start != null -> "记下啦，下次第一站排在 ${start.third.removePrefix("第一站别早于 ")}以后"
            cap != null -> "记下啦，下次一天控制在 ${cap.third.removePrefix("一天别超过 ")}以内"
            finals.isNotEmpty() -> "记下啦，${finals.first().third}"
            key == "favorite" -> "记下啦，这趟最爱是${req.answer.take(10)}"
            key == "skip" && finals.isEmpty() -> "好，这几站下次还能排"
            else -> "好，这趟存下了"
        }.take(25)
        // 没记下新东西的回应用固定句，不再交给大模型改写
        val reply = if (start != null || cap != null || finals.isEmpty()) template else Copy.rewrite(
            task = "存档时用户回答了一个问题，回应一句。",
            facts = "问题：$qText；回答：${req.answer}；记下的：${finals.joinToString("、") { it.third }.ifBlank { "无" }}",
            template = template, maxLen = 25,
            good = "记下啦，下次第一站排在 10 点以后。", bad = "好的！我已经帮你记住了这个偏好，下次规划时会参考哦~",
        )
        return sql.tx { c ->
            c.exec("""insert into archive_answer (trip_id, user_id, q_key, answer) values (?, ?, ?, ?)
                on conflict (trip_id, user_id, q_key) do update set answer = excluded.answer, created_at = now()""", tripId, uid, key, req.answer.take(200))
            c.exec("update memory set deleted_at = now() where space_id = ? and source_ref = ? and deleted_at is null",
                me.spaceId, "archive:$tripId:$key")
            finals.forEach { (d, v, t) -> addMemory(c, me.spaceId, d.scope, uid, d.kind, v, t, "archive", "archive:$tripId:$key") }
            archiveReplies["$tripId:$uid:$key"] = reply
            val view = archiveView(c, me, tripId)
            if (view.done && tr.status != "archived") {
                c.exec("update trip set status = 'archived' where id = ?", tripId)
                c.exec("update spot set visited_at = now() where id in (select spot_id from trip_stop where trip_id = ? and version = ?) and visited_at is null", tripId, tr.version)
            }
            view
        }
    }

    // ------------------------------------------------------------------ 记忆

    fun memories(uid: Long): List<MemoryView> = sql.tx { c ->
        val me = me(c, uid)
        activeMemories(c, me.spaceId).sortedByDescending { it.recordedAt }.map { memoryView(c, me, it) }
    }

    fun deleteMemory(uid: Long, id: Long) = sql.tx { c ->
        val me = me(c, uid)
        val n = c.exec("update memory set deleted_at = now() where id = ? and space_id = ? and deleted_at is null", id, me.spaceId)
        if (n == 0) throw notFound("这条记忆已经删了")
    }
}
