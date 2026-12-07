package com.airoleplay.app.net

import android.graphics.Bitmap
import android.util.Base64
import com.airoleplay.app.data.ImageConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * LocalDream 本地出图客户端。
 *
 * 手机上的 LocalDream 在 8081 起一个生成后端（App 里点「生成图像」加载模型后才监听），
 * 只有两条真正可用的路由：
 *
 *  - `POST /tokenize`  `{"prompt":"..."}` → `{"count":n,"max_length":77,...}`
 *  - `POST /generate`  SSE 流，`data:` 行依次是 progress / complete / error
 *
 * 两个曾经踩过的坑，写在这里防止再犯：
 *
 *  1. **没有 `GET /health`**。客户端库 [ld-api] 从未调用过它，早期按「调研文档」写的
 *     `GET /health` 探活永远 404，让「测试连接」在服务明明正常时也报「连不上」。
 *     现在用 `POST /tokenize` 探活：它便宜、稳定，还能顺带拿 `max_length` 确认对面
 *     确实是 LocalDream（SD1.5 是 77）。
 *  2. **complete 里的图默认是裸 RGB，不是 JPEG**。字段是 `format:"raw"` 加
 *     `width/height/channels:3`，base64 解出来是 512×512×3 字节的像素。直接当图片
 *     交给 BitmapFactory 会解不出来（表现为「返回的不是有效图片」）。只有请求里带
 *     `output_format:"jpeg"` 且后端版本认这个参数时才回 JPEG——所以两条路都要能处理。
 *
 * 另外，本地回环请求必须显式 `Proxy.NO_PROXY`：手机开了代理/VPN 时，系统 ProxySelector
 * 有可能把 127.0.0.1 也转给代理，报出来的错和「服务没起」一模一样，极难排查。
 */
class LocalImageClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        // 第一次出图要加载模型，NPU 上几十秒很正常；给到 3 分钟
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .proxy(Proxy.NO_PROXY)
        .build()

    /** 轮询间隔。单测里调小，避免为了等三秒轮询把测试拖慢。 */
    internal var pollIntervalMs: Long = 1500

    /**
     * 出图专用 client：**不复用连接**。
     *
     * `unexpected end of stream` 最典型的来源是复用了对面已经关掉的 keep-alive 连接：
     * LocalDream 的 SSE 服务端一轮生成结束就 close，却不发 `Connection: close`，
     * OkHttp 按连接池策略把这条死连接留给下一个请求，请求一发出去就读到 EOF。
     * 连接池置零 + 请求头 `Connection: close`，每次生成都新建连接——局域网里
     * 一次 TCP 握手是毫秒级，换掉一整类假故障很值。
     *
     * 读超时放到 5 分钟：SDXL 在 1024 上跑 20 步，中端机三分钟以上很常见。
     * SSE 每步都有 progress，真有数据在流动就不会触发。
     */
    private val generateClient by lazy {
        client.newBuilder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .readTimeout(300, TimeUnit.SECONDS)
            .build()
    }

    /** 探活只等 4 秒：本机连接 4 秒没回应，再多等也没意义。 */
    private val probeClient by lazy {
        client.newBuilder().readTimeout(4, TimeUnit.SECONDS).build()
    }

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

    /** 控制端口：设备互联的 8808，管模型列表、加载与状态。 */
    private fun ctlOf(img: ImageConfig): String =
        img.localCtl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8808" }

    /**
     * LocalDream 里一个可用的模型。
     *
     * [kind] 是归一化后的类型：`klein` / `qwen21` / `zimage` 属于 DiT（Qwen3 文本编码器，
     * 无 77 token 限制），`sdxl` / `sd15` / `anima` 走老的 tag 路线。
     */
    data class LocalModel(
        val id: String,
        val name: String,
        val kind: String,
        val generationSize: Int = 512
    ) {
        val isDit: Boolean get() = kind in setOf("klein", "qwen21", "zimage")
    }

    /**
     * 读 LocalDream 的模型列表。
     *
     * 走 8808 `/models`；老版本没有这个端点时再试 `/info` 确认身份，都没有就报清楚。
     */
    suspend fun models(img: ImageConfig): Result<List<LocalModel>> = withContext(Dispatchers.IO) {
        val ctl = ctlOf(img)
        runCatching {
            val text = ctlGet("$ctl/models")
            val element = json.parseToJsonElement(text)
            // 3.x 返回 {"models":[...]}；个别版本直接给数组，或包在 data/list 里。
            val arr = when {
                element is JsonArray -> element
                else -> {
                    val o = element.jsonObject
                    (o["models"] ?: o["data"] ?: o["list"])
                        ?.let { runCatching { it.jsonArray }.getOrNull() }
                }
            } ?: throw IOException("返回里没有 models")
            arr.mapNotNull { el ->
                val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.contentOrNull
                    ?: o["model_id"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val dit = o["dit_kind"]?.jsonPrimitive?.contentOrNull
                    ?: o["kind"]?.jsonPrimitive?.contentOrNull
                    ?: o["type"]?.jsonPrimitive?.contentOrNull
                    ?: ""
                val kind = when {
                    dit.isNotBlank() -> dit.lowercase()
                    o["is_sdxl"]?.jsonPrimitive?.contentOrNull == "true" -> "sdxl"
                    o["is_anima"]?.jsonPrimitive?.contentOrNull == "true" -> "anima"
                    else -> "sd15"
                }
                LocalModel(
                    id = id,
                    name = (o["name"]?.jsonPrimitive?.contentOrNull
                        ?: o["title"]?.jsonPrimitive?.contentOrNull)?.ifBlank { id } ?: id,
                    kind = kind,
                    generationSize = o["generation_size"]?.jsonPrimitive?.intOrNull
                        ?: o["size"]?.jsonPrimitive?.intOrNull
                        ?: 512
                )
            }
        }.recoverCatching { e ->
            throw IOException("读不到模型列表（$ctl）：${e.message ?: "控制端口没响应"}。确认 LocalDream 开着「设备互联」。")
        }
    }

    /** 让 LocalDream 加载指定模型，并给到指定分辨率。 */
    suspend fun select(img: ImageConfig, modelId: String, size: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val ctl = ctlOf(img)
        runCatching {
            postSelect(ctl, "model_id", modelId, size)
        }.recoverCatching { e ->
            // 少数版本字段名是 model 不是 model_id，只在 400 时再试一次，
            // 其它错误（连不上、500）原样抛出，免得把真正的故障盖掉。
            if (e.message?.contains("HTTP 400") == true) {
                postSelect(ctl, "model", modelId, size)
            } else {
                throw e
            }
        }
    }

    private fun postSelect(ctl: String, key: String, modelId: String, size: Int) {
        val body = buildJsonObject {
            put(key, modelId)
            put("width", size)
            put("height", size)
        }.toString().toRequestBody(jsonMedia)
        val text = ctlPost("$ctl/select", body)
        val ok = runCatching {
            json.parseToJsonElement(text).jsonObject["ok"]?.jsonPrimitive?.contentOrNull == "true"
        }.getOrDefault(true)
        if (!ok) throw IOException("LocalDream 拒绝了这次加载：$text")
    }

    /** 当前后端状态：state + serving_model_id。 */
    private fun statusRaw(img: ImageConfig): Pair<String, String> {
        val text = ctlGet("${ctlOf(img)}/status")
        val o = json.parseToJsonElement(text).jsonObject
        val state = o["state"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val id = o["serving_model_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return state to id
    }

    /**
     * 出图前把选中的模型拉起来。
     *
     * 只在配置了 [ImageConfig.localModel] 时生效：留空表示「用你现在加载的那个」，
     * 不碰 8808。选中了就轮询到 running 为止——NPPU 加载 9B 要几十秒，给到 150 秒。
     */
    suspend fun ensureReady(img: ImageConfig, onHint: (String) -> Unit = {}): Result<Unit> =
        withContext(Dispatchers.IO) {
            val want = img.localModel.trim()
            if (want.isEmpty()) return@withContext Result.success(Unit)

            val ctl = ctlOf(img)
            runCatching {
                val size = img.localSize.coerceIn(256, 1536)
                val now = runCatching { statusRaw(img) }.getOrNull()
                if (now != null && now.first == "running" && now.second == want) return@runCatching

                onHint("正在加载 ${img.localModelName.ifBlank { want }}…")
                select(img, want, size).getOrThrow()
                onHint("模型加载中，第一次要几十秒…")

                repeat(100) {
                    delay(pollIntervalMs)
                    val st = runCatching { statusRaw(img) }.getOrNull() ?: return@repeat
                    when {
                        st.first == "running" && st.second == want -> return@runCatching
                        st.first == "error" -> throw IOException("LocalDream 加载失败，回 App 里看看模型是不是缺文件")
                    }
                }
                throw IOException("等了 150 秒还没加载完，模型可能太大，先去 LocalDream 里手动加载一次")
            }.recoverCatching { e ->
                throw IOException("切换模型失败（$ctl）：${e.message ?: "控制端口没响应"}")
            }
        }

    private fun ctlGet(url: String): String {
        probeClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return body
        }
    }

    private fun ctlPost(url: String, body: okhttp3.RequestBody): String {
        probeClient.newCall(Request.Builder().url(url).post(body).build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${text.take(160)}")
            return text
        }
    }

    /** 探活结果：成功时 detail 带一句能证明「对面是 LocalDream」的话。 */
    data class Probe(val ok: Boolean, val detail: String)

    /**
     * 探活。设置页的「测试连接」用它。
     *
     * 走 `POST /tokenize` 而不是 `GET /health`——后者在 LocalDream 上根本不存在，
     * 之前的实现因此把「服务正常」误报成「连不上」。
     */
    suspend fun probe(img: ImageConfig): Probe = withContext(Dispatchers.IO) {
        val base = baseOf(img)
        val payload = buildJsonObject { put("prompt", "a") }.toString().toRequestBody(jsonMedia)
        try {
            probeClient.newCall(
                Request.Builder().url("$base/tokenize").post(payload).build()
            ).execute().use { resp ->
                val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                if (resp.isSuccessful) {
                    val maxLength = runCatching {
                        json.parseToJsonElement(body).jsonObject["max_length"]?.jsonPrimitive?.intOrNull
                    }.getOrNull()
                    val who = if (maxLength != null) "LocalDream（提示词上限 $maxLength token）" else "LocalDream"
                    Probe(true, "已连上 $who，模型在 $base")
                } else {
                    Probe(false, "端口通了，但 $base/tokenize 返回 HTTP ${resp.code}。" + explainCode(resp.code))
                }
            }
        } catch (e: ConnectException) {
            Probe(false, "连不上 $base：8081 没有在监听。先在 LocalDream 里点一次「生成图像」把模型加载起来，再按 Home 切回来。")
        } catch (e: SocketTimeoutException) {
            Probe(false, "$base 有响应但 4 秒没回数据：LocalDream 可能被系统冻结，或模型正在加载。")
        } catch (e: IOException) {
            Probe(false, "连不上 $base：${e.javaClass.simpleName}${e.message?.let { " $it" }.orEmpty()}")
        }
    }

    /** 旧调用点兼容：只要一个布尔值。 */
    suspend fun health(img: ImageConfig): Boolean = probe(img).ok

    /**
     * 出一张图。
     *
     * @param prompt 已经拼好的英文 tag 串（[com.airoleplay.app.domain.ImagePrompt.buildLocal]）
     * @param onProgress 采样进度回调（当前步, 总步数）。LocalDream 每步推一条 progress，
     *        没有进度事件的后端不会调用它，UI 需要能退回不定态。
     * @return JPEG 字节，可直接交给 ImageStore
     */
    suspend fun generate(
        img: ImageConfig,
        prompt: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ByteArray = withContext(Dispatchers.IO) {
        val base = baseOf(img)
        if (prompt.isBlank()) throw IOException("提示词为空")

        val size = img.localSize.coerceIn(256, 1536)
        val payload = buildJsonObject {
            put("prompt", prompt)
            put("negative_prompt", negative)
            put("steps", img.localSteps.coerceIn(1, 50))
            put("cfg", 7)
            put("width", size)
            put("height", size)
            // 认这个参数的后端会直接回 JPEG；不认的会忽略它回 raw，下面两条路都接了
            put("output_format", "jpeg")
        }.toString().toRequestBody(jsonMedia)

        var lastStep = 0
        try {
            try {
                streamOnce(base, payload) { step, total ->
                    lastStep = step
                    onProgress(step, total)
                }
            } catch (e: IOException) {
                // 只重试「连接级」的断开：一条进度都没收到就断了，多半是复用了一条
                // 对面已经关掉的连接，或者上一张刚结束时对面还在收尾。重发一次的
                // 代价只有一个 TCP 握手。已经跑出进度再断的，是对面推理中途崩了
                // （内存不够/被冻结），重试只会白等一遍，直接把真实原因报给用户。
                if (!retryable(e)) throw e
                streamOnce(base, payload) { step, total ->
                    lastStep = step
                    onProgress(step, total)
                }
            }
        } catch (e: IOException) {
            throw IOException(hint(e, base, lastStep), e)
        }
    }

    /** 这个异常值不值得换条新连接重发一次。 */
    private fun retryable(e: IOException): Boolean {
        if (e is PrematureDrop) return !e.gotData
        val m = e.message.orEmpty()
        return m.contains("unexpected end", true) ||
            m.contains("Connection reset", true) ||
            m.contains("Broken pipe", true) ||
            m.contains("Socket closed", true) ||
            m.contains("connection closed", true)
    }

    /** 对面在响应中途关掉连接。带「是否已经出过进度」标记，决定要不要重试。 */
    private class PrematureDrop(message: String, val gotData: Boolean) : IOException(message)

    /**
     * 发一次 `/generate`，读完整个 SSE 流。
     *
     * 单独拆出来是为了让 [generate] 能安全重试；状态全在局部，重试不会串。
     */
    private fun streamOnce(
        base: String,
        payload: RequestBody,
        onProgress: (Int, Int) -> Unit
    ): ByteArray {
        var image: String? = null
        var format: String? = null
        var width = 0
        var height = 0
        var channels = 0
        var remoteError: String? = null
        var gotData = false

        generateClient.newCall(
            Request.Builder().url("$base/generate").post(payload)
                .header("Accept", "text/event-stream")
                // 明确告诉对面这张连接用完就废，别让两边对 keep-alive 的理解打架
                .header("Connection", "close")
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("本地服务返回 ${resp.code}，${explainCode(resp.code)}")
            }
            val source = resp.body?.source() ?: throw IOException("本地服务没有返回内容")
            try {
                while (true) {
                    // 用 readUtf8Line 的 null 当正常结束，不要用 exhausted()：
                    // 它在 chunked 流上会先探一个字节，对面没发终止块时同样抛 EOF，
                    // 但异常位置更靠前，把「图其实已经收到」的情况也一起打成失败。
                    val line = source.readUtf8Line() ?: break
                    // SSE 的 event: 行只是类型标签，真正的数据在 data: 行
                    if (!line.startsWith("data:")) continue
                    val body = line.removePrefix("data:").trim()
                    if (body.isEmpty() || body == "[DONE]") continue
                    val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                        ?: continue
                    gotData = true
                    when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                        "progress" -> {
                            // {"type":"progress","step":5,"total_steps":20,"image":"..."}
                            // image 是中间预览，只有 show_diffusion_process 打开时才有，不解析。
                            val step = obj["step"]?.jsonPrimitive?.intOrNull ?: 0
                            val total = obj["total_steps"]?.jsonPrimitive?.intOrNull
                                ?: obj["total"]?.jsonPrimitive?.intOrNull
                                ?: 0
                            if (total > 0) onProgress(step.coerceIn(0, total), total)
                        }
                        "complete" -> {
                            image = obj["image"]?.jsonPrimitive?.contentOrNull
                            format = obj["format"]?.jsonPrimitive?.contentOrNull
                            width = obj["width"]?.jsonPrimitive?.intOrNull ?: 0
                            height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
                            channels = obj["channels"]?.jsonPrimitive?.intOrNull ?: 0
                            // 拿到图就收手。服务端不一定在 complete 之后立刻关连接，
                            // 继续读会阻塞到读超时，把已经解出来的图白白丢掉。
                            break
                        }
                        "error", "request_error" -> {
                            remoteError = obj["message"]?.jsonPrimitive?.contentOrNull
                            break
                        }
                    }
                }
            } catch (e: IOException) {
                // 图已经完整收到，只是末尾没按 chunked 规范收尾：当成功。
                // 为一个少掉的 0 长度块把整张图丢掉，是最冤的一种失败。
                if (image == null) throw PrematureDrop(e.message ?: "连接被对面关掉了", gotData)
            }
        }

        val b64 = image ?: throw IOException(remoteError ?: "本地服务没返回图片")
        return decodeImage(b64, format, width, height, channels)
    }

    /**
     * 把 complete 里的 base64 变成真正的图片字节。
     *
     * 三条路：已经是 JPEG/PNG 就原样返回；`format:"raw"` 或带了 channels=3 就按
     * 裸 RGB 转码；都不是就按原字节交给上层，让 ImageStore 去判。
     */
    private fun decodeImage(b64: String, format: String?, width: Int, height: Int, channels: Int): ByteArray {
        val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }
            .getOrElse { throw IOException("返回的图片数据解不开") }

        if (isJpeg(bytes) || isPng(bytes)) return bytes

        val rawRgb = format.equals("raw", true) || channels == 3
        if (rawRgb) {
            if (width <= 0 || height <= 0) throw IOException("本地服务没给图片尺寸（raw 模式必须要）")
            if (channels != 3 && format.equals("raw", true)) {
                throw IOException("本地服务返回了 $channels 通道，只认 RGB")
            }
            if (bytes.size != width * height * 3) {
                throw IOException("图片数据长度不对：期望 ${width * height * 3}，实得 ${bytes.size}")
            }
            return rgbToJpeg(bytes, width, height)
        }
        return bytes
    }

    private fun isJpeg(b: ByteArray) =
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

    private fun isPng(b: ByteArray) =
        b.size >= 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() &&
            b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()

    /** 裸 RGB → ARGB 像素。单独拆出来是为了能在 JVM 单测里验通道顺序，不依赖 Bitmap。 */
    internal fun rgbToPixels(rgb: ByteArray, width: Int, height: Int): IntArray {
        val pixels = IntArray(width * height)
        var p = 0
        for (i in pixels.indices) {
            val r = rgb[p].toInt() and 0xFF
            val g = rgb[p + 1].toInt() and 0xFF
            val b = rgb[p + 2].toInt() and 0xFF
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            p += 3
        }
        return pixels
    }

    /** 裸 RGB → JPEG。512×512 是 26 万像素，循环几十毫秒，可接受。 */
    internal fun rgbToJpeg(rgb: ByteArray, width: Int, height: Int): ByteArray {
        val bmp = Bitmap.createBitmap(rgbToPixels(rgb, width, height), width, height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun explainCode(code: Int): String = when (code) {
        400 -> "请求被拒了，可能是尺寸或步数不在它支持的范围内。"
        404 -> "这个路径不存在——对面可能不是 LocalDream，或者版本太老。"
        405 -> "路径对了但方法不对，可能是别的服务占着 8081。"
        503 -> "模型还没加载好，在 LocalDream 里等它出第一张图再试。"
        in 500..599 -> "LocalDream 内部出错了，回 App 里重新加载一次模型。"
        else -> "状态码 $code。"
    }

    /**
     * 把异常翻译成人能照着做的提示。
     *
     * 「网络异常」是最没用的错误文案：它让人去查 WiFi，而真实原因八成是
     * 用户切回「境」的时候按了返回键，把 LocalDream 的后台进程关掉了。
     */
    private fun hint(e: IOException, base: String, lastStep: Int = 0): String = when {
        e is PrematureDrop && e.gotData ->
            "生成到一半连接断了（$base）：LocalDream 那台设备多半锁屏了、被系统冻结，或者内存不够把进程杀了。让它保持前台、插着电再试；总在同一张图上断就把尺寸降到 512。"
        e is PrematureDrop ->
            "连上了 $base，但对面收下请求就关了连接：多数是 LocalDream 里模型还没加载。先去 LocalDream 点一次「生成图像」，再按 Home 切回来出图。"
        e is ConnectException -> "连不上本地出图服务（$base）：8081 没有在监听。先在 LocalDream 里加载模型，再按 Home 回桌面切过来——按返回键会把它关掉。"
        e is SocketTimeoutException -> {
            when {
                e.message?.contains("connect", true) == true ->
                    "连不上本地出图服务（$base）：8081 没有在监听。先在 LocalDream 里加载模型，再按 Home 回桌面切过来。"
                lastStep > 0 ->
                    "本地出图卡住了：跑到第 $lastStep 步之后 5 分钟没有新进度。这台设备可能过热降频，或者内存不够；把尺寸降一档、步数减半再试。"
                else ->
                    "本地出图等了 5 分钟，一步都没跑起来。多半是模型还在加载或被系统冻结——回 LocalDream 看一眼，等它显示就绪再出图。"
            }
        }
        else -> e.message ?: "本地出图失败"
    }
}
