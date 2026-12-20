package com.shiguangdao.app.map

import android.os.Bundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.shiguangdao.app.R
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.recognize.IslandCard
import com.shiguangdao.app.recognize.TagPill
import com.shiguangdao.app.recognize.warmShadow
import com.shiguangdao.app.ui.theme.ChillRound
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.theme.Pill
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.MapView as IslandMap
import com.shiguangdao.shared.SpotPin

/**
 * 地图页：顶部“想去 · 去过 · 城市”统计，一排城市胶囊，高德 3D 地图上的小山图钉。
 * 点图钉弹出底部卡片；点城市镜头飞到该城的地点范围；初始镜头是地点最多的城市。
 */
@Composable
fun MapScreen(modifier: Modifier = Modifier) {
    val session by IslandApi.session.collectAsState()
    var data by remember { mutableStateOf<IslandMap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<SpotPin?>(null) }
    var lastShown by remember { mutableStateOf<SpotPin?>(null) }
    if (selected != null && selected != lastShown) lastShown = selected
    var focusCity by rememberSaveable { mutableStateOf<String?>(null) }
    // 每次点城市都要飞，哪怕点的是同一个：用序号触发
    var flyTick by remember { mutableStateOf(0) }

    LaunchedEffect(session?.token) {
        if (session == null) return@LaunchedEffect
        error = null
        try {
            val m = IslandApi.spots()
            data = m
            val fresh = MapFocus.justSaved.let { ids -> m.spots.firstOrNull { it.id in ids } }
            MapFocus.justSaved = emptyList()
            if (fresh != null) {
                focusCity = fresh.city
                selected = fresh
            } else if (focusCity == null || m.spots.none { it.city == focusCity }) {
                focusCity = m.spots.groupingBy { it.city }.eachCount().maxByOrNull { it.value }?.key
            }
            flyTick++
        } catch (e: Exception) {
            android.util.Log.w("Shiguangdao.Map", "spots 失败", e)
            error = "没连上小岛，过会儿再看"
        }
    }

    val cityCounts = remember(data) {
        data?.spots?.groupingBy { it.city }?.eachCount()?.entries?.sortedByDescending { it.value }?.map { it.key to it.value }
            ?: emptyList()
    }

    Box(modifier.fillMaxSize().background(Island.Cream).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            StatsHeader(data, session)
            if (cityCounts.isNotEmpty()) {
                CityChips(cityCounts, focusCity) { city ->
                    focusCity = city
                    selected = null
                    flyTick++
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
            ) {
                AmapPins(
                    spots = data?.spots ?: emptyList(),
                    meAvatar = session?.me?.avatar ?: "light",
                    focusCity = focusCity,
                    flyTick = flyTick,
                    onPin = { selected = it },
                    onBlank = { selected = null },
                    modifier = Modifier.fillMaxSize(),
                )
                val note = error ?: if (data?.spots?.isEmpty() == true) "还没存地方，去小红书复制一条链接试试" else null
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(16.dp)
                            .clip(Pill)
                            .background(Island.Paper)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = selected != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            // 收起动画期间 selected 已是 null，用最后一次的卡片内容
            val spot = selected ?: lastShown
            if (spot != null && session != null) SpotCard(spot, session!!, onClose = { selected = null })
        }
    }
}

/** 顶部统计：数字大而粗，是两个人的成就感来源 */
@Composable
private fun StatsHeader(data: IslandMap?, session: DemoSession?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val s = data?.stats
            val num = SpanStyle(fontFamily = ChillRound, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Island.Ink)
            val label = SpanStyle(fontFamily = ChillRound, fontSize = 15.sp, color = Island.InkSoft)
            val dot = SpanStyle(fontFamily = ChillRound, fontSize = 15.sp, color = Island.InkFaint)
            Text(
                buildAnnotatedString {
                    withStyle(label) { append("想去 ") }
                    withStyle(num) { append(s?.want?.toString() ?: "–") }
                    withStyle(dot) { append("  ·  ") }
                    withStyle(label) { append("去过 ") }
                    withStyle(num) { append(s?.visited?.toString() ?: "–") }
                    withStyle(dot) { append("  ·  ") }
                    withStyle(num) { append(s?.cities?.toString() ?: "–") }
                    withStyle(label) { append(" 座城市") }
                },
                maxLines = 1,
            )
        }
        if (session != null) {
            // 两个人的头像叠在一起
            Box(Modifier.width(66.dp).height(40.dp)) {
                AvatarDot(session.partner.avatar, Modifier.align(Alignment.CenterEnd))
                AvatarDot(session.me.avatar, Modifier.align(Alignment.CenterStart))
            }
        }
    }
}

@Composable
private fun AvatarDot(avatar: String, modifier: Modifier = Modifier) {
    Image(
        painterResource(if (avatar == "dark") R.drawable.avatar_yuhuai else R.drawable.avatar_gengeng),
        contentDescription = null,
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Island.Paper)
            .padding(2.dp),
    )
}

@Composable
private fun CityChips(cities: List<Pair<String, Int>>, focus: String?, onPick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(cities, key = { it.first }) { (city, count) ->
            val on = city == focus
            Row(
                Modifier
                    .warmShadow(Pill, if (on) 0.dp else 6.dp)
                    .clip(Pill)
                    .background(if (on) Island.Sun else Island.Paper)
                    .clickable { onPick(city) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(city, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(6.dp))
                Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = Island.InkSoft)
            }
        }
    }
}

/** 高德 3D MapView：生命周期跟随宿主，状态存进 rememberSaveable 的 Bundle */
@Composable
private fun AmapPins(
    spots: List<SpotPin>,
    meAvatar: String,
    focusCity: String?,
    flyTick: Int,
    onPin: (SpotPin) -> Unit,
    onBlank: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val savedState = rememberSaveable { Bundle() }
    val onPinNow by rememberUpdatedState(onPin)
    val onBlankNow by rememberUpdatedState(onBlank)

    val mapView = remember {
        AmapSetup.ensurePrivacy(context)
        MapView(context).apply {
            onCreate(savedState)
            map.apply {
                setMapType(AMap.MAP_TYPE_NORMAL)
                uiSettings.setZoomControlsEnabled(false)
                uiSettings.setRotateGesturesEnabled(false)
                uiSettings.setTiltGesturesEnabled(false)
                uiSettings.setCompassEnabled(false)
                uiSettings.setScaleControlsEnabled(false)
                showBuildings(false)
            }
        }
    }
    var mapLoaded by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onSaveInstanceState(savedState)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        mapView.map.setOnMapLoadedListener { mapLoaded = true }
        mapView.map.setOnMarkerClickListener { marker ->
            (marker.`object` as? SpotPin)?.let { onPinNow(it) }
            true
        }
        mapView.map.setOnMapClickListener { onBlankNow() }
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onSaveInstanceState(savedState)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            mapView.onDestroy()
        }
    }

    // 图钉：数据一变就重画
    LaunchedEffect(spots, meAvatar) {
        val map = mapView.map
        map.clear(true)
        spots.sortedBy { it.visited.not() }.forEach { s ->
            val fill = Island.wantColor(s.want, meAvatar)
            val marker = map.addMarker(
                MarkerOptions()
                    .position(LatLng(s.lat, s.lng))
                    .icon(BitmapDescriptorFactory.fromBitmap(PinBitmaps.pin(fill, s.visited, density)))
                    .anchor(PinBitmaps.ANCHOR_X, PinBitmaps.ANCHOR_Y)
                    .zIndex(if (s.visited) 1f else 2f),
            )
            marker.`object` = s
        }
    }

    // 镜头：地图加载完 + 有数据后，飞到选中城市的地点范围
    LaunchedEffect(flyTick, mapLoaded) {
        if (!mapLoaded) return@LaunchedEffect
        val inCity = spots.filter { it.city == focusCity }.ifEmpty { return@LaunchedEffect }
        val update = if (inCity.size == 1) {
            CameraUpdateFactory.newLatLngZoom(LatLng(inCity[0].lat, inCity[0].lng), 14f)
        } else {
            val b = LatLngBounds.Builder()
            inCity.forEach { b.include(LatLng(it.lat, it.lng)) }
            CameraUpdateFactory.newLatLngBounds(b.build(), (64 * density).toInt())
        }
        mapView.map.animateCamera(update, 700L, null)
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

/** 点图钉弹出的底部卡片 */
@Composable
private fun SpotCard(spot: SpotPin, session: DemoSession, onClose: () -> Unit) {
    val wantText = when (spot.want) {
        "both" -> "两人都想去"
        "me" -> "${session.me.name}想去"
        else -> "${session.partner.name}想去"
    }
    val fill = Island.wantColor(spot.want, session.me.avatar).let { if (spot.visited) PinBitmaps.visitedTint(it) else it }
    IslandCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .clickable(onClick = onClose),
        padding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(fill))
            Spacer(Modifier.width(10.dp))
            Text(
                spot.name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (spot.visited) TagPill("去过了", Island.CreamDeep)
        }
        Spacer(Modifier.height(6.dp))
        Text("${spot.kind} · ${spot.city}", style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
        Spacer(Modifier.height(12.dp))
        TagPill(wantText, fill, Modifier.offset(x = (-1).dp))
        if (!spot.sourceTitle.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text("来自笔记", style = MaterialTheme.typography.bodySmall)
            Text(spot.sourceTitle!!, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        if (!spot.wish.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Island.Cream)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text("“${spot.wish}”", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
