package com.airoleplay.app.net

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class UpdateInfo(
    val version: String = "",
    val build: Long = 0,
    val tag: String = "",
    val title: String = "",
    val notes: String = "",
    @SerialName("apk_name") val apkName: String = "",
    @SerialName("apk_size") val apkSize: Long = 0,
    val urls: List<String> = emptyList(),
    /** 主站算好的安装包摘要。老服务端不下发这个字段时为空，跳过校验即可。 */
    val sha256: String = "",
    @SerialName("published_at") val publishedAt: Long = 0
)

@Serializable
private data class UpdateResp(
    val ok: Boolean = false,
    val error: String = "",
    val latest: UpdateInfo? = null,
    val available: Boolean = false
)

@Serializable
data class Announcement(
    val id: Long,
    val title: String = "",
    val body: String = "",
    val level: String = "info",
    val force: Boolean = false,
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("expires_at") val expiresAt: Long = 0
)

@Serializable
private data class AnnounceResp(val items: List<Announcement> = emptyList())

/**
 * 版本更新与云公告。
 *
 * 查更新不直连 GitHub，而是问自己的服务端 —— 国内直连 api.github.com 经常超时，
 * 服务端查一次缓存十分钟，客户端只连自己的域名，稳定得多。
 *
 * 下载按「直连 → 镜像 → 服务端代理」的顺序试。镜像只是传输通道，内容可能被替换，
 * 所以**装之前必须验签**：解出 APK 的签名指纹，和本机已装的比对，不一致就丢弃。
 */
/**
 * 慢源熔断的判定窗口。
 *
 * 背景：下载按地址列表逐个试，第一个地址再慢也不会中途放弃，只有连续 120 秒
 * 收不到任何字节才换下一个。2026-12-13 就踩过这个坑——更新信息里的首个地址是
 * GitHub 直连，国内只有几 KB/s，8 MB 的包显示「还要 32 分钟」，而 1.6 MB/s 的
 * 境内镜像排在列表后面根本没轮到。
 *
 * 所以连上后先观察一小段时间：下得实在太慢就主动放弃，让下一条通道有机会上岗。
 * 只在前 [SLOW_PROBE_MS] 内、且已下字节还不多时判慢——中途抖动不该把一次
 * 快完成的下载掐掉。
 */
internal const val SLOW_PROBE_MS = 4_000L

/** 已经下到这么多字节就说明通道是通的，不再判慢。 */
internal const val SLOW_PROBE_MAX_BYTES = 1_500_000L

/** 低于这个速度视为「慢得没救」，换下一条。 */
internal const val SLOW_MIN_BYTES_PER_SEC = 200L * 1024

/** 这条通道是不是慢到不值得等。纯函数，方便单测。 */
internal fun hopelesslySlow(done: Long, elapsedMs: Long): Boolean {
    if (elapsedMs < SLOW_PROBE_MS) return false
    if (done >= SLOW_PROBE_MAX_BYTES) return false
    return done * 1000 / elapsedMs < SLOW_MIN_BYTES_PER_SEC
}

class UpdateClient(private val ctx: Context, private val base: String = CloudClient.BASE) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val prefs = ctx.applicationContext.getSharedPreferences("jing_update", Context.MODE_PRIVATE)

    /** 本机版本号，例如 3.5.0。 */
    val currentVersion: String by lazy {
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            pi.versionName.orEmpty()
        }.getOrDefault("")
    }

    /** 已经提示过「稍后」的版本，同一个版本不反复弹。 */
    private var dismissedVersion: String
        get() = prefs.getString("dismissed", "").orEmpty()
        set(v) { prefs.edit().putString("dismissed", v).apply() }

    private var seenAnnounce: Long
        get() = prefs.getLong("seen_announce", 0L)
        set(v) { prefs.edit().putLong("seen_announce", v).apply() }

    suspend fun check(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$base/api/v1/app/update?current=${java.net.URLEncoder.encode(currentVersion, "UTF-8")}")
                .get().build()
            val text = client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw CloudException("HTTP ${r.code}", r.code)
                r.body?.string().orEmpty()
            }
            val resp = json.decodeFromString(UpdateResp.serializer(), text)
            if (!resp.ok) return@withContext Result.success(null)
            val latest = resp.latest ?: return@withContext Result.success(null)
            if (!resp.available) return@withContext Result.success(null)
            if (latest.version == dismissedVersion) return@withContext Result.success(null)
            Result.success(latest)
        } catch (e: Throwable) {
            Result.failure(if (e is CloudException) e else CloudException(e.message ?: "网络不通"))
        }
    }

    suspend fun announcements(): Result<List<Announcement>> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$base/api/v1/announce").get().build()
            val text = client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw CloudException("HTTP ${r.code}", r.code)
                r.body?.string().orEmpty()
            }
            val all = json.decodeFromString(AnnounceResp.serializer(), text).items
            // 强制公告每次都弹；普通公告只弹一次
            Result.success(all.filter { it.force || it.id > seenAnnounce })
        } catch (e: Throwable) {
            Result.failure(if (e is CloudException) e else CloudException(e.message ?: "网络不通"))
        }
    }

    fun markAnnounceSeen(ids: List<Long>) {
        if (ids.isEmpty()) return
        seenAnnounce = maxOf(seenAnnounce, ids.max())
    }

    fun dismiss(version: String) { dismissedVersion = version }

    // ---------- 下载与安装 ----------

    /** 下载进度回调：已下字节 / 总字节（总字节未知时为 0）。 */
    fun interface Progress { fun on(done: Long, total: Long) }

    data class DownloadResult(val file: File, val via: String)

    /**
     * 依次尝试各个地址，第一个能下完的返回。
     *
     * 每一条都在下完立刻验签，验不过就删掉换下一条 —— 宁可多试几次，
     * 也不能把一个被改过的包递给系统安装器。
     */
    suspend fun download(info: UpdateInfo, onProgress: Progress): Result<DownloadResult> = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "jing-${info.version}.apk")
        val tried = linkedSetOf<String>()

        val candidates = info.urls + listOf("$base/api/v1/app/download")
        // 两遍：第一遍带慢源熔断，遇到龟速立刻换下一条；全都没成再走第二遍，
        // 这一遍不熔断——万一刚才只是网络抖动，宁可慢也要把包下完。
        for (guarded in booleanArrayOf(true, false)) {
            for ((index, url) in candidates.withIndex()) {
                tried += url
                val tmp = File(dir, "part-$index.apk")
                val ok = runCatching { fetch(url, tmp, info.apkSize, guarded, onProgress) }.getOrDefault(false)
                if (!ok) {
                    tmp.delete()
                    continue
                }
                // 先比摘要：主站给了 sha256 就说明这个包应当长什么样。
                // 大小对但内容被换过的情况（镜像劫持）在这一步就能拦下，不必等到验签。
                if (info.sha256.isNotBlank() && !sha256Matches(tmp, info.sha256)) {
                    tmp.delete()
                    continue
                }
                if (!verifySignature(tmp)) {
                    tmp.delete()
                    continue
                }
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                return@withContext Result.success(DownloadResult(target, url))
            }
        }
        Result.failure(CloudException("所有下载通道都失败了（已试 ${tried.size} 个），请稍后再试"))
    }

    private fun fetch(url: String, dst: File, expectSize: Long, guarded: Boolean, onProgress: Progress): Boolean {
        val req = Request.Builder().url(url).get()
            .header("User-Agent", "jing-android/$currentVersion")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val body = resp.body ?: return false
            val total = if (expectSize > 0) expectSize else body.contentLength().let { if (it > 0) it else 0L }
            // 换了一条通道就从 0 重新报进度，否则进度条会停在上一跳的位置
            onProgress.on(0L, total)
            val started = SystemClock.elapsedRealtime()
            dst.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress.on(done, total)
                        // 龟速通道早退，把机会让给下一条；第二遍不熔断
                        if (guarded && hopelesslySlow(done, SystemClock.elapsedRealtime() - started)) {
                            return false
                        }
                    }
                }
            }
            // 大小对不上就是被截断或被替换了
            if (expectSize > 0 && dst.length() != expectSize) return false
            return dst.length() > 0
        }
    }

    private fun sha256Matches(file: File, expected: String): Boolean = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        val actual = md.digest().joinToString("") { b -> "%02x".format(b) }
        actual.equals(expected.trim(), ignoreCase = true)
    }.getOrDefault(false)

    /**
     * 校验下载的 APK 与本机已装应用签名一致。
     *
     * 这是整个更新链路的安全底线：镜像和代理都可能返回被改过的包，
     * 而系统安装器对「同包名不同签名」会直接拒绝安装，但对「同签名但被篡改内容」
     * 不会拦 —— 篡改内容（比如改代码）签名就一定不同，所以比对指纹足够。
     */
    fun verifySignature(file: File): Boolean {
        val mine = signatureOf(ctx.packageName) ?: return false
        val theirs = archiveSignatureOf(file) ?: return false
        return mine == theirs
    }

    private fun signatureOf(pkg: String): String? = runCatching {
        val pi = ctx.packageManager.getPackageInfo(pkg, signingFlags())
        digestOf(pi)
    }.getOrNull()

    private fun archiveSignatureOf(file: File): String? = runCatching {
        val pi = ctx.packageManager.getPackageArchiveInfo(file.absolutePath, signingFlags()) ?: return null
        digestOf(pi)
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun digestOf(pi: android.content.pm.PackageInfo): String? {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pi.signingInfo ?: return null
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            pi.signatures
        } ?: return null
        if (sigs.isEmpty()) return null
        // 多签名时按指纹排序拼接，避免顺序差异导致误判
        return sigs.map {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
        }.sorted().joinToString(",")
    }

    /** 拉起系统安装器。返回 false 表示系统不让装（缺权限或未知来源被禁）。 */
    fun install(file: File): Boolean {
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
