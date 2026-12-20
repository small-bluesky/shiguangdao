package com.shiguangdao.app.savelink

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shiguangdao.app.demo.DemoTyper
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.recognize.CheckMark
import com.shiguangdao.app.recognize.IslandCard
import com.shiguangdao.app.recognize.IslandTopBar
import com.shiguangdao.app.recognize.PhotoIcon
import com.shiguangdao.app.recognize.PillButton
import com.shiguangdao.app.recognize.SoftPillButton
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.shared.XhsLink

/**
 * 从粘贴的文字里取小红书短链。
 * 剪贴板入口走 XhsLink.extract（要求带“小红书”三个字）；这里是用户自己粘贴，光一条短链也认。
 */
internal fun pickShortLink(text: String): String? {
    val raw = XhsLink.extract(text) ?: SHORT_LINK.find(text)?.value ?: return null
    return if (raw.startsWith("http")) raw else "https://$raw"
}

private val SHORT_LINK = Regex("""(?:https?://)?xhslink\.(?:com|cn)/[a-z]/[A-Za-z0-9]+""")

/** 输入页：粘贴链接、可选一句留言、选截图 */
@Composable
fun SaveLinkScreen(
    text: String,
    onText: (String) -> Unit,
    wish: String,
    onWish: (String) -> Unit,
    onRead: (link: String) -> Unit,
    onPickScreenshots: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val link = pickShortLink(text)
    Column(
        modifier
            .fillMaxSize()
            .background(Island.Cream)
            .imePadding(),
    ) {
        IslandTopBar(title = "存一个想去的地方", onClose = onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IslandCard(Modifier.fillMaxWidth()) {
                Field(text, onText, placeholder = "粘贴小红书链接", minHeight = 110)
                if (link != null && text.trim() != link) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CheckMark(color = Island.InkSoft)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            link.removePrefix("https://").removePrefix("http://"),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Field(wish, onWish, placeholder = "想说一句？（比如：想去看日落）", minHeight = 0)
            }
            Image(
                painterResource(R.drawable.island_hero),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 36.dp)
                    .width(190.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton("读一读", onClick = { link?.let(onRead) }, enabled = link != null, modifier = Modifier.fillMaxWidth())
            SoftPillButton("选截图", onPickScreenshots, Modifier.fillMaxWidth(), icon = { PhotoIcon() })
        }
    }
}

@Composable
private fun Field(value: String, onValue: (String) -> Unit, placeholder: String, minHeight: Int, singleLine: Boolean = false) {
    val style = MaterialTheme.typography.bodyLarge
    // 外部改了文字（录演示逐字打入）时光标跟到末尾
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(value)
    val emit by rememberUpdatedState(onValue)
    if (focused) {
        LaunchedEffect(Unit) {
            DemoTyper.text.collect { s ->
                var cur = latest
                var i = 0
                while (i < s.length) {
                    val n = Character.charCount(s.codePointAt(i))
                    cur += s.substring(i, i + n)
                    emit(cur)
                    i += n
                    delay(90)
                }
            }
        }
    }
    BasicTextField(
        value = field,
        onValueChange = {
            field = it
            if (it.text != value) onValue(it.text)
        },
        textStyle = style,
        singleLine = singleLine,
        cursorBrush = SolidColor(Island.Ink),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Island.CreamDeep)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, style = style, color = Island.InkFaint)
                inner()
            }
        },
    )
}
