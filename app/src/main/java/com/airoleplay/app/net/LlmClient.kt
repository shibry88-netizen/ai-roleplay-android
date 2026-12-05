package com.airoleplay.app.net

import com.airoleplay.app.data.ApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class LlmClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun openAiBase(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/v1")) b else "$b/v1"
    }

    private fun anthropicBase(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/v1")) b else "$b/v1"
    }

    suspend fun listModels(cfg: ApiConfig): List<String> = withContext(Dispatchers.IO) {
        val url = if (cfg.format == "claude") anthropicBase(cfg.base) + "/models"
        else openAiBase(cfg.base) + "/models"
        val builder = Request.Builder().url(url).get()
        if (cfg.format == "claude") {
            builder.header("x-api-key", cfg.key)
            builder.header("anthropic-version", "2023-06-01")
        } else {
            builder.header("Authorization", "Bearer ${cfg.key}")
        }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${body.take(240)}")
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: throw IOException("返回不是合法 JSON")
            val arr = root["data"]?.jsonArray
                ?: root["models"]?.jsonArray
                ?: throw IOException("没有找到模型列表")
            arr.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
        }
    }

    fun stream(cfg: ApiConfig, system: String, history: List<Pair<String, String>>, userText: String): Flow<String> = flow {
        if (cfg.base.isBlank()) throw IOException("请先在设置里填写 API 地址")
        if (cfg.key.isBlank()) throw IOException("请先在设置里填写 API Key")
        if (cfg.model.isBlank()) throw IOException("请先选择模型")

        val messages = history.map { it.first to it.second } + ("user" to userText)
        val url: String
        val bodyJson: String
        if (cfg.format == "claude") {
            url = anthropicBase(cfg.base) + "/messages"
            bodyJson = buildJsonObject {
                put("model", cfg.model)
                put("system", system)
                put("max_tokens", cfg.maxTokens)
                put("temperature", cfg.temperature)
                put("stream", true)
                put("messages", buildJsonArray {
                    messages.forEach { (role, content) ->
                        add(buildJsonObject {
                            put("role", if (role == "assistant") "assistant" else "user")
                            put("content", content)
                        })
                    }
                })
            }.toString()
        } else {
            url = openAiBase(cfg.base) + "/chat/completions"
            bodyJson = buildJsonObject {
                put("model", cfg.model)
                put("stream", true)
                put("temperature", cfg.temperature)
                put("max_tokens", cfg.maxTokens)
                put("messages", buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", system) })
                    messages.forEach { (role, content) ->
                        add(buildJsonObject {
                            put("role", if (role == "assistant") "assistant" else "user")
                            put("content", content)
                        })
                    }
                })
            }.toString()
        }

        val reqBuilder = Request.Builder().url(url).post(bodyJson.toRequestBody(jsonMedia))
        if (cfg.format == "claude") {
            reqBuilder.header("x-api-key", cfg.key)
            reqBuilder.header("anthropic-version", "2023-06-01")
        } else {
            reqBuilder.header("Authorization", "Bearer ${cfg.key}")
        }
        reqBuilder.header("Accept", "text/event-stream")

        val call = client.newCall(reqBuilder.build())
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    throw IOException("HTTP ${resp.code} ${friendly(resp.code)}: ${err.take(300)}")
                }
                val source = resp.body?.source() ?: throw IOException("响应为空")
                val isClaude = cfg.format == "claude"
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (line.isEmpty() || line.startsWith(":")) continue
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    val delta = extractDelta(payload, isClaude)
                    if (!delta.isNullOrEmpty()) emit(delta)
                }
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) call.cancel()
            throw t
        }
    }.flowOn(Dispatchers.IO)

    private fun extractDelta(payload: String, isClaude: Boolean): String? {
        val obj: JsonObject = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        return if (isClaude) {
            val type = obj["type"]?.jsonPrimitive?.contentOrNull
            if (type == "content_block_delta") {
                obj["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            } else if (type == "error") {
                throw IOException(obj["error"]?.toString()?.take(240) ?: "模型返回错误")
            } else null
        } else {
            val choice = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            val delta = choice?.get("delta")?.jsonObject
            val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
            val reasoning = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            content ?: reasoning?.let { "" }
        }
    }

    private fun friendly(code: Int): String = when (code) {
        401, 403 -> "密钥无效或没有权限"
        404 -> "接口路径不存在，检查 API 地址是否包含 /v1"
        429 -> "请求过于频繁或额度不足"
        in 500..599 -> "服务端错误"
        else -> "请求失败"
    }
}
