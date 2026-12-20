package com.shiguangdao.server

import com.shiguangdao.server.db.AppDb
import com.shiguangdao.server.db.Db
import com.shiguangdao.server.http.installErrorMapping
import com.shiguangdao.server.space.SpaceService
import com.shiguangdao.server.space.spaceRoutes
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.serialization.kotlinx.json.json

/**
 * 拾光岛服务端入口。
 * /health 不依赖数据库；业务路由随 T2.2.x/T2.4.x/T3.2.x 逐步挂载（鉴权见 auth/MemberGuard.kt）。
 * 数据库：环境变量 DB_URL/DB_USER/DB_PASSWORD（缺省 localhost），启动时执行 db/schema.sql 建表（幂等）。
 */
fun main() {
    embeddedServer(Netty, port = System.getenv("PORT")?.toIntOrNull() ?: 8080) {
        module()
    }.start(wait = true)
}

/** 全局数据库句柄：路由层（auth/coins）事务引用；Main 启动时初始化 */
object AppContextHolder {
    @Volatile var ready: Boolean = false
}

fun Application.module() {
    install(ContentNegotiation) { json() }
    installErrorMapping()

    // 数据库初始化失败不阻止启动（健康检查仍可用），业务路由执行时暴露具体错误
    runCatching {
        val database = Db.connect(Db.hikari())
        Db.runSchema(database)
        AppDb.instance = database
        AppContextHolder.ready = true
    }.onFailure { log.warn("数据库初始化失败（业务接口将不可用）：{}", it.message) }

    routing {
        get("/health") {
            call.respondText("""{"status":"ok","service":"shiguangdao-server"}""")
        }
    }

    // 业务路由：provider 注入——数据库初始化失败时 /health 仍可用，业务请求时才暴露具体错误
    spaceRoutes { SpaceService(AppDb.instance) }
}