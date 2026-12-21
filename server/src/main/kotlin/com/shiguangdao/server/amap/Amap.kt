package com.shiguangdao.server.amap

import kotlinx.serialization.Serializable
import java.io.File

import com.shiguangdao.server.config.Keys
import com.shiguangdao.server.config.Paths
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 高德落点结果 */
@Serializable
data class AmapPoi(
    val id: String,
    val name: String,
    val lng: Double,
    val lat: Double,
    val adcode: Int,
    val cityName: String,
    val type: String,
) {
    /** 城市级 adcode：港澳取 810000/820000，其余取前 4 位 + 00 */
    val cityAdcode: Int get() = if (adcode / 10000 in setOf(81, 82)) (adcode / 10000) * 10000 else (adcode / 100) * 100
    val city: String get() = cityName.removeSuffix("特别行政区").removeSuffix("市")
}

/** 一段路程 */
@Serializable
data class AmapLeg(val meters: Int, val seconds: Int, val mode: String, val estimated: Boolean = false)

class AmapError(val info: String, path: String) : RuntimeException("高德接口 $path 出错：$info")

@Serializable
private data class AmapDisk(val places: Map<String, List<AmapPoi>> = emptyMap(), val legs: Map<String, AmapLeg> = emptyMap())

/**
 * 高德 Web 服务。
 * - 落点：先查本地缓存 tools/amap_cache.json，再查 App 用 Android SDK 查好的 tools/amap_sdk_cache.json，都没有才请求：
 *   内地 v5/place/text；港澳 v3/assistant/inputtips 不带城市（带 city=香港 会报境外配额 10045），回来按城市名筛。
 * - 路程：v3/distance 批量；境外区域（香港等）该接口无权限（20011），按点对走 v3/direction/walking 与 v3/direction/driving。
 * 全局串行限速；结果落盘缓存到 tools/amap_cache.json，同一查询只花一次配额。
 */
object Amap {
    private val http = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = 15_000; connectTimeoutMillis = 10_000 }
        expectSuccess = false
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val gate = Mutex()
    @Volatile private var lastCall = 0L
    private const val MIN_GAP_MS = 350L

    private val diskFile: File get() = File(System.getProperty("sgd.amapCache") ?: File(Paths.tools(), "amap_cache.json").path)
    private val placeCache = ConcurrentHashMap<String, List<AmapPoi>>()
    private val legCache = ConcurrentHashMap<String, AmapLeg>()

    init {
        runCatching {
            if (diskFile.isFile) {
                val d = json.decodeFromString(AmapDisk.serializer(), diskFile.readText(Charsets.UTF_8))
                placeCache.putAll(d.places); legCache.putAll(d.legs)
            }
        }.onFailure { System.err.println("[Amap] 缓存文件读不了：${it.message}") }
    }

    @Synchronized private fun persist() {
        runCatching {
            diskFile.parentFile?.mkdirs()
            // 演示服务和建种子可能同时在跑：先并上盘里别的进程新写的，再整体写回
            if (diskFile.isFile) runCatching { json.decodeFromString(AmapDisk.serializer(), diskFile.readText(Charsets.UTF_8)) }.getOrNull()?.let { d ->
                d.places.forEach { (k, v) -> placeCache.putIfAbsent(k, v) }
                d.legs.forEach { (k, v) -> legCache.putIfAbsent(k, v) }
            }
            val tmp = File(diskFile.path + ".tmp")
            tmp.writeText(json.encodeToString(AmapDisk.serializer(), AmapDisk(HashMap(placeCache), HashMap(legCache))), Charsets.UTF_8)
            java.nio.file.Files.move(tmp.toPath(), diskFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }.onFailure { System.err.println("[Amap] 缓存写不了：${it.message}") }
    }

    private suspend fun getJson(path: String, params: Map<String, String>): JsonObject {
        val key = Keys.require(Keys.AMAP_WEB)
        repeat(3) { attempt ->
            val text = gate.withLock {
                val wait = lastCall + MIN_GAP_MS - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                lastCall = System.currentTimeMillis()
                http.get("https://restapi.amap.com$path") {
                    parameter("key", key)
                    params.forEach { (k, v) -> parameter(k, v) }
                }.bodyAsText()
            }
            val root = json.parseToJsonElement(text).jsonObject
            val status = root["status"]?.let { (it as JsonPrimitive).contentOrNull }
            if (status == "1") return root
            val info = root["info"]?.let { (it as JsonPrimitive).contentOrNull } ?: "未知"
            if (info.contains("QPS")) { delay(1000L * (attempt + 1)); return@repeat }
            throw AmapError(info, path)
        }
        throw AmapError("连续 QPS 超限", path)
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    /** 从“香港特别行政区油尖旺区”“陕西省西安市新城区”取城市名 */
    fun cityOf(district: String, region: String): String = when {
        district.startsWith("香港") -> "香港特别行政区"
        district.startsWith("澳门") -> "澳门特别行政区"
        else -> Regex("""^(?:.+?省|.+?自治区)?(.+?市)""").find(district)?.groupValues?.get(1)
            ?: Regex("""^(北京市|上海市|天津市|重庆市)""").find(district)?.value ?: region
    }

    private val sdkFile: File get() = File(System.getProperty("sgd.amapSdkCache") ?: File(Paths.tools(), "amap_sdk_cache.json").path)
    @Volatile private var sdkStamp = -1L
    @Volatile private var sdkCache: Map<String, List<AmapPoi>> = emptyMap()

    /** App 里高德 Android SDK 查好的点（境外配额另算），文件有更新就重读 */
    private fun sdkPlaces(): Map<String, List<AmapPoi>> {
        val f = sdkFile
        if (!f.isFile) return emptyMap()
        if (f.lastModified() != sdkStamp) {
            runCatching { json.decodeFromString(AmapDisk.serializer(), f.readText(Charsets.UTF_8)).places }
                .onSuccess { sdkCache = it; sdkStamp = f.lastModified() }
                .onFailure { System.err.println("[Amap] SDK 缓存读不了：${it.message}") }
        }
        return sdkCache
    }

    private fun isAbroad(region: String) = region.startsWith("香港") || region.startsWith("澳门")

    /** 缓存里找：先精确 key，再按名字包含关系（“旺角天桥”能命中“旺角”，“筷子记”能命中“筷子记(上环)”） */
    private fun fromCache(cache: Map<String, List<AmapPoi>>, keywords: String, region: String, fuzzy: Boolean): List<AmapPoi>? {
        cache["$region|$keywords"]?.filter { inCity(it, region) }?.takeIf { it.isNotEmpty() }?.let { return it }
        if (!fuzzy) return null
        val kw = keywords.replace(" ", "")
        return cache.entries.asSequence()
            .filter { it.key.startsWith("$region|") }
            .map { it.key.substringAfter('|').replace(" ", "") to it.value }
            .filter { (k, _) -> k.length >= 2 && (k.contains(kw) || kw.contains(k)) }
            .sortedByDescending { (k, _) -> k.length }
            .map { (_, v) -> v.filter { inCity(it, region) } }
            .firstOrNull { it.isNotEmpty() }
    }

    /** 关键字找 POI（限定城市）：本地缓存 → SDK 缓存 → Web 接口（内地 v5/place/text，港澳输入提示） */
    suspend fun placeText(keywords: String, region: String): List<AmapPoi> {
        val ck = "$region|$keywords"
        // 本地缓存只认原词；SDK 缓存的词是 App 那边按笔记写的，名字互相包含就算
        fromCache(placeCache, keywords, region, fuzzy = false)?.let { return it }
        fromCache(sdkPlaces(), keywords, region, fuzzy = true)?.let { return it }
        val pois = try {
            if (isAbroad(region)) inputTips(keywords, region) else placeV5(keywords, region)
        } catch (e: AmapError) {
            if (!e.info.contains("ABROAD")) throw e
            geocode(keywords, region)
        }
        // 配额紧时高德会静默回空，空结果不落盘
        if (pois.isNotEmpty()) { placeCache[ck] = pois; persist() }
        return pois.filter { inCity(it, region) }
    }

    private suspend fun placeV5(keywords: String, region: String): List<AmapPoi> {
        val root = getJson("/v5/place/text", mapOf("keywords" to keywords, "region" to region, "city_limit" to "true", "page_size" to "10"))
        return root["pois"]?.jsonArray?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val loc = o.str("location")?.split(",")?.takeIf { it.size == 2 } ?: return@mapNotNull null
            AmapPoi(
                id = o.str("id") ?: return@mapNotNull null, name = o.str("name") ?: return@mapNotNull null,
                lng = loc[0].toDouble(), lat = loc[1].toDouble(),
                adcode = o.str("adcode")?.toIntOrNull() ?: return@mapNotNull null,
                cityName = o.str("cityname")?.takeIf { it.isNotBlank() } ?: region, type = o.str("typecode") ?: "",
            )
        } ?: emptyList()
    }

    private suspend fun inputTips(keywords: String, region: String): List<AmapPoi> {
        // 境外配额按账号算，带 city=香港 就报 10045；不带城市查，回来再按城市名筛
        val root = getJson("/v3/assistant/inputtips", mapOf("keywords" to keywords, "datatype" to "poi"))
        return root["tips"]?.jsonArray?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val loc = o.str("location")?.split(",")?.takeIf { it.size == 2 } ?: return@mapNotNull null
            AmapPoi(
                id = o.str("id") ?: return@mapNotNull null,
                name = o.str("name") ?: return@mapNotNull null,
                lng = loc[0].toDouble(), lat = loc[1].toDouble(),
                adcode = o.str("adcode")?.toIntOrNull() ?: return@mapNotNull null,
                cityName = cityOf(o.str("district") ?: "", region),
                type = o.str("typecode") ?: "",
            )
        }?.take(10) ?: emptyList()
    }

    /** citylimit 对“香港”这类城市名不总生效，返回前再按城市筛一遍 */
    private fun inCity(p: AmapPoi, region: String): Boolean =
        p.cityName.startsWith(region.removeSuffix("特别行政区").removeSuffix("市"))

    /** 地理编码（输入提示的境外配额用完时用）：只认兴趣点、道路、商圈级别的结果 */
    private suspend fun geocode(keywords: String, region: String): List<AmapPoi> {
        val root = try { getJson("/v3/geocode/geo", mapOf("address" to keywords, "city" to region)) } catch (e: AmapError) {
            if (e.info.contains("DATA_ERROR")) return emptyList() else throw e
        }
        val ok = setOf("兴趣点", "热点商圈", "道路", "道路交叉路口", "门址", "门牌号", "村庄", "乡镇")
        return root["geocodes"]?.jsonArray?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if (o.str("level") !in ok) return@mapNotNull null
            val loc = o.str("location")?.split(",")?.takeIf { it.size == 2 } ?: return@mapNotNull null
            AmapPoi("geo:${o.str("location")}", keywords.take(30), loc[0].toDouble(), loc[1].toDouble(),
                o.str("adcode")?.toIntOrNull() ?: return@mapNotNull null,
                cityOf(o.str("formatted_address") ?: "", region), "geocode")
        }?.take(1) ?: emptyList()
    }

    /** 直线距离（米） */
    fun straightMeters(aLng: Double, aLat: Double, bLng: Double, bLat: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLng = Math.toRadians(bLng - aLng)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    data class Pt(val id: Long, val lng: Double, val lat: Double)

    /**
     * 路程矩阵：直线 2km 内按步行，否则按驾车。按终点分组批量走 v3/distance；
     * 该区域无权限（境外）时按点对走路径规划接口。结果按坐标对落盘缓存。
     */
    suspend fun matrix(points: List<Pt>): Map<Long, Map<Long, AmapLeg>> {
        val out = mutableMapOf<Long, MutableMap<Long, AmapLeg>>()
        for (dest in points) {
            val walkFrom = mutableListOf<Pt>()
            val driveFrom = mutableListOf<Pt>()
            for (o in points) {
                if (o.id == dest.id) continue
                val hit = legCache[legKey(o, dest)]
                if (hit != null) { out.getOrPut(o.id) { mutableMapOf() }[dest.id] = hit; continue }
                if (straightMeters(o.lng, o.lat, dest.lng, dest.lat) <= WALK_LIMIT_M) walkFrom += o else driveFrom += o
            }
            for ((group, mode) in listOf(walkFrom to "walk", driveFrom to "drive")) {
                for (batch in group.chunked(50)) {
                    val got = try { distanceBatch(batch, dest, mode) } catch (e: AmapError) {
                        if (!e.info.contains("ABROAD")) throw e
                        emptyMap()
                    }
                    // 批量接口没给的（境外无权限、配额用完）按点对补
                    val legs = batch.associateWith { o -> got[o] ?: route(o, dest, mode) }
                    legs.forEach { (origin, leg) ->
                        if (!leg.estimated) legCache[legKey(origin, dest)] = leg
                        out.getOrPut(origin.id) { mutableMapOf() }[dest.id] = leg
                    }
                    persist()
                }
            }
        }
        return out
    }

    private suspend fun distanceBatch(batch: List<Pt>, dest: Pt, mode: String): Map<Pt, AmapLeg> {
        val root = getJson("/v3/distance", mapOf(
            "origins" to batch.joinToString("|") { "${fmt(it.lng)},${fmt(it.lat)}" },
            "destination" to "${fmt(dest.lng)},${fmt(dest.lat)}",
            "type" to if (mode == "walk") "3" else "1",
        ))
        return root["results"]?.jsonArray?.mapNotNull { e ->
            val o = e.jsonObject
            val origin = batch.getOrNull((o.str("origin_id")?.toIntOrNull() ?: 1) - 1) ?: return@mapNotNull null
            val meters = o.str("distance")?.toIntOrNull() ?: return@mapNotNull null
            val secs = o.str("duration")?.toIntOrNull() ?: return@mapNotNull null
            origin to AmapLeg(meters, secs, mode)
        }?.toMap() ?: emptyMap()
    }

    /** 单个点对的路径规划（步行 / 驾车），取第一条路线的距离与时长 */
    private suspend fun route(o: Pt, d: Pt, mode: String): AmapLeg {
        val root = if (abroadRouteOut) return estimate(o, d, mode) else try { getJson(if (mode == "walk") "/v3/direction/walking" else "/v3/direction/driving", mapOf(
            "origin" to "${fmt(o.lng)},${fmt(o.lat)}", "destination" to "${fmt(d.lng)},${fmt(d.lat)}",
        )) } catch (e: AmapError) {
            if (!e.info.contains("ABROAD")) throw e
            abroadRouteOut = true
            return estimate(o, d, mode)
        }
        val path = root["route"]?.jsonObject?.get("paths")?.jsonArray?.firstOrNull()?.jsonObject
            ?: return estimate(o, d, mode)
        return AmapLeg(path.str("distance")?.toIntOrNull() ?: 0, path.str("duration")?.toIntOrNull() ?: 0, mode)
    }

    @Volatile private var abroadRouteOut = false

    /**
     * 路径规划的境外配额用完后，按直线距离估算：步行绕行系数 1.3、4.5 km/h；驾车绕行 1.4、市区 25 km/h 另加 5 分钟上下车。
     * 估算的路段不落盘，配额恢复后重新向高德要。
     */
    private fun estimate(o: Pt, d: Pt, mode: String): AmapLeg {
        val m = straightMeters(o.lng, o.lat, d.lng, d.lat)
        return if (mode == "walk") AmapLeg((m * 1.3).toInt(), (m * 1.3 / 1.25).toInt(), "walk", true)
        else AmapLeg((m * 1.4).toInt(), (m * 1.4 / 6.94).toInt() + 300, "drive", true)
    }

    const val WALK_LIMIT_M = 2000.0
    private fun fmt(v: Double) = "%.6f".format(v)
    private fun legKey(o: Pt, d: Pt) = "${fmt(o.lng)},${fmt(o.lat)}>${fmt(d.lng)},${fmt(d.lat)}"
}
