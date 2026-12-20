package com.shiguangdao.server.recognition

import com.shiguangdao.server.amap.Amap
import com.shiguangdao.server.amap.AmapPoi
import com.shiguangdao.server.llm.Qwen
import com.shiguangdao.server.llm.Qwen.i
import com.shiguangdao.server.llm.Qwen.list
import com.shiguangdao.server.llm.Qwen.s
import com.shiguangdao.shared.BestTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** 大模型抽出的地点 */
data class ExtractedPlace(
    val name: String,
    val city: String?,
    val kind: String,
    val dish: String?,
    val how: String?,
    val bestTime: BestTime?,
    /** 名字是否是具体的店名/地名（“珠江路上的排骨店”不是） */
    val specific: Boolean,
)

/** 落点后的地点：confirmed 有唯一 POI；pending 带候选（名字不具体） */
data class LocatedPlace(
    val place: ExtractedPlace,
    val poi: AmapPoi,
    val status: String,
    val candidates: List<AmapPoi>,
)

/**
 * 识别流程（链接与截图共用）：分享文字 + 读得到的正文/截图 → 大模型严格 schema 抽地点 → 高德落点。
 * 大模型只抽原文里出现的地点，不补充、不推荐。
 */
object PlacePipeline {

    private val placeSchema: JsonObject = Qwen.obj(
        "places" to Qwen.arr(
            Qwen.obj(
                "name" to Qwen.str(30),
                "city" to Qwen.strOrNull(),
                "kind" to Qwen.enum("机位", "街区", "景区", "美食", "玩"),
                "dish" to Qwen.strOrNull(),
                "how" to Qwen.strOrNull(),
                "specific" to buildJsonObject { put("type", "boolean") },
                "best_time" to Qwen.obj(
                    "months" to Qwen.arr(buildJsonObject { put("type", "integer") }),
                    "daypart" to Qwen.enum("日出", "上午", "下午", "傍晚", "日落", "夜景", null),
                ),
            ),
            maxItems = 20,
        ),
    )

    private const val SYSTEM = """你从小红书笔记里抽取地点，只抽原文明确写出的地点，不补充、不推荐、不猜。
字段：
- name：地点名，照原文写（如“维多利亚港”“南京博物院”“新街口”）。店名没写出来时，用“路名+菜名”描述（如“珠江路松子红烧排骨”）。
- city：地点所在城市（如“香港”“南京”“西安”“渭南”），原文看不出写 null。
- kind：机位（拍照点）| 街区（适合逛的街道、片区、商圈）| 景区（景点、博物馆、山）| 美食（店、小吃）| 玩（乐园、娱乐）。
- dish：美食写推荐菜，其余 null。how：原文写到的位置提示（如“北大街地铁站附近”“珠江路上”），没有写 null。
- specific：name 是具体的店名或地名时 true；只是“某路上的某家店”时 false。
- best_time：原文写到的最佳月份和时段（日出/上午/下午/傍晚/日落/夜景），没写就 months=[]、daypart=null。
没有明确地点就返回空数组。只看“地点”，不要把“香港”“南京”这种城市本身当地点。"""

    suspend fun extract(text: String, images: List<String> = emptyList()): List<ExtractedPlace> {
        val out = Qwen.structured(SYSTEM, text, "places", placeSchema, images)
        return out.list("places").mapNotNull { p ->
            val name = p.s("name") ?: return@mapNotNull null
            val bt = p["best_time"] as? JsonObject
            val months = (bt?.get("months") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }
                ?.filter { it in 1..12 } ?: emptyList()
            val daypart = bt?.s("daypart")
            ExtractedPlace(
                name = name.take(30),
                city = p.s("city"),
                kind = p.s("kind") ?: "景区",
                dish = p.s("dish")?.take(40),
                how = p.s("how")?.take(30),
                bestTime = if (months.isEmpty() && daypart == null) null else BestTime(months, daypart),
                specific = (p["specific"] as? JsonPrimitive)?.contentOrNull?.toBoolean() ?: true,
            )
        }
    }

    /** 高德落点：名字具体取第一个 POI；不具体按“路名+菜名”搜，给前 3 个候选，状态 pending */
    suspend fun locate(place: ExtractedPlace, cityHint: String?): LocatedPlace? {
        val region = place.city ?: cityHint ?: return null
        return if (place.specific) {
            // “隆记肉夹馍（二府街店）”这类带分店名的，高德提示接口要拆成“店名 街名”才搜得到
            val bare = place.name.replace(Regex("""[（(].*?[)）]"""), "").trim()
            val branch = Regex("""[（(](.+?)[)）]""").find(place.name)?.groupValues?.get(1)?.removeSuffix("店")
            val tries = listOfNotNull(place.name, branch?.let { "$bare $it" }, bare.takeIf { it != place.name }).distinct()
            // 高德按关键词会返回同类别家（搜“隆记肉夹馍”给“张记肉夹馍”），名字里要带上店名前两个字才算
            val brand = bare.take(2)
            var pois = emptyList<com.shiguangdao.server.amap.AmapPoi>()
            var loose = emptyList<com.shiguangdao.server.amap.AmapPoi>()
            var exact = true
            for ((i, kw) in tries.withIndex()) {
                val got = Amap.placeText(kw, region)
                // 分店名查到的那条街先留着：店对不上时至少把点落在这条街上
                branch?.let { b -> got.filter { it.name.contains(b) } }?.takeIf { it.isNotEmpty() && loose.isEmpty() }?.let { loose = it }
                pois = got.filter { it.name.contains(brand) }
                if (pois.isNotEmpty()) { exact = i < 2 || branch == null; break }
                if (loose.isEmpty() && i == tries.lastIndex) loose = got
            }
            if (pois.isEmpty()) {
                // 都对不上店名：落到候选第一个，标待确认
                if (loose.isEmpty()) return null
                return LocatedPlace(place, loose.first(), "pending", loose.take(3))
            }
            val poi = pois.first()
            // 笔记写了分店所在的街：店离那条街超过 2 公里就不是这家，点落在街上，标待确认
            val street = branch?.let { b -> Amap.placeText("$bare $b", region).let { got -> got.firstOrNull { it.name == b } ?: got.firstOrNull { it.name.contains(b) } } }
            if (street != null && Amap.straightMeters(poi.lng, poi.lat, street.lng, street.lat) > 2000) {
                return LocatedPlace(place, street, "pending", (listOf(street) + pois).take(3))
            }
            // 分店对不上、只按店名搜到的，标待确认，让用户在候选里挑
            if (exact) LocatedPlace(place, poi, "confirmed", emptyList()) else LocatedPlace(place, poi, "pending", pois.take(3))
        } else {
            val kw = listOfNotNull(place.how?.removeSuffix("上")?.removeSuffix("附近"), place.dish ?: place.name).joinToString(" ")
            val pois = Amap.placeText(kw, region).take(3)
            val first = pois.firstOrNull() ?: return null
            LocatedPlace(place, first, "pending", pois)
        }
    }

    /** 分享文字里去掉短链和“复制口令”尾巴，留标题 + 正文开头 */
    fun shareText(raw: String): String = raw.replace(Regex("""https?://\S+.*$"""), "").trim()

    /** 抽取输入：笔记正文（标题、正文、标签）为主，分享文字和用户留言作补充 */
    fun extractionInput(note: NoteBody?, share: String?, wish: String?): String = buildString {
        if (note != null && note.hasText) {
            note.title?.let { append("笔记标题：").append(it).append('\n') }
            note.desc?.let { append("笔记正文：").append(it.take(3000)).append('\n') }
            if (note.tags.isNotEmpty()) append("标签：").append(note.tags.joinToString(" ")).append('\n')
            note.ipLocation?.let { append("作者 IP 属地：").append(it).append('\n') }
        }
        if (!share.isNullOrBlank()) append("分享文字：").append(shareText(share).take(500)).append('\n')
        if (!wish.isNullOrBlank()) append("用户留言：").append(wish).append('\n')
        if (note?.imageUrls?.isNotEmpty() == true) append("（附笔记配图，图上写的地点也要抽）\n")
    }

    @Suppress("unused")
    private fun JsonObject.intList(k: String) = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }
    @Suppress("unused")
    private fun JsonObject.int(k: String) = i(k)
}
