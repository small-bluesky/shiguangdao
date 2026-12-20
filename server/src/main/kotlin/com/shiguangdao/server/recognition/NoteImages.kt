package com.shiguangdao.server.recognition

import com.shiguangdao.server.config.Paths
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * 笔记配图：读 tools/xhs_cache/img/<短码>/<序号>.webp（CDN 链接带时效，读到正文时一并存下），每篇最多 6 张。
 * 不发任何网络请求。JDK 能解的图压到长边 1280 转 JPEG；webp 解不了，原样转 data URL（原图长边约 1080）。
 */
object NoteImages {
    fun local(shortCode: String, max: Int = 6): List<String> {
        val dir = File(Paths.xhsCache(), "img/$shortCode")
        val files = dir.listFiles { f -> f.isFile && f.length() > 0 }
            ?.sortedBy { it.nameWithoutExtension.toIntOrNull() ?: Int.MAX_VALUE } ?: return emptyList()
        return files.take(max).mapNotNull { encode(it) }
    }

    private fun encode(f: File): String? {
        val bytes = f.readBytes()
        val decoded = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
        if (decoded != null) return Base64.getEncoder().encodeToString(jpeg(scale(decoded, 1280)))
        if (bytes.size > 3_000_000) return null
        val type = when (f.extension.lowercase()) { "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; else -> "image/webp" }
        return "data:$type;base64," + Base64.getEncoder().encodeToString(bytes)
    }

    private fun scale(src: BufferedImage, longSide: Int): BufferedImage {
        val k = minOf(1.0, longSide.toDouble() / maxOf(src.width, src.height))
        val w = maxOf(1, (src.width * k).toInt())
        val h = maxOf(1, (src.height * k).toInt())
        val dst = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = dst.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(src, 0, 0, w, h, java.awt.Color.WHITE, null)
        g.dispose()
        return dst
    }

    private fun jpeg(img: BufferedImage): ByteArray {
        val bos = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val param = writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = 0.85f }
        ImageIO.createImageOutputStream(bos).use { ios ->
            writer.output = ios
            writer.write(null, IIOImage(img, null, null), param)
        }
        writer.dispose()
        return bos.toByteArray()
    }
}
