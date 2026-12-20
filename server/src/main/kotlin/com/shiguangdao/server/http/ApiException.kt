package com.shiguangdao.server.http

import com.shiguangdao.shared.ErrorCode
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond

/**
 * 统一错误模型（T2.1.3，design §2.2.1）：所有业务错误以 `{code, message}` 返回。
 * code 取 shared 的 [ErrorCode]（两端共用同一份定义）；
 * 401 未登录属 HTTP 语义层，code 用 "UNAUTHORIZED"（不在业务错误码枚举中，客户端统一跳登录）。
 */
class ApiException(
    val code: String,
    val status: HttpStatusCode,
    override val message: String,
) : RuntimeException(message)

fun unauthorized(message: String = "未登录或会话已过期") =
    ApiException("UNAUTHORIZED", HttpStatusCode.Unauthorized, message)

fun forbidden(message: String = "无权访问该空间") =
    ApiException(ErrorCode.FORBIDDEN.code, HttpStatusCode.Forbidden, message)

fun notFound(message: String = "资源不存在") =
    ApiException(ErrorCode.NOT_FOUND.code, HttpStatusCode.NotFound, message)

fun insufficientCoins() =
    ApiException(ErrorCode.INSUFFICIENT_COINS.code, HttpStatusCode.BadRequest, "余额不够")

fun inviteExpired(message: String = "邀请已过期，请对方重新发起") =
    ApiException(ErrorCode.INVITE_EXPIRED.code, HttpStatusCode.BadRequest, message)

fun inviteConflict(message: String = "对方已有空间") =
    ApiException(ErrorCode.INVITE_CONFLICT.code, HttpStatusCode.BadRequest, message)

/** StatusPages：ApiException → {code, message}；未知异常 → 500（不泄露内部信息） */
fun Application.installErrorMapping() {
    install(StatusPages) {
        exception<ApiException> { call, cause ->
            call.respond(cause.status, mapOf("code" to cause.code, "message" to cause.message))
        }
        exception<com.shiguangdao.server.llm.Qwen.LlmError> { call, _ ->
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("code" to "LLM_UNAVAILABLE", "message" to "小岛这会儿没反应，再试一次"))
        }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, mapOf("code" to "BAD_REQUEST", "message" to "请求格式不对"))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.warn("未处理的异常", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                mapOf("code" to "INTERNAL_ERROR", "message" to "服务开小差了，稍后再试"),
            )
        }
    }
}