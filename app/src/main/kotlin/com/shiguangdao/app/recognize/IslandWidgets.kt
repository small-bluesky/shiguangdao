package com.shiguangdao.app.recognize

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shiguangdao.app.ui.theme.Island
import com.shiguangdao.app.ui.theme.Pill

/**
 * 地图与存链接共用的小部件（岛的样式）：
 * 卡片 24dp 圆角、无描边、极淡暖色阴影；按钮胶囊形；图标圆头线性。
 */

/** 极淡暖色阴影 */
internal fun Modifier.warmShadow(shape: androidx.compose.ui.graphics.Shape, elevation: Dp = 10.dp): Modifier =
    this.shadow(elevation, shape, clip = false, ambientColor = Island.Shadow, spotColor = Island.Shadow)

@Composable
internal fun IslandCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .warmShadow(shape)
            .clip(shape)
            .background(Island.Paper)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** 主按钮：墨橄榄底、奶油字的胶囊 */
@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fill: Color = Island.Ink,
    textColor: Color = Island.Cream,
    icon: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .height(52.dp)
            .clip(Pill)
            .background(if (enabled) fill else Island.CreamDeep)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) {
            icon()
            Box(Modifier.size(8.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) textColor else Island.InkFaint,
            textAlign = TextAlign.Center,
        )
    }
}

/** 次按钮：奶油深底、墨字的胶囊 */
@Composable
internal fun SoftPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: (@Composable () -> Unit)? = null) =
    PillButton(text, onClick, modifier, fill = Island.CreamDeep, textColor = Island.Ink, icon = icon)

/** 小标签胶囊 */
@Composable
internal fun TagPill(text: String, fill: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Island.Ink,
        modifier = modifier
            .clip(Pill)
            .background(fill)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

/** 圆头线性图标：关闭 */
@Composable
internal fun CloseIcon(modifier: Modifier = Modifier, color: Color = Island.Ink) {
    Canvas(modifier.size(20.dp)) {
        val s = 2.2.dp.toPx()
        val p = size.width * 0.22f
        drawLine(color, Offset(p, p), Offset(size.width - p, size.height - p), s, StrokeCap.Round)
        drawLine(color, Offset(size.width - p, p), Offset(p, size.height - p), s, StrokeCap.Round)
    }
}

/** 圆头线性图标：图片（截图） */
@Composable
internal fun PhotoIcon(modifier: Modifier = Modifier, color: Color = Island.Ink) {
    Canvas(modifier.size(20.dp)) {
        val s = 2.dp.toPx()
        val w = size.width
        drawRoundRect(
            color,
            topLeft = Offset(w * 0.1f, w * 0.18f),
            size = androidx.compose.ui.geometry.Size(w * 0.8f, w * 0.64f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.14f),
            style = Stroke(s, cap = StrokeCap.Round),
        )
        drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.34f, w * 0.38f))
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.18f, w * 0.72f)
            lineTo(w * 0.42f, w * 0.5f)
            lineTo(w * 0.58f, w * 0.62f)
            lineTo(w * 0.7f, w * 0.52f)
            lineTo(w * 0.84f, w * 0.66f)
        }
        drawPath(path, color, style = Stroke(s, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** 圆头线性图标：勾 */
@Composable
internal fun CheckMark(modifier: Modifier = Modifier, color: Color = Island.Ink) {
    Canvas(modifier.size(14.dp)) {
        val w = size.width
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.15f, w * 0.52f)
            lineTo(w * 0.42f, w * 0.78f)
            lineTo(w * 0.88f, w * 0.24f)
        }
        drawPath(path, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** 圆形勾选框：选中时阳光黄填色 + 墨勾，未选时奶油深圈 */
@Composable
internal fun RoundCheck(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (checked) Island.Sun else Island.CreamDeep),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) CheckMark()
    }
}

/** 顶栏：左关闭 + 标题 */
@Composable
internal fun IslandTopBar(title: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { CloseIcon() }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp))
    }
}
