package com.shiguangdao.server.llm

import com.shiguangdao.server.config.Keys
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 阿里云百炼（北京）OpenAI 兼容接口，模型 qwen3.7-plus（技术文档 §2 写定）。
 * 只做抽取和改写：一律 JSON Schema 严格模式；关深度思考（enable_thinking=false）求快；
 * 超时 60 秒，失败重试一次。
 */
object Qwen {
    const val MODEL = "qwen3.7-plus"
    private const val URL = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"

    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val http = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = 60_000; connectTimeoutMillis = 10_000 }
        expectSuccess = false
    }

    class LlmError(msg: String) : RuntimeException(msg)

    /**
     * 结构化调用：返回符合 [schema] 的 JSON 对象。
     * @param images base64 JPEG（不带 data: 前缀）或 http(s) 图片地址
     */
    suspend fun structured(
        system: String,
        user: String,
        schemaName: String,
        schema: JsonObject,
        images: List<String> = emptyList(),
        temperature: Double = 0.2,
    ): JsonObject {
        var last: Throwable? = null
        repeat(2) { attempt ->
            try {
                return call(system, user, schemaName, schema, images, temperature)
            } catch (e: Throwable) {
                last = e
                System.err.println("[Qwen] 第 ${attempt + 1} 次调用失败：${e::class.simpleName}: ${e.message?.take(300)}")
            }
        }
        throw LlmError("大模型调用失败：${last?.message?.take(200)}")
    }

    private suspend fun call(
        system: String,
        user: String,
        schemaName: String,
        schema: JsonObject,
        images: List<String>,
        temperature: Double,
    ): JsonObject {
        val key = Keys.require(Keys.DASHSCOPE)
        val userContent: JsonElement = if (images.isEmpty()) {
            JsonPrimitive(user)
        } else {
            buildJsonArray {
                images.forEach { img ->
                    val url = if (img.startsWith("http") || img.startsWith("data:")) img else "data:image/jpeg;base64,$img"
                    add(buildJsonObject {
                        put("type", "image_url")
                        put("image_url", buildJsonObject { put("url", url) })
                    })
                }
                add(buildJsonObject { put("type", "text"); put("text", user) })
            }
        }
        val body = buildJsonObject {
            put("model", MODEL)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                add(buildJsonObject { put("role", "user"); put("content", userContent) })
            })
            put("response_format", buildJsonObject {
                put("type", "json_schema")
                put("json_schema", buildJsonObject {
                    put("name", schemaName)
                    put("strict", true)
                    put("schema", schema)
                })
            })
            put("enable_thinking", false)
            put("temperature", temperature)
        }
        val resp = http.post(URL) {
            header(HttpHeaders.Authorization, "Bearer $key")
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val text = resp.bodyAsText()
        if (!resp.status.isSuccess()) throw LlmError("HTTP ${resp.status.value}: ${text.take(300)}")
        val root = json.parseToJsonElement(text).jsonObject
        val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            ?: throw LlmError("返回里没有 content：${text.take(200)}")
        val cleaned = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val el = json.parseToJsonElement(cleaned)
        if (el is JsonObject) return el
        // 带图时模型偶尔直接回数组：schema 只有一个数组字段时按该字段包回去
        val props = schema["properties"]?.jsonObject
        if (el is JsonArray && props?.size == 1) return buildJsonObject { put(props.keys.first(), el) }
        throw LlmError("返回不是 JSON 对象：${cleaned.take(120)}")
    }

    // ---- schema 小工具 ----
    fun obj(vararg props: Pair<String, JsonObject>): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("required", JsonArray(props.map { JsonPrimitive(it.first) }))
        put("properties", JsonObject(props.toMap()))
    }

    fun str(maxLength: Int? = null): JsonObject = buildJsonObject {
        put("type", "string"); maxLength?.let { put("maxLength", it) }
    }

    fun strOrNull(): JsonObject = buildJsonObject { put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null")))) }

    fun intOrNull(): JsonObject = buildJsonObject { put("type", JsonArray(listOf(JsonPrimitive("integer"), JsonPrimitive("null")))) }

    fun enum(vararg values: String?): JsonObject = buildJsonObject {
        put("enum", JsonArray(values.map { if (it == null) kotlinx.serialization.json.JsonNull else JsonPrimitive(it) }))
    }

    fun arr(items: JsonObject, maxItems: Int? = null): JsonObject = buildJsonObject {
        put("type", "array"); put("items", items); maxItems?.let { put("maxItems", it) }
    }

    fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
    fun JsonObject.i(k: String): Int? = (this[k] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
}
