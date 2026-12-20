package com.shiguangdao.server.space

import com.shiguangdao.server.TestPg
import com.shiguangdao.server.auth.AppTokenService
import com.shiguangdao.server.db.AppDb
import com.shiguangdao.server.db.Users
import com.shiguangdao.server.http.installErrorMapping
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T2.2.2/T2.2.3 路由层：JSON 往返、鉴权、统一错误模型（{code,message}）。
 */
class SpaceRoutesTest {

    private var userA: Long = 0
    private var userB: Long = 0
    private lateinit var tokenA: String
    private lateinit var tokenB: String

    @BeforeEach
    fun setup() {
        AppDb.instance = TestPg.newDatabase()
        val (a, b) = transaction(AppDb.instance) {
            val a = Users.insert { it[phoneHash] = "hash-A" } get Users.id
            val b = Users.insert { it[phoneHash] = "hash-B" } get Users.id
            a to b
        }
        userA = a
        userB = b
        tokenA = AppTokenService.issue(userA)
        tokenB = AppTokenService.issue(userB)
    }

    private fun app(): io.ktor.server.application.Application.() -> Unit = {
        install(ContentNegotiation) { json() }
        installErrorMapping()
        spaceRoutes { SpaceService(AppDb.instance) }
    }

    @Test
    fun `无 token 创建空间返回 401`() = testApplication {
        application(app())
        val resp = client.post("/v1/spaces") {
            contentType(ContentType.Application.Json)
            setBody("""{"home_adcode":370200}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, resp.status)
    }

    @Test
    fun `创建空间返回空间与余额`() = testApplication {
        application(app())
        val resp = client.post("/v1/spaces") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $tokenA")
            setBody("""{"home_adcode":370200,"display_name":"耿耿"}""")
        }
        assertEquals(HttpStatusCode.OK, resp.status)
        val body = resp.bodyAsText()
        assertTrue(body.contains("\"balance\":${SpaceService.FIRST_GIFT_COINS}"), body)
        assertTrue(body.contains("\"mode\":\"single\""), body)
        assertTrue(body.contains("\"display_name\":\"耿耿\""), body)
    }

    @Test
    fun `邀请到接受的完整 HTTP 流`() = testApplication {
        application(app())
        // A 建空间、发邀请
        client.post("/v1/spaces") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $tokenA")
            setBody("""{"home_adcode":370200}""")
        }
        val inviteResp = client.post("/v1/spaces/current/invites") {
            header("Authorization", "Bearer $tokenA")
        }
        assertEquals(HttpStatusCode.OK, inviteResp.status)
        val code = Regex("\"code\":\"([^\"]+)\"").find(inviteResp.bodyAsText())!!.groupValues[1]

        // B 接受 → 双人
        val acceptResp = client.post("/v1/invites/$code/accept") {
            header("Authorization", "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, acceptResp.status)
        assertTrue(acceptResp.bodyAsText().contains("\"mode\":\"duo\""), acceptResp.bodyAsText())

        // A 改出发地 → B 查询可见
        client.patch("/v1/spaces/current") {
            contentType(ContentType.Application.Json)
            header("Authorization", "Bearer $tokenA")
            setBody("""{"home_adcode":230100}""")
        }
        val bCurrent = client.get("/v1/spaces/current") {
            header("Authorization", "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, bCurrent.status)
        assertTrue(bCurrent.bodyAsText().contains("\"home_adcode\":230100"), bCurrent.bodyAsText())
    }

    @Test
    fun `无空间查 current 返回 404 与 NOT_FOUND`() = testApplication {
        application(app())
        val resp = client.get("/v1/spaces/current") {
            header("Authorization", "Bearer $tokenA")
        }
        assertEquals(HttpStatusCode.NotFound, resp.status)
        assertTrue(resp.bodyAsText().contains("\"NOT_FOUND\""), resp.bodyAsText())
    }

    @Test
    fun `过期邀请返回统一错误模型`() = testApplication {
        application(app())
        val resp = client.post("/v1/invites/no-such-code/accept") {
            header("Authorization", "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.NotFound, resp.status)
        assertTrue(resp.bodyAsText().contains("\"NOT_FOUND\""), resp.bodyAsText())
    }

}