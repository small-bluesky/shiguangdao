package com.shiguangdao.app.demo

import android.content.Context
import android.util.Log
import com.amap.api.services.core.AMapException
import com.amap.api.services.poisearch.PoiSearchV2
import com.shiguangdao.app.map.AmapSetup
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * 只在 debug 包：用 App 的高德 Android key 查 POI（Web 接口境外日配额用完时补缓存）。
 * spec 形如 "香港|筷子记;香港|星光大道"，逐个关键词查，不带 city 参数查、按城市名过滤后每词取前 3 个，结果按行写进 logcat（tag SGD_POI），
 * 每行一个 JSON：{"key","items":[{id,name,lng,lat,adcode,cityName,type,adname}]}，查完写一行 {"done":n}。
 * 由 DemoReceiver 的 poi 参数触发：adb shell am broadcast -a com.shiguangdao.app.DEMO -p com.shiguangdao.app --es poi "香港|筷子记;..."
 */
object AmapPoiProbe {
    private const val TAG = "SGD_POI"

    fun run(context: Context, spec: String) {
        val app = context.applicationContext
        AmapSetup.ensurePrivacy(app)
        val keys = spec.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        thread(name = "sgd-poi") {
            keys.forEach { key ->
                val parts = key.split('|', limit = 2)
                val city = if (parts.size == 2) parts[0] else ""
                val word = parts.last()
                val line = JSONObject().put("key", key)
                try {
                    // 带 city=香港 会记到账号的境外日配额（1800）；不带 city 查，再按城市名过滤，效果等同 cityLimit
                    val pois = search(app, word, city).ifEmpty { if (city.isEmpty()) emptyList() else search(app, "$city $word", city) }
                    val items = JSONArray()
                    pois.take(3).forEach { p ->
                        items.put(
                            JSONObject()
                                .put("id", p.poiId)
                                .put("name", p.title)
                                .put("lng", p.latLonPoint?.longitude)
                                .put("lat", p.latLonPoint?.latitude)
                                .put("adcode", p.adCode?.toIntOrNull() ?: JSONObject.NULL)
                                .put("cityName", p.cityName)
                                .put("type", p.typeCode)
                                .put("adname", p.adName),
                        )
                    }
                    line.put("items", items)
                } catch (e: AMapException) {
                    line.put("error", "${e.errorCode} ${e.errorMessage}")
                } catch (e: Exception) {
                    line.put("error", e.toString())
                }
                Log.i(TAG, line.toString())
                Thread.sleep(250)
            }
            Log.i(TAG, JSONObject().put("done", keys.size).toString())
        }
    }

    private fun search(app: Context, keyword: String, city: String): List<com.amap.api.services.core.PoiItemV2> {
        val q = PoiSearchV2.Query(keyword, "", "")
        q.setPageSize(if (city.isEmpty()) 3 else 20)
        q.setPageNum(1)
        val all = PoiSearchV2(app, q).searchPOI()?.pois.orEmpty()
        return if (city.isEmpty()) all else all.filter { it.cityName?.contains(city) == true || it.provinceName?.contains(city) == true }
    }
}
