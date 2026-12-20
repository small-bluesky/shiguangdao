package com.shiguangdao.app.api

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.shiguangdao.app.BuildConfig
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 全 App 唯一的“现在”：旅途中判断、问小岛带的 now 都从这里取。
 * debug 包优先读系统属性 debug.sgd.now（adb shell setprop debug.sgd.now 2027-01-01T13:10），没设就用本机时间。
 */
object DemoClock {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    fun now(): LocalDateTime {
        if (BuildConfig.DEBUG) {
            val v = runCatching {
                Class.forName("android.os.SystemProperties")
                    .getMethod("get", String::class.java)
                    .invoke(null, "debug.sgd.now") as String
            }.getOrNull()
            if (!v.isNullOrBlank()) runCatching { return LocalDateTime.parse(v.trim()) }
        }
        return LocalDateTime.now()
    }

    /** 发给服务端的格式：2027-01-01T13:10 */
    fun nowString(): String = now().format(fmt)
}

/** 当前位置：LocationManager 的 lastKnownLocation（GPS 优先，其次 network）；没权限或没定位返回 null */
object DeviceLocation {
    fun last(context: Context): Pair<Double, Double>? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (_: SecurityException) { null } catch (_: IllegalArgumentException) { null }
            if (loc != null) return loc.longitude to loc.latitude
        }
        return null
    }
}
