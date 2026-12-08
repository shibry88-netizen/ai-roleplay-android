package com.airoleplay.app.net

import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.ModelCatalog
import com.airoleplay.app.data.ModelMeta
import com.airoleplay.app.data.RawModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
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

    /**
     * 流式专用：180 秒收不到任何字节就断。
     *
     * 原来 readTimeout = 0（永不超时），网关把连接挂着不回数据时，界面会永远停在
     * 「正在输入」，用户既看不到字也等不到报错，只能杀掉进程 —— 而服务端那边
     * 可能已经计费了。留一条兜底，至少能把「卡住了」说出来。
     */
    private val streamClient = client.newBuilder()
        .readTimeout(180, TimeUnit.SECONDS)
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

    suspend fun listModels(cfg: ApiConfig): List<RawModel> = withContext(Dispatchers.IO) {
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
            arr.mapNotNull { el ->
                val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val efforts = pickEfforts(o)
                RawModel(
                    id = id,
                    contextTokens = pickContext(o),
                    reasoning = pickReasoning(o),
                    supportsEffort = if (efforts.isNotEmpty()) true else null,
                    efforts = efforts
                )
            }
        }
    }

    // ---- /v1/models 里各家网关的字段并不统一，按可能性从高到低挨个找 ----

    private fun num(el: JsonElement?): Int? {
        if (el == null) return null
        return runCatching {
            el.jsonPrimitive.intOrNull ?: el.jsonPrimitive.doubleOrNull?.toInt()
        }.getOrNull()?.takeIf { it > 0 }
    }

    /** OpenRouter / LiteLLM / vLLM / new-api 各自叫法不同，逐个试。 */
    private fun pickContext(o: JsonObject): Int? {
        for (k in listOf(
            "context_length", "max_context_length", "context_window",
            "max_model_len", "max_input_tokens", "input_token_limit"
        )) {
            num(o[k])?.let { return it }
        }
        (o["top_provider"] as? JsonObject)?.let { num(it["context_length"])?.let { v -> return v } }
        (o["capabilities"] as? JsonObject)?.let { num(it["context_length"])?.let { v -> return v } }
        return null
    }

    private fun supportedParams(o: JsonObject): List<String> {
        val el = o["supported_parameters"] ?: return emptyList()
        return runCatching {
            el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
        }.getOrDefault(emptyList())
    }

    private fun pickReasoning(o: JsonObject): Boolean? {
        val sp = supportedParams(o)
        if (sp.isNotEmpty()) {
            if (sp.any { it in setOf("reasoning", "include_reasoning", "reasoning_effort", "thinking") }) return true
        }
        if (o["reasoning"] is JsonObject) return true
        val cap = (o["capabilities"] as? JsonObject)?.get("reasoning")
        if (cap != null) {
            runCatching { cap.jsonPrimitive.booleanOrNull }.getOrNull()?.let { return it }
        }
        val direct = o["supports_reasoning"]
        if (direct != null) {
            runCatching { direct.jsonPrimitive.booleanOrNull }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun pickEfforts(o: JsonObject): List<String> {        val reasoning = o["reasoning"] as? JsonObject
        if (reasoning != null) {
            val arr = reasoning["supported_efforts"]
            if (arr != null) {
                val list = runCatching {
                    arr.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
                }.getOrDefault(emptyList())
                if (list.isNotEmpty()) return list
            }
        }
        if (supportedParams(o).contains("reasoning_effort")) {
            return listOf("low", "medium", "high")
        }
        return emptyList()
    }

    /**
     * OpenRouter 的公开模型库，无需 Key。本地网关（尤其 OpenAI 官方）不返回上下文长度时，
     * 用它兜底。失败静默返回空表，不影响主流程。
     */
    suspend fun fetchModelCatalog(): Map<String, ModelMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("https://openrouter.ai/api/v1/models").get().build()
            val call = client.newCall(req)
            call.timeout().timeout(6, TimeUnit.SECONDS)
            val out = HashMap<String, ModelMeta>()
            call.execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                val arr = runCatching {
                    json.parseToJsonElement(body).jsonObject["data"]?.jsonArray
                }.getOrNull() ?: return@use
                for (el in arr) {
                    val o = runCatching { el.jsonObject }.getOrNull() ?: continue
                    val id = o["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    val ctx = pickContext(o)
                    val efforts = pickEfforts(o)
                    val reasoning = pickReasoning(o) ?: false
                    if (ctx == null && !reasoning) continue
                    val key = ModelCatalog.normalize(id)
                    if (out.containsKey(key)) continue
                    out[key] = ModelMeta(
                        contextTokens = ctx,
                        ctxSource = if (ctx != null) CtxSource.CATALOG else CtxSource.NONE,
                        reasoning = reasoning,
                        supportsEffort = efforts.isNotEmpty(),
                        efforts = efforts
                    )
                }
            }
            out
        }.getOrDefault(emptyMap())
    }

    /**
     * 流式请求。每收到一段正文就回调一次，**不经过 Flow**。
     *
     * 以前是 `Flow<String>` + `flowOn(IO)`，看着更 Kotlin，但踩了一个很硬的坑：
     * 上游抛异常时 `flowOn` 的 channel 是 `cancel` 而不是 `close`，缓冲区里已经收到
     * 但下游还没消费的 chunk 会被直接丢掉 —— 也就是「服务端已经生成、钱已经花了，
     * 客户端一个字没留下」。改成同步回调，收到即落地，异常也带不走。
     */
    suspend fun stream(
        cfg: ApiConfig,
        system: String,
        history: List<Pair<String, String>>,
        userText: String,
        onDelta: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (cfg.base.isBlank()) throw IOException("请先在设置里填写 API 地址")
        if (cfg.key.isBlank()) throw IOException("请先在设置里填写 API Key")
        if (cfg.model.isBlank()) throw IOException("请先选择模型")

        val messages = history.map { it.first to it.second } + ("user" to userText)
        val meta = ModelCatalog.lookup(cfg.model)
        val effort = cfg.reasoningEffort
        // 关闭时发 0，表示不启用
        val budget = when (effort) {
            "minimal", "low" -> 1024
            "medium" -> 2048
            "high", "xhigh" -> 4096
            else -> 0
        }
        val url: String
        val bodyJson: String
        if (cfg.format == "claude") {
            url = anthropicBase(cfg.base) + "/messages"
            bodyJson = buildJsonObject {
                put("model", cfg.model)
                // Anthropic 不接受中途的 system 消息，只能把它们并进顶层 system。
                // 位置会比原意靠前，但内容不丢 —— 比直接改写成 user 更像「指令」。
                put("system", buildString {
                    append(system)
                    messages.filter { it.first == "system" }.forEach {
                        append("\n\n")
                        append(it.second)
                    }
                })
                put("stream", true)
                if (budget > 0) {
                    // 开启 thinking 时 temperature 必须为 1，且 max_tokens 要大于 budget
                    put("thinking", buildJsonObject {
                        put("type", "enabled")
                        put("budget_tokens", budget)
                    })
                    put("max_tokens", maxOf(cfg.maxTokens, budget + 1024))
                } else {
                    put("max_tokens", cfg.maxTokens)
                    put("temperature", cfg.temperature)
                }
                put("messages", buildJsonArray {
                    messages.filter { it.first != "system" }.forEach { (role, content) ->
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
                if (meta.reasoning) {
                    // o 系 / gpt-5 只认 max_completion_tokens，且不接受自定义 temperature
                    put("max_completion_tokens", cfg.maxTokens)
                    if (effort != "auto") put("reasoning_effort", effort)
                } else {
                    put("max_tokens", cfg.maxTokens)
                    put("temperature", cfg.temperature)
                }
                put("messages", buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", system) })
                    messages.forEach { (role, content) ->
                        add(buildJsonObject {
                            // 三态透传：中途的 system 是「作者注释」，写成 user 会被当成玩家发言
                            put("role", when (role) {
                                "assistant" -> "assistant"
                                "system" -> "system"
                                else -> "user"
                            })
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

        val call = streamClient.newCall(reqBuilder.build())
        var emitted = 0
        var reasoningChars = 0
        var finish = ""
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
                    val chunk = readChunk(payload, isClaude)
                    reasoningChars += chunk.reasoningChars
                    if (chunk.finish.isNotBlank()) finish = chunk.finish
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emitted += delta.length
                        onDelta(delta)
                    }
                }
                // 一个字节都没吐出来：多半是「思考了一整轮，正文被 max_tokens 挤没了」，
                // 或者网关 200 + 错误 JSON。以前这里静默结束，界面上什么都不显示，
                // 用户只看到 token 被扣 —— 必须说出来。
                if (emitted == 0) {
                    throw IOException(
                        when {
                            finish == "content_filter" -> "回复被上游内容审核拦截了，换个说法再试"
                            finish == "length" && reasoningChars > 0 ->
                                "这一轮全用在思考上了（$reasoningChars 字），正文被 max_tokens 挤没了。把「回复长度」调大，或关掉推理再来一次"
                            reasoningChars > 0 ->
                                "模型只输出了思考过程（$reasoningChars 字），没有正文。把「回复长度」调大再试"
                            finish == "length" ->
                                "刚开口就撞上 max_tokens（${cfg.maxTokens}）上限，一个字正文都没留下。把它调大再试"
                            else -> "服务端返回了空内容。可能是网关截断、额度用尽，或模型不支持流式"
                        }
                    )
                }
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) call.cancel()
            throw t
        }
    }

    private class Chunk(val text: String?, val reasoningChars: Int, val finish: String)

    /**
     * 从一帧 SSE 里取正文。
     *
     * 只认 `delta.content` 是不够的，真机上见过的几种「有返回但看不见字」：
     *  - 中转网关流末尾补一帧非流式 `message.content`（内容全在里面）；
     *  - 老式 completion 格式 `choices[0].text`；
     *  - 多模态格式，`content` 是 `[{type:text,text:...}]` 数组；
     *  - 推理模型把正文全写进 `reasoning_content`，`content` 始终为 null。
     * 前三种以前直接丢掉（用户看到空回复），第四种更隐蔽：思考了三千 token，
     * 界面一个字没有，钱已经花了。
     */
    private fun readChunk(payload: String, isClaude: Boolean): Chunk {
        val obj: JsonObject = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return Chunk(null, 0, "")

        // 网关把错误塞在 200 的流里：必须抛出去，不然就是一条空回复。
        // 注意 "error": null 是正常帧，不能当成错误。
        obj["error"]?.takeIf { it !is JsonNull }?.let { el ->
            val msg = runCatching {
                (el as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: el.toString()
            throw IOException(msg.take(240))
        }

        if (isClaude) {
            val type = obj["type"]?.jsonPrimitive?.contentOrNull
            if (type == "error") {
                throw IOException(obj["error"]?.toString()?.take(240) ?: "模型返回错误")
            }
            val delta = obj["delta"] as? JsonObject
            return when (type) {
                "content_block_delta" -> {
                    val thinking = delta?.get("thinking")?.jsonPrimitive?.contentOrNull
                    if (!thinking.isNullOrEmpty()) Chunk(null, thinking.length, "")
                    else Chunk(delta?.get("text")?.jsonPrimitive?.contentOrNull, 0, "")
                }
                "message_delta" -> {
                    val f = (obj["delta"] as? JsonObject)?.get("stop_reason")?.jsonPrimitive?.contentOrNull
                    Chunk(null, 0, if (f == "max_tokens") "length" else (f ?: ""))
                }
                else -> Chunk(null, 0, "")
            }
        }

        val choice = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: return Chunk(null, 0, "")
        val finish = choice["finish_reason"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val delta = choice["delta"] as? JsonObject
        val message = choice["message"] as? JsonObject
        val body = textOf(delta) ?: textOf(message)
        val thinking = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            ?: delta?.get("reasoning")?.jsonPrimitive?.contentOrNull
            ?: message?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
        return Chunk(
            body ?: choice["text"]?.jsonPrimitive?.contentOrNull,
            thinking?.length ?: 0,
            finish
        )
    }

    /** `content` 可能是字符串，也可能是 `[{type:text,text:"…"}]` 数组。 */
    private fun textOf(o: JsonObject?): String? {
        val c = o?.get("content") ?: return null
        return runCatching {
            c.jsonPrimitive.contentOrNull
        }.getOrNull() ?: runCatching {
            c.jsonArray.mapNotNull { item ->
                (item as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("").ifEmpty { null }
        }.getOrNull()
    }

    private fun friendly(code: Int): String = when (code) {
        401, 403 -> "密钥无效或没有权限"
        404 -> "接口路径不存在，检查 API 地址是否包含 /v1"
        429 -> "请求过于频繁或额度不足"
        in 500..599 -> "服务端错误"
        else -> "请求失败"
    }
}
