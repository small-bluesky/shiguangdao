package com.shiguangdao.server.auth

import java.time.Duration
import java.time.Instant
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 会话 token（T2.1.3）：无状态 HMAC-SHA256 签名，格式 `{userId}.{expiryEpoch}.{hmac}`。
 * T2.2.1 接入阿里云号码认证后，登录成功仍用本服务签发（签发方换成认证流程，校验逻辑不变）。
 * 密钥来自环境变量 TOKEN_SECRET；未配置时用开发缺省值（仅限本地联调）。
 */
class TokenService(secret: String = System.getenv("TOKEN_SECRET") ?: "dev-only-secret-shiguangdao") {

    private val key = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")

    /** 签发：默认 30 天有效 */
    fun issue(userId: Long, ttl: Duration = Duration.ofDays(30)): String {
        val expiry = Instant.now().plus(ttl).epochSecond
        val body = "$userId.$expiry"
        return "$body.${hmac(body)}"
    }

    /** 校验：返回 userId；无效/过期返回 null */
    fun verify(token: String): Long? {
        val parts = token.split(".")
        if (parts.size != 3) return null
        val (uid, expiry, sig) = parts
        if (hmac("$uid.$expiry") != sig) return null
        val exp = expiry.toLongOrNull() ?: return null
        if (Instant.now().epochSecond >= exp) return null
        return uid.toLongOrNull()
    }

    private fun hmac(body: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(body.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}