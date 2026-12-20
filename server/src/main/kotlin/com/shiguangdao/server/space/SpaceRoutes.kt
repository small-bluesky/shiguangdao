package com.shiguangdao.server.space

import com.shiguangdao.server.auth.authUserId
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.routing
import kotlinx.serialization.Serializable

/**
 * 空间路由（T2.2.2/T2.2.3，design §2.2.2(1)）。
 * 全部要求 Bearer token；空间归属由服务层按「当前用户在册空间」判定（一人一空间）。
 */
@Serializable
data class CreateSpaceRequest(val home_adcode: Int, val display_name: String? = null)

@Serializable
data class PatchSpaceRequest(val home_adcode: Int)

@Serializable
data class MemberResponse(val user_id: Long, val display_name: String)

@Serializable
data class SpaceResponse(
    val space_id: Long,
    val home_adcode: Int? = null,
    val mode: String,
    val members: List<MemberResponse>,
    val balance: Int,
)

@Serializable
data class InviteResponse(val code: String, val url: String, val expires_at: String)

fun SpaceService.SpaceView.toResponse() = SpaceResponse(
    space_id = spaceId,
    home_adcode = homeAdcode,
    mode = mode,
    members = members.map { MemberResponse(it.userId, it.displayName) },
    balance = balance,
)

/**
 * 空间路由（T2.2.2/T2.2.3，design §2.2.2(1)）。
 * 全部要求 Bearer token；空间归属由服务层按「当前用户在册空间」判定（一人一空间）。
 * 服务经 provider 注入：数据库初始化失败时不阻止启动（/health 可用），业务请求时才暴露错误。
 */
fun Application.spaceRoutes(serviceProvider: () -> SpaceService) {
    routing {
        post("/v1/spaces") {
            val userId = call.authUserId()
            val body = call.receive<CreateSpaceRequest>()
            call.respond(serviceProvider().create(userId, body.home_adcode, body.display_name).toResponse())
        }
        get("/v1/spaces/current") {
            val userId = call.authUserId()
            call.respond(serviceProvider().current(userId).toResponse())
        }
        patch("/v1/spaces/current") {
            val userId = call.authUserId()
            val body = call.receive<PatchSpaceRequest>()
            call.respond(serviceProvider().updateHomeAdcode(userId, body.home_adcode).toResponse())
        }
        post("/v1/spaces/current/invites") {
            val userId = call.authUserId()
            val invite = serviceProvider().createInvite(userId)
            call.respond(InviteResponse(invite.code, invite.url, invite.expiresAt.toString()))
        }
        post("/v1/invites/{code}/accept") {
            val userId = call.authUserId()
            val code = call.parameters["code"] ?: error("缺少邀请码")
            call.respond(serviceProvider().acceptInvite(userId, code).toResponse())
        }
    }
}