package com.shiguangdao.server.auth

import com.shiguangdao.server.TestPg
import com.shiguangdao.server.db.AppDb
import com.shiguangdao.server.db.Members
import com.shiguangdao.server.db.Spaces
import com.shiguangdao.server.db.Users
import com.shiguangdao.server.http.installErrorMapping
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T2.1.3 验收出口（tasks.md）：无 token 401、跨空间访问 403 用例通过；
 * 错误码两端共用同一份定义（引用 shared ErrorCode）。
 */
class AuthMiddlewareTest {

    private var userA: Long = 0
    private var userB: Long = 0
    private var space1: Long = 0
    private var space2: Long = 0
    private lateinit var tokenA: String
    private lateinit var tokenB: String

    @BeforeEach
    fun setup() {
        AppDb.instance = TestPg.newDatabase()
        val (a, b, s1, s2) = transaction(AppDb.instance) {
            val a = Users.insert { it[phoneHash] = "hash-A" } get Users.id
            val b = Users.insert { it[phoneHash] = "hash-B" } get Users.id
            val s1 = Spaces.insert {} get Spaces.id
            val s2 = Spaces.insert {} get Spaces.id
            Members.insert {
                it[spaceId] = s1; it[userId] = a; it[displayName] = "耿耿"
            }
            Members.insert {
                it[spaceId] = s2; it[userId] = b; it[displayName] = "余淮"
            }
            listOf(a, b, s1, s2)
        }
        userA = a; userB = b; space1 = s1; space2 = s2
        tokenA = AppTokenService.issue(userA)
        tokenB = AppTokenService.issue(userB)
    }

    private suspend fun ApplicationTestBuilder.request(spaceId: Long, token: String? = null) =
        client.get("/v1/test-auth?spaceId=$spaceId") {
            token?.let { headers.append("Authorization", "Bearer $it") }
        }

    @Test
    fun `无 token 返回 401 与 UNAUTHORIZED`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            installErrorMapping()
            routing {
                get("/v1/test-auth") {
                    val uid = call.requireMemberOf(call.request.queryParameters["spaceId"]!!.toLong())
                    call.respond(mapOf("userId" to uid))
                }
            }
        }
        val resp = request(space1)
        assertEquals(HttpStatusCode.Unauthorized, resp.status)
        val body = resp.bodyAsText()
        assertTrue(body.contains("\"UNAUTHORIZED\""), body)
    }

    @Test
    fun `无效 token 返回 401`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            installErrorMapping()
            routing {
                get("/v1/test-auth") {
                    val uid = call.requireMemberOf(call.request.queryParameters["spaceId"]!!.toLong())
                    call.respond(mapOf("userId" to uid))
                }
            }
        }
        val resp = request(space1, token = "99999.99999.deadbeef")
        assertEquals(HttpStatusCode.Unauthorized, resp.status)
    }

    @Test
    fun `跨空间访问返回 403 与 FORBIDDEN`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            installErrorMapping()
            routing {
                get("/v1/test-auth") {
                    val uid = call.requireMemberOf(call.request.queryParameters["spaceId"]!!.toLong())
                    call.respond(mapOf("userId" to uid))
                }
            }
        }
        // A 的 token 访问 B 的空间 → 越权
        val resp = request(space2, token = tokenA)
        assertEquals(HttpStatusCode.Forbidden, resp.status)
        val body = resp.bodyAsText()
        assertTrue(body.contains("\"FORBIDDEN\""), body)
    }

    @Test
    fun `本空间访问放行并返回 userId`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            installErrorMapping()
            routing {
                get("/v1/test-auth") {
                    val uid = call.requireMemberOf(call.request.queryParameters["spaceId"]!!.toLong())
                    call.respond(mapOf("userId" to uid))
                }
            }
        }
        val respA = request(space1, token = tokenA)
        assertEquals(HttpStatusCode.OK, respA.status)
        assertTrue(respA.bodyAsText().contains("\"userId\":$userA"), respA.bodyAsText())

        val respB = request(space2, token = tokenB)
        assertEquals(HttpStatusCode.OK, respB.status)
        assertTrue(respB.bodyAsText().contains("\"userId\":$userB"), respB.bodyAsText())
    }
}