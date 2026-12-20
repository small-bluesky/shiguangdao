package com.shiguangdao.server

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.serialization.kotlinx.json.json

/**
 * 拾光岛服务端入口（T1.1.1 骨架）。
 * 验收出口：可启动并响应健康检查路由。
 * 后续任务按 design §2.2 逐步挂载 v1 路由。
 */
fun main() {
    embeddedServer(Netty, port = System.getenv("PORT")?.toIntOrNull() ?: 8080) {
        module()
    }.start(wait = true)
}

fun Application.module() {
    install(ContentNegotiation) { json() }
    routing {
        get("/health") {
            call.respondText("""{"status":"ok","service":"shiguangdao-server"}""")
        }
    }
}