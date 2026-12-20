package com.shiguangdao.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shiguangdao.app.demo.DemoTyper
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.api.ApiError
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.theme.Pill
import com.shiguangdao.shared.MemoryView
import java.time.LocalDate
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/*
 * 全 App 共用的岛风格小件：卡片、胶囊按钮、chip、头像、子页面骨架、聊天气泡、输入条、加载与出错。
 * 规范：卡片 24dp 大圆角、无描边、极淡暖色阴影；按钮和输入框胶囊形；文字一律墨橄榄。
 */

/** 卡片：Paper 底、大圆角、极淡暖色阴影、无描边 */
@Composable
fun IslandCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = Island.Paper,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .shadow(elevation = 6.dp, shape = shape, ambientColor = Island.Shadow, spotColor = Island.Shadow)
            .clip(shape)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** 胶囊按钮：filled = 浅山绿填色；否则次级底色 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    small: Boolean = false,
) {
    val bg = when {
        !enabled -> Island.CreamDeep
        filled -> Island.MountainLight
        else -> Island.CreamDeep
    }
    Box(
        modifier
            .clip(Pill)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 22.dp, vertical = if (small) 7.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = if (enabled) Island.Ink else Island.InkFaint,
            maxLines = 1,
        )
    }
}

/** 快捷问题、选项 chip：胶囊、次级底色 */
@Composable
fun IslandChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false) {
    Box(
        modifier
            .clip(Pill)
            .background(if (selected) Island.MountainLight else Island.CreamDeep)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = Island.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 人物头像：avatar = light（耿耿）| dark（余淮） */
@Composable
fun PersonAvatar(avatar: String, size: Dp, modifier: Modifier = Modifier, ring: Boolean = false) {
    Image(
        painter = painterResource(if (avatar == "dark") R.drawable.avatar_yuhuai else R.drawable.avatar_gengeng),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(if (ring) Modifier.border(2.dp, Island.Cream, CircleShape) else Modifier)
            .background(Island.CreamDeep, CircleShape),
    )
}

/** 小岛头像（聊天气泡左侧） */
@Composable
fun IslandAvatar(size: Dp = 32.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Island.Paper), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.island_logo), contentDescription = null, modifier = Modifier.size(size - 4.dp))
    }
}

/** 子页面骨架：顶部返回 + 标题，底部可放输入条或按钮 */
@Composable
fun SubPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomBar: (@Composable () -> Unit)? = null,
    /** 标题旁的小号灰字，如“AI 生成”（小岛对话页的合规标识，每页一处） */
    titleNote: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(Island.Cream).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = Island.Ink)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            titleNote?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = Island.InkFaint)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth(), content = content)
        if (bottomBar != null) {
            Box(Modifier.fillMaxWidth().background(Island.Cream).navigationBarsPadding().imePadding()) { bottomBar() }
        } else {
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

/** 小岛说的话：左侧小 logo + Paper 卡片 */
@Composable
fun IslandBubble(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Row(modifier.fillMaxWidth().padding(end = 36.dp), verticalAlignment = Alignment.Top) {
        IslandAvatar()
        Spacer(Modifier.width(8.dp))
        IslandCard(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            content = content,
        )
    }
}

@Composable
fun IslandTextBubble(text: String, modifier: Modifier = Modifier) {
    IslandBubble(modifier) { Text(text, style = MaterialTheme.typography.bodyLarge) }
}

/** 用户说的话：右侧浅山绿底 */
@Composable
fun UserBubble(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 56.dp), horizontalArrangement = Arrangement.End) {
        Box(
            Modifier
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 6.dp, bottomEnd = 22.dp, bottomStart = 22.dp))
                .background(Island.MountainLight)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) { Text(text, style = MaterialTheme.typography.bodyLarge) }
    }
}

/** 等待：“小岛在想…” */
@Composable
fun ThinkingBubble(text: String = "小岛在想…") {
    IslandBubble {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), color = Island.MountainDeep, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
        }
    }
}

/** 出错气泡：写清原因 + 重试 */
@Composable
fun ErrorBubble(message: String, onRetry: () -> Unit) {
    IslandBubble {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        PillButton("重试", onRetry, small = true)
    }
}

/** 记忆小条：“记住了：…（来源）”/“小岛记下了：…” */
@Composable
fun MemoryStrip(prefix: String, memory: MemoryView, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier
            .padding(start = 40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Island.CreamDeep)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(Island.Sun))
        Spacer(Modifier.width(8.dp))
        Column {
            Text("$prefix${memory.text}", style = MaterialTheme.typography.bodyMedium)
            Text(memory.source, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** 底部输入条：胶囊输入框 + 发送 */
@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    // 录演示：输入框有焦点时，接 adb 广播来的中文，一个字一个字打进来（约 90ms 一个）
    var focused by remember { mutableStateOf(false) }
    val currentValue by rememberUpdatedState(value)
    // 内部用 TextFieldValue：外部改了文字（演示打字、发送后清空）时光标跟到末尾
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val focusManager = LocalFocusManager.current
    val send = { onSend(); focusManager.clearFocus() }
    val currentOnChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        DemoTyper.text.collect { s ->
            var acc = currentValue
            for (ch in s) {
                acc += ch
                currentOnChange(acc)
                delay(90)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(Pill)
                .background(Island.Paper)
                .shadow(0.dp, Pill)
                .padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            BasicTextField(
                value = field,
                onValueChange = { field = it; if (it.text != value) onValueChange(it.text) },
                textStyle = MaterialTheme.typography.bodyLarge,
                cursorBrush = SolidColor(Island.Ink),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (enabled && value.isNotBlank()) send() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 22.dp)
                    .onFocusChanged { focused = it.isFocused }
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Island.InkFaint, maxLines = 1)
                    inner()
                },
            )
        }
        Spacer(Modifier.width(10.dp))
        val canSend = enabled && value.isNotBlank()
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (canSend) Island.MountainLight else Island.CreamDeep)
                .clickable(enabled = canSend, onClick = send),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "发送", tint = if (canSend) Island.Ink else Island.InkFaint)
        }
    }
}

/** 整页加载：奶油底 + logo */
@Composable
fun LoadingPage(text: String? = null) {
    Column(
        Modifier.fillMaxSize().background(Island.Cream),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.island_logo), contentDescription = null, modifier = Modifier.size(120.dp))
        if (text != null) {
            Spacer(Modifier.height(16.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft)
        }
    }
}

/** 整页出错：原因 + 重试 */
@Composable
fun ErrorPage(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Island.Cream).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.island_logo), contentDescription = null, modifier = Modifier.size(96.dp))
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = 320.dp))
        Spacer(Modifier.height(20.dp))
        PillButton("重试", onRetry)
    }
}

/** 小节标题 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(vertical = 4.dp))
}

/** 圆形色点 */
@Composable
fun Dot(color: Color, size: Dp = 10.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

/** 胶囊小标签（记忆类型等） */
@Composable
fun TagPill(text: String, color: Color = Island.CreamDeep) {
    Surface(shape = Pill, color = color) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

// —— 文案工具 ——

/** 把异常写成人话：连不上 / 超时 / 服务返回错误 */
fun errorText(e: Throwable): String = when {
    e is ApiError -> e.message?.takeIf { it.isNotBlank() && it.length <= 60 && !it.trimStart().startsWith("{") && !it.trimStart().startsWith("<") }
        ?.let { "小岛出错了：$it" } ?: "小岛出错了（${e.status}），再试一次"
    e.javaClass.simpleName.contains("Timeout", ignoreCase = true) -> "小岛想太久了，再试一次"
    e is java.io.IOException || e.cause is java.io.IOException -> "连不上小岛，检查下网络再试"
    else -> "出错了：${e.message ?: e.javaClass.simpleName}"
}

/** "2027-01-01" → "1月1日" */
fun monthDay(date: String): String = runCatching {
    val d = LocalDate.parse(date); "${d.monthValue}月${d.dayOfMonth}日"
}.getOrDefault(date)

/** "2027-01-01" → "周五" */
fun weekday(date: String): String = runCatching {
    LocalDate.parse(date).dayOfWeek.getDisplayName(JTextStyle.SHORT, Locale.CHINA).replace("星期", "周")
}.getOrDefault("")

fun paceLabel(pace: String): String = when (pace) {
    "EASY" -> "轻松"
    "INTENSE" -> "紧凑"
    else -> "正常"
}

fun modeLabel(mode: String): String = when (mode) {
    "walk" -> "步行"
    "drive" -> "打车"
    "transit" -> "公交地铁"
    else -> mode
}

/** 12000 → "12,000" */
fun thousands(n: Int): String = "%,d".format(n)

/** avatar → 登录用的 who */
fun whoOf(avatar: String): String = if (avatar == "dark") "yuhuai" else "gengeng"
