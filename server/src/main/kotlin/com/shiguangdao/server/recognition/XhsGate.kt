package com.shiguangdao.server.recognition

import com.shiguangdao.server.config.Paths
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * 小红书 IP 风控闸门（2026-12-20 用户实测：连续请求超过 40 次有锁 IP 的风险）。
 * - 今晚全员对 xhslink.com / xiaohongshu.com 的请求总数上限 26 次，以共享日志文件行数为准；
 * - 每次请求发出前先追加一行（时间 + url），已满 26 行就拒绝；
 * - 两次请求间隔至少 3 秒（按日志最后一行的时间算，跨进程也成立）。
 */
class XhsGate(private val log: File = Paths.xhsLog(), private val limit: Int = LIMIT) {

    class QuotaExhausted(msg: String) : RuntimeException(msg)

    private val mutex = Mutex()

    suspend fun beforeRequest(url: String) = mutex.withLock {
        log.parentFile?.mkdirs()
        val lines = if (log.isFile) log.readLines(Charsets.UTF_8).filter { it.isNotBlank() } else emptyList()
        if (lines.size >= limit) throw QuotaExhausted("小红书请求已达今晚上限 $limit 次，拒绝发送")
        val last = lines.lastOrNull()?.substringBefore(' ')?.let {
            runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        }
        if (last != null) {
            val wait = last + MIN_GAP_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
        }
        val now = OffsetDateTime.now(ZoneId.of("Asia/Shanghai"))
        log.appendText("$now $url\n", Charsets.UTF_8)
    }

    fun used(): Int = if (log.isFile) log.readLines(Charsets.UTF_8).count { it.isNotBlank() } else 0

    companion object {
        const val LIMIT = 26
        const val MIN_GAP_MS = 3000L

        fun isXhs(url: String): Boolean = Regex("""(?i)^https?://([a-z0-9-]+\.)*(xhslink\.com|xiaohongshu\.com)""").containsMatchIn(url)
    }
}
