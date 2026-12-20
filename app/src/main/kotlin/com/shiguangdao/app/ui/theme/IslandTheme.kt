package com.shiguangdao.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiguangdao.app.R

/**
 * 拾光岛视觉规范（12-20 夜定，跟 logo 走：蜡笔手绘、温暖、两个人）。
 * - 颜色从 logo 取样；绿和黄只做填色与插画，文字一律墨橄榄。
 * - 字体只用寒蝉圆黑体（ChillRoundGothic，OFL-1.1）Regular / Bold 两个字重。
 * - 界面平整：卡片 24dp 大圆角、无描边、极淡暖色阴影；按钮胶囊形；蜡笔颗粒只在插画、头像、图钉、空状态。
 * 角色配色：余淮 = 深山绿（logo 左边深绿笑脸），耿耿 = 浅山绿（logo 右边浅绿眨眼），两人都想去 = 阳光黄。
 */
object Island {
    val Cream = Color(0xFFFEF9EF)        // 底色
    val Paper = Color(0xFFFFFDF8)        // 卡片
    val CreamDeep = Color(0xFFF6EEDC)    // 次级底、输入框、分隔
    val Ink = Color(0xFF3F4522)          // 正文墨橄榄
    val InkSoft = Color(0xFF6F7350)      // 次要文字
    val InkFaint = Color(0xFFA4A586)     // 占位、禁用
    val MountainDeep = Color(0xFFA3C45C) // 余淮
    val MountainLight = Color(0xFFDDE48A) // 耿耿
    val Sun = Color(0xFFFCC848)          // 都想去、强调
    val Blush = Color(0xFFF7B98A)        // 腮红橘：提醒、存档
    val Sea = Color(0xFF8FCBEE)          // 海蓝：行程、出行
    val Shadow = Color(0x1A8A6A2E)       // 极淡暖色阴影

    /** 头像 / 图钉配色：avatar = light（耿耿）| dark（余淮） */
    fun personColor(avatar: String): Color = if (avatar == "dark") MountainDeep else MountainLight

    /** want = me | partner | both；meAvatar 是当前登录的人的 avatar */
    fun wantColor(want: String, meAvatar: String): Color = when (want) {
        "both" -> Sun
        "me" -> personColor(meAvatar)
        else -> personColor(if (meAvatar == "dark") "light" else "dark")
    }
}

val ChillRound = FontFamily(
    Font(R.font.chill_round_regular, FontWeight.Normal),
    Font(R.font.chill_round_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = (size * 1.45f).toInt(), color: Color = Island.Ink) =
    TextStyle(fontFamily = ChillRound, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, color = color)

val IslandTypography = Typography(
    displaySmall = style(28, FontWeight.Bold, 36),   // 问候“Hi，耿耿”
    headlineSmall = style(22, FontWeight.Bold, 30),  // 页标题、主卡问题
    titleLarge = style(19, FontWeight.Bold, 26),
    titleMedium = style(16, FontWeight.Bold, 22),    // 卡片标题
    titleSmall = style(14, FontWeight.Bold, 20),
    bodyLarge = style(16),
    bodyMedium = style(14),                          // 正文
    bodySmall = style(12, color = Island.InkSoft),   // 来源、时间
    labelLarge = style(15, FontWeight.Bold),         // 按钮
    labelMedium = style(13, FontWeight.Bold),        // 胶囊、标签
    labelSmall = style(11, FontWeight.Bold),
)

val IslandShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),   // 卡片
    large = RoundedCornerShape(28.dp),    // 主卡、底部弹层
    extraLarge = RoundedCornerShape(32.dp),
)

/** 胶囊按钮与输入框 */
val Pill = RoundedCornerShape(50)

private val IslandColors = lightColorScheme(
    primary = Island.Ink,
    onPrimary = Island.Cream,
    primaryContainer = Island.MountainLight,
    onPrimaryContainer = Island.Ink,
    secondary = Island.MountainDeep,
    onSecondary = Island.Ink,
    secondaryContainer = Island.CreamDeep,
    onSecondaryContainer = Island.Ink,
    tertiary = Island.Sun,
    onTertiary = Island.Ink,
    background = Island.Cream,
    onBackground = Island.Ink,
    surface = Island.Cream,
    onSurface = Island.Ink,
    surfaceVariant = Island.CreamDeep,
    onSurfaceVariant = Island.InkSoft,
    surfaceContainer = Island.Paper,
    surfaceContainerLow = Island.Paper,
    surfaceContainerHigh = Island.Paper,
    outline = Island.InkFaint,
    outlineVariant = Island.CreamDeep,
    error = Color(0xFFC0563A),
)

@Composable
fun IslandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = IslandColors, typography = IslandTypography, shapes = IslandShapes, content = content)
}
