package com.shiguangdao.server.mvp

import com.shiguangdao.server.auth.authUserId
import com.shiguangdao.server.http.ApiException
import com.shiguangdao.shared.*
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing

private fun ApplicationCall.idParam(name: String = "id"): Long =
    parameters[name]?.toLongOrNull() ?: throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "编号不对")

/** MVP 演示接口（MvpPaths）与识别接口 */
fun Application.mvpRoutes(mvp: MvpService, rec: RecognitionService) {
    routing {
        post(MvpPaths.DEMO_LOGIN) { call.respond(mvp.demoLogin(call.receive<DemoLoginRequest>().who)) }
        get(MvpPaths.HOME) { call.respond(mvp.home(call.authUserId())) }
        get(MvpPaths.SPOTS) { call.respond(mvp.map(call.authUserId())) }
        post(MvpPaths.ASK) {
            val text = call.receive<AskRequest>().text.trim()
            if (text.isEmpty()) throw ApiException("BAD_REQUEST", HttpStatusCode.BadRequest, "说点什么再发")
            call.respond(mvp.ask(call.authUserId(), text))
        }
        post(MvpPaths.TRIPS) { call.respond(mvp.plan(call.authUserId(), call.receive<PlanRequest>())) }
        get(MvpPaths.TRIPS) { call.respond(mvp.trips(call.authUserId())) }
        get("/v1/trips/{id}") { call.respond(mvp.trip(call.authUserId(), call.idParam())) }
        get("/v1/trips/{id}/archive") { call.respond(mvp.archive(call.authUserId(), call.idParam())) }
        post("/v1/trips/{id}/archive") {
            call.respond(mvp.answerArchive(call.authUserId(), call.idParam(), call.receive<ArchiveAnswerRequest>()))
        }
        get(MvpPaths.MEMORIES) { call.respond(mvp.memories(call.authUserId())) }
        delete("/v1/memories/{id}") {
            mvp.deleteMemory(call.authUserId(), call.idParam())
            call.respond(HttpStatusCode.NoContent)
        }

        post("/v1/recognitions") {
            call.respond(HttpStatusCode.Accepted, rec.submit(call.authUserId(), call.receive<RecognitionSubmit>()))
        }
        get("/v1/recognitions/{id}") { call.respond(rec.result(call.authUserId(), call.idParam())) }
        post("/v1/recognitions/{id}/save") {
            call.respond(rec.save(call.authUserId(), call.idParam(), call.receive<RecognitionSave>()))
        }
    }
}
