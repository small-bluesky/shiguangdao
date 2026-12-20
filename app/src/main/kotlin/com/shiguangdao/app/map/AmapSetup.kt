package com.shiguangdao.app.map

import android.content.Context
import com.amap.api.maps.MapsInitializer
import com.amap.api.services.core.ServiceSettings

/**
 * 高德隐私合规：MapView 创建前必须先调（技术文档 §3.2，顺序错了地图白屏）。
 * 顺序照 privacy/AmapPrivacyInitializer.kt 注释：地图 show → 地图 agree → 搜索 show → 搜索 agree。
 * 地图页只在用户点过隐私协议“同意”之后才出现，所以这里传 true。
 */
internal object AmapSetup {
    @Volatile private var done = false

    fun ensurePrivacy(context: Context) {
        if (done) return
        val app = context.applicationContext
        MapsInitializer.updatePrivacyShow(app, true, true)
        MapsInitializer.updatePrivacyAgree(app, true)
        ServiceSettings.updatePrivacyShow(app, true, true)
        ServiceSettings.updatePrivacyAgree(app, true)
        done = true
    }
}
