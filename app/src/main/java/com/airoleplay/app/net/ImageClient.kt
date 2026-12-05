package com.airoleplay.app.net

import android.util.Base64
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.ImageConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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

/**
 * 生图接口，走 OpenAI 兼容的 `/v1/images/generations`。
 *
 * 这一层的价值在于「不同网关的怪癖」都收在这里：
 * - gpt-image-1 不认 response_format，收到会 400；dall-e-3 只认它自己的尺寸枚举；
 * - 有的网关返回 b64_json，有的只给 url，还有的给 `images: [url]`。
 */
class ImageClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        // 出图比对话慢得多，4096 的图十几秒很正常
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun baseOf(chat: ApiConfig, img: ImageConfig): String {
        val raw = if (img.reuseChatApi) chat.base else img.base.ifBlank { chat.base }
        val b = raw.trim().trimEnd('/')
        if (b.isEmpty()) return ""
        return if (b.endsWith("/v1")) b else "$b/v1"
    }

    suspend fun generate(img: ImageConfig, chat: ApiConfig, prompt: String): ByteArray =
        withContext(Dispatchers.IO) {
            val base = baseOf(chat, img)
            val key = (if (img.reuseChatApi) chat.key else img.key).ifBlank { chat.key }
            if (base.isBlank()) throw IOException("请先在设置里填写生图接口地址")
            if (key.isBlank()) throw IOException("请先在设置里填写生图密钥")
            if (img.model.isBlank()) throw IOException("请先选择生图模型")
            if (prompt.isBlank()) throw IOException("提示词为空")

            val url = "$base/images/generations"
            var lastError: IOException? = null
            var bytes: ByteArray? = null
            var attempt = 0
            // 先带 response_format，网关不认就原样去掉再发一次
            val flags = listOf(true, false)
            while (bytes == null && attempt < flags.size) {
                val withFormat = flags[attempt]
                val body = buildJsonObject {
                    put("model", img.model)
                    put("prompt", prompt)
                    put("n", 1)
                    sizeFor(img.model, img.size)?.let { put("size", it) }
                    qualityFor(img.model, img.quality)?.let { put("quality", it) }
                    if (withFormat) put("response_format", "b64_json")
                }.toString()

                val req = Request.Builder()
                    .url(url)
                    .post(body.toRequestBody(jsonMedia))
                    .header("Authorization", "Bearer $key")
                    .header("Accept", "application/json")
                    .build()

                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        bytes = decode(text)
                    } else {
                        val err = IOException("HTTP ${resp.code} ${friendly(resp.code)}: ${text.take(300)}")
                        lastError = err
                        // 只有「参数不认识」这一种才值得去掉 response_format 重试
                        if (resp.code != 400 || !withFormat) throw err
                    }
                }
                attempt++
            }
            bytes ?: throw lastError ?: IOException("出图失败")
        }

    private fun decode(body: String): ByteArray {
        val root: JsonObject = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw IOException("返回不是合法 JSON：${body.take(160)}")
        root["error"]?.let { throw IOException(it.toString().take(240)) }

        val arr = root["data"]?.jsonArray ?: root["images"]?.jsonArray
            ?: throw IOException("返回里没有图片字段")
        val first = arr.firstOrNull() ?: throw IOException("返回的图片列表是空的")

        val obj = runCatching { first.jsonObject }.getOrNull()
        val b64 = obj?.get("b64_json")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("b64")?.jsonPrimitive?.contentOrNull
        if (!b64.isNullOrBlank()) {
            return runCatching { Base64.decode(b64, Base64.DEFAULT) }
                .getOrElse { throw IOException("图片 base64 解码失败") }
        }

        val link = obj?.get("url")?.jsonPrimitive?.contentOrNull
            ?: runCatching { first.jsonPrimitive.contentOrNull }.getOrNull()
            ?: obj?.get("image")?.jsonPrimitive?.contentOrNull
        if (!link.isNullOrBlank()) return download(link)

        throw IOException("返回里没有 b64_json 也没有 url")
    }

    private fun download(link: String): ByteArray {
        val req = Request.Builder().url(link).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("下载图片失败 HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: throw IOException("图片内容为空")
            if (bytes.size < 512) throw IOException("图片数据异常，可能被网关截断")
            return bytes
        }
    }

    /** 尺寸按模型翻译：dall-e-3 只认 1024x1792 / 1792x1024 / 1024x1024。 */
    fun sizeFor(model: String, size: String): String? {
        val s = size.trim().lowercase().replace("×", "x").replace("*", "x").replace(" ", "")
        if (!Regex("^\\d{3,4}x\\d{3,4}$").matches(s)) return null
        if (model.startsWith("dall-e-3")) {
            return when (s) {
                "1024x1536", "1024x1792" -> "1024x1792"
                "1536x1024", "1792x1024" -> "1792x1024"
                "1024x1024" -> "1024x1024"
                else -> "1024x1792"
            }
        }
        return s
    }

    /** 品质同样按模型翻译：gpt-image 系 high，dall-e-3 叫 hd。 */
    fun qualityFor(model: String, quality: String): String? {
        val q = quality.trim().lowercase()
        if (q.isBlank() || q == "auto") return null
        return if (model.startsWith("gpt-image")) {
            q.takeIf { it in setOf("low", "medium", "high") }
        } else {
            when (q) {
                "low", "medium" -> "standard"
                "high" -> "hd"
                else -> null
            }
        }
    }

    private fun friendly(code: Int): String = when (code) {
        401, 403 -> "密钥无效或没有出图权限"
        404 -> "接口不存在，检查地址是否需要 /v1"
        429 -> "请求过于频繁或额度不足"
        in 500..599 -> "服务端错误"
        else -> "请求失败"
    }
}
