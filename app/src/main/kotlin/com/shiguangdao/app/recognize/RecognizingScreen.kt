package com.shiguangdao.app.recognize

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.R
import com.shiguangdao.app.ui.theme.Island

/** 等待页：两座小山轻轻晃，下面三步随轮询推进 */
@Composable
fun RecognizingScreen(round: Int, isScreenshot: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bob")
    val bob by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "bob")

    Column(modifier.fillMaxSize().background(Island.Cream)) {
        IslandTopBar(title = "", onClose = onClose)
        Spacer(Modifier.weight(0.6f))
        Image(
            painterResource(R.drawable.island_hero),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(230.dp)
                .graphicsLayer {
                    translationY = -10.dp.toPx() * bob
                    rotationZ = (bob - 0.5f) * 3f
                },
        )
        Spacer(Modifier.height(28.dp))
        Text(
            if (isScreenshot) "小岛在看截图…" else "小岛在读这篇笔记…",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val current = (round / 2).coerceAtMost(POLL_STEPS.lastIndex)
            POLL_STEPS.forEachIndexed { i, step ->
                StepLine(step, done = i < current, active = i == current)
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun StepLine(text: String, done: Boolean, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    when {
                        done -> Island.MountainLight
                        active -> Island.Sun
                        else -> Island.CreamDeep
                    },
                ),
            contentAlignment = Alignment.Center,
        ) { if (done) CheckMark(Modifier.size(12.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (done || active) Island.Ink else Island.InkFaint,
        )
    }
}
