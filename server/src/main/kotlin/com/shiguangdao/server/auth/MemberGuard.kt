package com.shiguangdao.server.auth

import com.shiguangdao.server.db.AppDb
import com.shiguangdao.server.db.Members
import com.shiguangdao.server.http.unauthorized
import com.shiguangdao.server.http.forbidden
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction

/**
 * Bearer 鉴权与 member 越权校验（T2.1.3，design §2.2.1）。
 * 所有业务接口要求 token 且只能访问所属空间的数据（member 校验）。
 */
val AppTokenService = TokenService()

/** 解析 Bearer token → userId；缺失/无效抛 401 */
fun ApplicationCall.authUserId(): Long {
    val header = request.header(HttpHeaders.Authorization)
        ?: throw unauthorized()
    if (!header.startsWith("Bearer ", ignoreCase = true)) throw unauthorized()
    val token = header.substring(7).trim()
    return AppTokenService.verify(token) ?: throw unauthorized()
}

/**
 * 校验当前用户属于指定空间（left_at 为空）；越权抛 403。
 * @return 通过校验的 userId
 */
suspend fun ApplicationCall.requireMemberOf(spaceId: Long): Long {
    val uid = authUserId()
    val isMember = newSuspendedTransaction(db = AppDb.instance) {
        Members.selectAll()
            .where { (Members.spaceId eq spaceId) and (Members.userId eq uid) and Members.leftAt.isNull() }
            .any()
    }
    if (!isMember) throw forbidden()
    return uid
}