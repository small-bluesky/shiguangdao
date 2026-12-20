package com.shiguangdao.app.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.shiguangdao.app.ui.theme.Island

/**
 * 地图图钉：代码画的“小山”，跟 logo 的两座山同一个形。
 * 圆顶山身 + 底下一个小尖指向地点（锚点在尖上），白色细描边，山上两颗小眼睛。
 * 去过的：颜色降饱和，右上角加一个白底小勾。
 */
internal object PinBitmaps {
    private val cache = HashMap<String, Bitmap>()

    /** 去过的降低饱和度：往奶油灰里拉一半 */
    fun visitedTint(c: Color): Color = lerp(c, Color(0xFFD9D6C6), 0.55f)

    fun pin(fill: Color, visited: Boolean, density: Float): Bitmap {
        val key = "${fill.toArgb()}-$visited-$density"
        return cache.getOrPut(key) { draw(if (visited) visitedTint(fill) else fill, visited, density) }
    }

    private fun draw(fill: Color, visited: Boolean, d: Float): Bitmap {
        val w = (44 * d).toInt()
        val h = (46 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = 2.2f * d
        val left = 4 * d
        val right = 36 * d
        val top = 8 * d
        val base = 34 * d
        val cx = (left + right) / 2

        // 山身：圆顶 + 平底，底部中间伸出小尖
        val body = Path().apply {
            moveTo(left, base)
            cubicTo(left, top + 4 * d, left + 6 * d, top, cx, top)
            cubicTo(right - 6 * d, top, right, top + 4 * d, right, base)
            lineTo(cx + 5 * d, base)
            lineTo(cx, base + 7 * d)
            lineTo(cx - 5 * d, base)
            close()
        }
        // 极淡暖色投影
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Island.Shadow.copy(alpha = 0.22f).toArgb() }
        c.drawOval(RectF(cx - 9 * d, base + 5 * d, cx + 9 * d, base + 10 * d), shadow)

        c.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill.toArgb(); style = Paint.Style.FILL })
        c.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        })

        // 两颗小眼睛 + 腮红，和 logo 一个表情
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Island.Ink.copy(alpha = if (visited) 0.55f else 0.85f).toArgb() }
        val eyeY = top + 13 * d
        c.drawRoundRect(RectF(cx - 6.5f * d, eyeY - 2.6f * d, cx - 4.3f * d, eyeY + 2.6f * d), 2 * d, 2 * d, ink)
        c.drawRoundRect(RectF(cx + 4.3f * d, eyeY - 2.6f * d, cx + 6.5f * d, eyeY + 2.6f * d), 2 * d, 2 * d, ink)
        val blush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Island.Blush.copy(alpha = if (visited) 0.35f else 0.7f).toArgb() }
        c.drawCircle(cx - 9.5f * d, eyeY + 5.5f * d, 2.6f * d, blush)
        c.drawCircle(cx + 9.5f * d, eyeY + 5.5f * d, 2.6f * d, blush)

        if (visited) {
            // 右上角白底小勾
            val bx = right + 1 * d
            val by = top + 1 * d
            c.drawCircle(bx, by, 7 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
            val check = Path().apply {
                moveTo(bx - 3.2f * d, by + 0.2f * d)
                lineTo(bx - 0.8f * d, by + 2.6f * d)
                lineTo(bx + 3.4f * d, by - 2.4f * d)
            }
            c.drawPath(check, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Island.Ink.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = 1.9f * d
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            })
        }
        return bmp
    }

    /** 锚点：小尖的位置（x 居中于山身，y 在尖上） */
    const val ANCHOR_X = 20f / 44f
    const val ANCHOR_Y = 41f / 46f
}
