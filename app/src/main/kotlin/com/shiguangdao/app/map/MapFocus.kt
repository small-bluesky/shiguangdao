package com.shiguangdao.app.map

/**
 * 刚存进来的地点 id。存链接成功后写入，地图下次加载时飞到它所在的城市并打开卡片，用过即清。
 * 地图和存链接在宿主里是两个页面，这里不经过宿主传参，MapScreen 的签名不用改。
 */
object MapFocus {
    @Volatile
    var justSaved: List<Long> = emptyList()
}
