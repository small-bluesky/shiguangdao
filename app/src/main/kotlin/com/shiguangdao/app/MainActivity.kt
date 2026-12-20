package com.shiguangdao.app

import android.content.Intent
import android.os.Bundle
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.api.DeviceLocation
import com.shiguangdao.app.api.IslandApi
import com.shiguangdao.app.archive.ArchiveScreen
import com.shiguangdao.app.ask.AskHolder
import com.shiguangdao.app.ask.AskScreen
import com.shiguangdao.app.clipboard.ClipLifecycleObserver
import com.shiguangdao.app.home.HomeScreen
import com.shiguangdao.app.map.MapScreen
import com.shiguangdao.app.me.MeScreen
import com.shiguangdao.app.me.TripsListScreen
import com.shiguangdao.app.memory.MemoryScreen
import com.shiguangdao.app.privacy.PrivacyConsentScreen
import com.shiguangdao.app.savelink.SaveLinkFlow
import com.shiguangdao.app.trip.TripHolder
import com.shiguangdao.app.trip.TripScreen
import com.shiguangdao.app.ui.ErrorPage
import com.shiguangdao.app.ui.LoadingPage
import com.shiguangdao.app.ui.errorText
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.theme.IslandTheme
import com.shiguangdao.app.ui.whoOf
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.HomeView
import kotlinx.coroutines.launch

/**
 * 单 Activity 入口。
 * 未同意隐私政策 → 隐私协议页（不初始化任何 SDK）；同意后自动以耿耿登录，进底栏三 Tab。
 * 系统分享（ACTION_SEND）进来的文字走存链接流程。
 */
class MainActivity : ComponentActivity() {
    private val sharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 键盘弹起时缩小内容区，聊天输入条跟着上移
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val gate = (application as ShiguangdaoApp).privacyGate
        sharedText.value = extractSharedText(intent)
        setContent {
            IslandTheme {
                var agreed by remember { mutableStateOf(gate.isAgreed()) }
                Box(Modifier.fillMaxSize().background(Island.Cream)) {
                    if (agreed) {
                        IslandRoot(sharedText)
                    } else {
                        Box(Modifier.statusBarsPadding()) {
                            PrivacyConsentScreen(
                                onAgree = { gate.agree(); agreed = true },
                                onDecline = { finish() },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractSharedText(intent)?.let { sharedText.value = it }
    }

    private fun extractSharedText(intent: Intent?): String? =
        intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)
            ?.takeIf { it.isNotBlank() }
}

/** 启动：登录（默认耿耿），加载时奶油底 + logo，连不上写原因 + 重试 */
@Composable
private fun IslandRoot(sharedText: MutableState<String?>) {
    var who by remember { mutableStateOf("gengeng") }
    var attempt by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val session by IslandApi.session.collectAsState()

    LaunchedEffect(who, attempt) {
        if (session != null) return@LaunchedEffect
        error = null
        try {
            IslandApi.login(who)
        } catch (e: Exception) {
            error = errorText(e)
        }
    }

    val s = session
    when {
        s != null -> key(s.userId) { MainShell(s, sharedText) }
        error != null -> ErrorPage(error!!) { attempt++ }
        else -> LoadingPage()
    }
}

/** 子页面：压在底栏之上，系统返回键逐层退回 */
private sealed interface Route {
    /** fromTrip：从行程页“旅途中”进来时，改好安排后回到这一页 */
    class Ask(val holder: AskHolder, val fromTrip: TripHolder? = null) : Route
    class Trip(val holder: TripHolder) : Route
    class Archive(val tripId: Long) : Route
    data object Memories : Route
    data object Trips : Route
    class SaveLink(val initialText: String?) : Route
}

private enum class Tab(val label: String, val icon: ImageVector) {
    GO("出发", Icons.Outlined.Home),
    MAP("地图", Icons.Outlined.Place),
    ME("我的", Icons.Outlined.Person),
}

@Composable
private fun MainShell(session: DemoSession, sharedText: MutableState<String?>) {
    val context = LocalContext.current
    val app = context.applicationContext as ShiguangdaoApp
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Route>() }
    var tab by remember { mutableStateOf(Tab.GO) }
    var home by remember { mutableStateOf<HomeView?>(null) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var homeKey by remember { mutableIntStateOf(0) }
    var switching by remember { mutableStateOf(false) }
    var clipLink by remember { mutableStateOf(ClipLifecycleObserver.currentHint.get()) }

    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    // 回到底栏时重载首页（存档、删记忆后条数和卡片会变）
    LaunchedEffect(homeKey, stack.isEmpty()) {
        if (stack.isNotEmpty()) return@LaunchedEffect
        try {
            home = IslandApi.home()
            homeError = null
        } catch (e: Exception) {
            if (home == null) homeError = errorText(e)
        }
    }

    // 剪贴板：Android 10 起只有拿到焦点才读得到，所以窗口获得焦点时再读一次（同一条只提示一次）
    val view = LocalView.current
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                app.clipboardObserver.onForeground()?.let { ClipLifecycleObserver.currentHint.set(it) }
                clipLink = ClipLifecycleObserver.currentHint.get()
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }

    // 系统分享进来的文字 → 存链接
    LaunchedEffect(sharedText.value) {
        sharedText.value?.let {
            push(Route.SaveLink(it))
            sharedText.value = null
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && tab != Tab.GO) { tab = Tab.GO }

    fun openSaveLink(text: String?) {
        if (text != null && text == clipLink) {
            ClipLifecycleObserver.currentHint.set(null)
            clipLink = null
        }
        push(Route.SaveLink(text))
    }

    val top = stack.lastOrNull()
    if (top == null) {
        Scaffold(
            containerColor = Island.Cream,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                NavigationBar(containerColor = Island.Cream, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Island.Ink,
                                selectedTextColor = Island.Ink,
                                unselectedIconColor = Island.InkSoft,
                                unselectedTextColor = Island.InkSoft,
                                indicatorColor = Island.MountainLight,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            val m = Modifier.padding(padding)
            when (tab) {
                Tab.GO -> HomeScreen(
                    session = session,
                    home = home,
                    error = homeError,
                    onRetry = { homeError = null; homeKey++ },
                    clipLink = clipLink,
                    onAsk = { text, send -> push(Route.Ask(AskHolder(text, autoSend = send, focusInput = !send))) },
                    onOpenMemories = { push(Route.Memories) },
                    onSaveLink = { openSaveLink(it) },
                    onCard = { card ->
                        when (card.kind) {
                            "trip" -> card.tripId?.let { push(Route.Trip(TripHolder(it, null))) }
                            "archive" -> card.tripId?.let { push(Route.Archive(it)) }
                            else -> push(Route.Ask(AskHolder(card.ask ?: card.title, autoSend = true, focusInput = false)))
                        }
                    },
                    modifier = m,
                )
                Tab.MAP -> MapScreen(m)
                Tab.ME -> MeScreen(
                    session = session,
                    onOpenMemories = { push(Route.Memories) },
                    onOpenTrips = { push(Route.Trips) },
                    onSwitch = {
                        if (!switching) {
                            switching = true
                            scope.launch {
                                try {
                                    // 登录成功后 session 换人，外层 key(userId) 让整个界面和数据重载
                                    IslandApi.login(whoOf(session.partner.avatar))
                                } catch (e: Exception) {
                                    Toast.makeText(context, errorText(e), Toast.LENGTH_SHORT).show()
                                    switching = false
                                }
                            }
                        }
                    },
                    switching = switching,
                    modifier = m,
                )
            }
        }
    } else {
        when (top) {
            is Route.Ask -> AskScreen(
                holder = top.holder,
                onBack = { pop() },
                onOpenTrip = { push(Route.Trip(TripHolder(it.id, it))) },
                onOpenMemories = { push(Route.Memories) },
                onTripAdjusted = { newTrip ->
                    val back = top.fromTrip
                    if (back != null) {
                        pop()
                        back.refresh(newTrip)
                    } else if (newTrip != null) {
                        push(Route.Trip(TripHolder(newTrip.id, newTrip)))
                    }
                },
            )
            is Route.Trip -> TripScreen(
                holder = top.holder,
                meAvatar = session.me.avatar,
                onBack = { pop() },
                onAskInTrip = {
                    val appCtx = context.applicationContext
                    push(
                        Route.Ask(
                            AskHolder(null, autoSend = false, focusInput = true, tripId = top.holder.tripId, locate = { DeviceLocation.current(appCtx) }),
                            fromTrip = top.holder,
                        ),
                    )
                },
            )
            is Route.Archive -> ArchiveScreen(
                tripId = top.tripId,
                onBack = { pop() },
                onOpenMemories = { push(Route.Memories) },
            )
            Route.Memories -> MemoryScreen(session = session, onBack = { pop() })
            Route.Trips -> TripsListScreen(onBack = { pop() }, onOpenTrip = { push(Route.Trip(TripHolder(it, null))) })
            is Route.SaveLink -> Box(Modifier.fillMaxSize().background(Island.Cream).statusBarsPadding()) {
                SaveLinkFlow(
                    initialText = top.initialText,
                    onClose = { pop() },
                    onSaved = { pop(); homeKey++; tab = Tab.MAP },  // 存好后到地图看新存的点
                )
            }
        }
    }
}

