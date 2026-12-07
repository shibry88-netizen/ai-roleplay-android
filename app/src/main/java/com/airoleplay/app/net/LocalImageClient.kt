package com.airoleplay.app.net

import android.util.Base64
import com.airoleplay.app.data.ImageConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * LocalDream 本地出图客户端。
 *
 * LocalDream 在手机上起一个 HTTP 服务（`127.0.0.1:8081`），`POST /generate` 用 SSE
 * 流式返回：先若干条 `event: progress`，最后一条 `event: complete`，里面的
 * `image` 是**完整 base64**——前提是请求里带 `output_format: "jpeg"`，
 * 不带的话会走 raw 裸像素路径，解不出来。
 *
 * 三条硬约束（都是从调研里踩出来的，别改）：
 *  1. 连接超时必须短。本机连接 5 秒还连不上，就是服务没起，等 30 秒纯属折磨人。
 *  2. 不能重试。本地服务不像云端有负载均衡，重试只会让用户多等一个超时。
 *  3. 失败必须报清楚原因。「网络异常」会让人去查 WiFi，但实际问题通常是
 *     用户按了返回键，LocalDream 被系统杀了。
 */
class LocalImageClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        // 第一次出图要加载模型，NPU 上几十秒很正常；给到 3 分钟
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /**
     * 固定的负向提示词。
     *
     * 不占 77 token 的正向预算（它是独立参数），所以可以写长一点。
     * `realistic photo` 是关键：anythingv5 这类动漫模型不加这句会往写实跑，
     * 和角色卡上「动漫」的画风直接打架。
     */
    private val negative = listOf(
        "lowres", "worst quality", "low quality", "bad anatomy", "bad hands",
        "extra fingers", "missing fingers", "extra limbs", "watermark", "text", "signature",
        "realistic photo", "photograph", "3d render"
    ).joinToString(", ")

    private fun baseOf(img: ImageConfig): String =
        img.localBase.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8081" }

    /** 探活专用：指向一个只接 TCP 不回包的服务时，用 180 秒的读超时会卡三分钟。 */
    private val healthClient by lazy {
        client.newBuilder().readTimeout(3, TimeUnit.SECONDS).build()
    }

    /** 探活。设置页的「测试连接」用它，出图前也可以先问一句。 */
    suspend fun health(img: ImageConfig): Boolean = withContext(Dispatchers.IO) {
        val base = baseOf(img)
        runCatching {
            healthClient.newCall(Request.Builder().url("$base/health").get().build())
                .execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * 出一张图。
     *
     * @param prompt 已经拼好的英文 tag 串（[com.airoleplay.app.domain.ImagePrompt.buildLocal]）
     * @return JPEG 字节，可直接交给 ImageStore
     */
    suspend fun generate(img: ImageConfig, prompt: String): ByteArray = withContext(Dispatchers.IO) {
        val base = baseOf(img)
        if (prompt.isBlank()) throw IOException("提示词为空")

        val size = img.localSize.coerceIn(256, 768)
        val payload = buildJsonObject {
            put("prompt", prompt)
            put("negative_prompt", negative)
            put("steps", img.localSteps.coerceIn(1, 50))
            put("cfg", 7)
            put("width", size)
            put("height", size)
            // 不带这个会走 raw 裸像素，拿回来的 base64 解不成图片
            put("output_format", "jpeg")
        }.toString().toRequestBody(jsonMedia)

        try {
            client.newCall(Request.Builder().url("$base/generate").post(payload).build())
                .execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("本地服务返回 ${resp.code}，模型可能还没加载好")
                    }
                    val source = resp.body?.source() ?: throw IOException("本地服务没有返回内容")
                    var image: String? = null
                    var remoteError: String? = null

                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        // SSE 的 event: 行只是类型标签，真正的数据在 data: 行
                        if (!line.startsWith("data:")) continue
                        val body = line.removePrefix("data:").trim()
                        if (body.isEmpty() || body == "[DONE]") continue
                        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                            ?: continue
                        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                            "complete" -> {
                                image = obj["image"]?.jsonPrimitive?.contentOrNull
                                // 拿到图就收手。服务端不一定在 complete 之后立刻关连接，
                                // 继续读会阻塞到 180 秒读超时，把已经解出来的图白白丢掉。
                                break
                            }
                            "error" -> {
                                remoteError = obj["message"]?.jsonPrimitive?.contentOrNull
                                break
                            }
                        }
                    }

                    val b64 = image ?: throw IOException(remoteError ?: "本地服务没返回图片")
                    runCatching { Base64.decode(b64, Base64.DEFAULT) }
                        .getOrElse { throw IOException("返回的图片数据解不开") }
                }
        } catch (e: IOException) {
            throw IOException(hint(e, base), e)
        }
    }

    /**
     * 把异常翻译成人能照着做的提示。
     *
     * 「网络异常」是最没用的错误文案：它让人去查 WiFi，而真实原因八成是
     * 用户切回「境」的时候按了返回键，把 LocalDream 的后台进程关掉了。
     */
    private fun hint(e: IOException, base: String): String = when (e) {
        is ConnectException, is SocketTimeoutException -> {
            if (e is SocketTimeoutException && e.message?.contains("connect", true) != true) {
                "本地出图超时了。NPU 第一次加载模型比较慢，等它加载完再点一次。"
            } else {
                "连不上本地出图服务（$base）。先在 LocalDream 里加载模型，再按 Home 回桌面切过来——按返回键会把它关掉。"
            }
        }
        else -> e.message ?: "本地出图失败"
    }
}
