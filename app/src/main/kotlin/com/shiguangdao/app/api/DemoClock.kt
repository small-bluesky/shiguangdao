package com.shiguangdao.app.api

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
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
/**
 * 当前位置：先看系统缓存的最后位置；没有就现取一次（最多等 4 秒）。
 * 只用 ACCESS_COARSE/FINE_LOCATION，没授权返回 null。返回 经度 to 纬度。
 */
object DeviceLocation {
    private fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

    fun last(context: Context): Pair<Double, Double>? {
        if (!granted(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (_: SecurityException) { null } catch (_: IllegalArgumentException) { null }
            if (loc != null) return loc.longitude to loc.latitude
        }
        return null
    }

    suspend fun current(context: Context): Pair<Double, Double>? {
        last(context)?.let { return it }
        if (!granted(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = providers.firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        return withTimeoutOrNull(4000) {
            suspendCancellableCoroutine { cont ->
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        val cancel = CancellationSignal()
                        cont.invokeOnCancellation { cancel.cancel() }
                        lm.getCurrentLocation(provider, cancel, context.mainExecutor) { loc ->
                            if (cont.isActive) cont.resume(loc?.let { it.longitude to it.latitude })
                        }
                    } else {
                        val listener = object : LocationListener {
                            override fun onLocationChanged(loc: Location) {
                                if (cont.isActive) cont.resume(loc.longitude to loc.latitude)
                            }
                            @Deprecated("API < 29") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                            override fun onProviderEnabled(p: String) {}
                            override fun onProviderDisabled(p: String) {}
                        }
                        cont.invokeOnCancellation { lm.removeUpdates(listener) }
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    }
                } catch (_: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }
}
