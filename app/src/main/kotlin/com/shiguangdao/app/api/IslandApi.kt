package com.shiguangdao.app.api

import com.shiguangdao.app.BuildConfig
import com.shiguangdao.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

class ApiError(val status: Int, message: String) : Exception(message)

/**
 * App 唯一的服务端入口（契约见 shared/MvpContracts.kt、RecognitionContracts.kt）。
 * 演示预置耿耿、余淮两个人；启动默认以耿耿登录，“我的”里可切换。
 */
object IslandApi {
    @PublishedApi internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    @PublishedApi internal val base = BuildConfig.API_BASE_URL.trimEnd('/')

    @PublishedApi internal val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 60_000 // 识别、问小岛要等大模型
            connectTimeoutMillis = 8_000
            socketTimeoutMillis = 60_000 // OkHttp 默认读超时只有 10 秒，排行程会超
        }
        expectSuccess = false
    }

    private val _session = MutableStateFlow<DemoSession?>(null)
    val session: StateFlow<DemoSession?> = _session

    @PublishedApi internal fun token(): String = _session.value?.token ?: throw ApiError(401, "还没登录")

    @PublishedApi internal suspend fun check(resp: HttpResponse): HttpResponse {
        if (!resp.status.isSuccess()) throw ApiError(resp.status.value, resp.bodyAsText().take(300))
        return resp
    }

    suspend fun login(who: String): DemoSession {
        val s: DemoSession = check(client.post(base + MvpPaths.DEMO_LOGIN) {
            contentType(ContentType.Application.Json); setBody(DemoLoginRequest(who))
        }).body()
        _session.value = s
        return s
    }

    suspend inline fun <reified T> get(path: String): T = getRaw(path).body()
    suspend inline fun <reified B : Any, reified T> post(path: String, body: B): T = postRaw(path, body).body()

    @PublishedApi internal suspend fun getRaw(path: String): HttpResponse =
        check(client.get(base + path) { bearerAuth(token()) })

    @PublishedApi internal suspend inline fun <reified B : Any> postRaw(path: String, body: B): HttpResponse =
        check(client.post(base + path) { bearerAuth(token()); contentType(ContentType.Application.Json); setBody(body) })

    suspend fun delete(path: String) { check(client.delete(base + path) { bearerAuth(token()) }) }

    // —— 便捷方法 ——
    suspend fun home(): HomeView = get(MvpPaths.HOME)
    suspend fun spots(): MapView = get(MvpPaths.SPOTS)
    suspend fun ask(text: String): AskReply = post(MvpPaths.ASK, AskRequest(text))
    /** 旅途中问：带行程 id、当前时间、位置 */
    suspend fun ask(req: AskRequest): AskReply = post(MvpPaths.ASK, req)
    suspend fun plan(req: PlanRequest): TripView = post(MvpPaths.TRIPS, req)
    suspend fun trips(): List<TripSummary> = get(MvpPaths.TRIPS)
    suspend fun trip(id: Long): TripView = get(MvpPaths.trip(id))
    suspend fun archive(tripId: Long): ArchiveView = get(MvpPaths.archive(tripId))
    suspend fun answer(tripId: Long, key: String, answer: String): ArchiveView =
        post(MvpPaths.archive(tripId), ArchiveAnswerRequest(key, answer))
    suspend fun memories(): List<MemoryView> = get(MvpPaths.MEMORIES)
    suspend fun deleteMemory(id: Long) = delete(MvpPaths.memory(id))

    suspend fun submitRecognition(req: RecognitionSubmit): RecognitionAccepted = post("/v1/recognitions", req)
    suspend fun recognition(id: Long): RecognitionResult = get("/v1/recognitions/$id")
    suspend fun saveRecognition(id: Long, req: RecognitionSave): RecognitionSaved = post("/v1/recognitions/$id/save", req)
}
