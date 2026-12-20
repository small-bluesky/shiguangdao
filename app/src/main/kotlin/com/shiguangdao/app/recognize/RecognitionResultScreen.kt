package com.shiguangdao.app.recognize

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.shared.DemoSession
import com.shiguangdao.shared.RecognitionPlace
import com.shiguangdao.shared.RecognitionResult

/** 结果页的勾选状态：placeIndex → 选中的候选（非 pending 的地点候选为 null） */
data class PlaceChoice(val checked: Boolean, val candidate: Int? = null)

fun defaultChoices(result: RecognitionResult): Map<Int, PlaceChoice> =
    result.places.withIndex().associate { (i, p) ->
        i to PlaceChoice(checked = p.tag == "new", candidate = if (p.status == "pending" && p.candidates.isNotEmpty()) 0 else null)
    }

@Composable
fun RecognitionResultScreen(
    result: RecognitionResult,
    session: DemoSession?,
    choices: Map<Int, PlaceChoice>,
    onChoice: (Int, PlaceChoice) -> Unit,
    saving: Boolean,
    saveError: String?,
    onSave: () -> Unit,
    onScreenshot: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = choices.values.count { it.checked }
    Column(modifier.fillMaxSize().background(Island.Cream)) {
        IslandTopBar(title = "读到 ${result.places.size} 个地方", onClose = onClose)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    if (!result.title.isNullOrBlank()) {
                        Text(result.title!!, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val by = listOfNotNull(result.author?.let { "@$it" }, result.publishedOn).joinToString(" · ")
                    if (by.isNotBlank()) Text(by, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (result.partial) {
                item { PartialBanner(onScreenshot) }
            }
            itemsIndexed(result.places) { i, place ->
                val choice = choices[i] ?: PlaceChoice(false)
                PlaceRow(place, choice, session, onChoice = { onChoice(i, it) })
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(Island.Cream)
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            if (saveError != null) {
                Text(saveError, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
            }
            PillButton(
                text = if (saving) "在存…" else "存进来（$count）",
                onClick = onSave,
                enabled = count > 0 && !saving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PartialBanner(onScreenshot: () -> Unit) {
    IslandCard(Modifier.fillMaxWidth()) {
        Text("这篇没读全，截个图补一下吧", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        SoftPillButton("选截图", onScreenshot, icon = { PhotoIcon() })
    }
}

@Composable
private fun PlaceRow(place: RecognitionPlace, choice: PlaceChoice, session: DemoSession?, onChoice: (PlaceChoice) -> Unit) {
    IslandCard(
        Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = { onChoice(choice.copy(checked = !choice.checked)) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(choice.checked)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(place.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(place.kind, place.city).joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(8.dp))
            val (label, fill) = tagOf(place.tag, session)
            TagPill(label, fill)
        }
        if (!place.dish.isNullOrBlank()) {
            Text(place.dish!!, style = MaterialTheme.typography.bodyMedium, color = Island.InkSoft, modifier = Modifier.padding(start = 40.dp, top = 8.dp))
        }
        if (place.status == "pending" && place.candidates.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("是哪一个？", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 40.dp))
            place.candidates.forEachIndexed { ci, cand ->
                Row(
                    Modifier
                        .padding(start = 34.dp, top = 4.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onChoice(choice.copy(checked = true, candidate = ci)) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Radio(choice.candidate == ci)
                    Spacer(Modifier.width(10.dp))
                    Text(cand, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Radio(on: Boolean) {
    Box(
        Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(Island.CreamDeep),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(Island.Ink))
    }
}

/** 标签：新的 / 你存过 / 对方名字存过 / 两人都想去 */
private fun tagOf(tag: String, session: DemoSession?) = when (tag) {
    "mine" -> "你存过" to Island.personColor(session?.me?.avatar ?: "light")
    "partner" -> "${session?.partner?.name ?: "对方"}存过" to Island.personColor(session?.partner?.avatar ?: "dark")
    "both" -> "两人都想去" to Island.Sun
    else -> "新的" to Island.CreamDeep
}

/** 整页读不全：没有地点，只给截图补 */
@Composable
fun PartialScreen(onScreenshot: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    CenterNote(
        title = "这篇没读全，截个图补一下吧",
        button = "选截图",
        onButton = onScreenshot,
        onClose = onClose,
        modifier = modifier,
        icon = { PhotoIcon(color = Island.Cream) },
    )
}

/** 出错：一句话 + 重试 */
@Composable
fun ErrorScreen(message: String, onRetry: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    CenterNote(title = message, button = "再试一次", onButton = onRetry, onClose = onClose, modifier = modifier)
}

/** 存好了 */
@Composable
fun SavedScreen(count: Int, onDone: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    CenterNote(title = "存好啦，$count 个地方", button = "去地图看看", onButton = onDone, onClose = onClose, modifier = modifier)
}

@Composable
private fun CenterNote(
    title: String,
    button: String,
    onButton: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxSize().background(Island.Cream)) {
        IslandTopBar(title = "", onClose = onClose)
        Spacer(Modifier.weight(0.7f))
        Image(
            painterResource(R.drawable.island_hero),
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterHorizontally).width(200.dp),
        )
        Spacer(Modifier.height(28.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        )
        Spacer(Modifier.height(28.dp))
        PillButton(button, onButton, Modifier.align(Alignment.CenterHorizontally).width(220.dp), icon = icon)
        Spacer(Modifier.weight(1f))
    }
}
