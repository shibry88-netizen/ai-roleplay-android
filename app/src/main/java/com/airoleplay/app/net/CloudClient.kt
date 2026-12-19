package com.airoleplay.app.net

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.airoleplay.app.data.SkillFile
import com.airoleplay.app.data.SkillItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class CloudUser(
    val id: Long,
    val email: String,
    val role: String = "normal",
    val quota: Long = 0,
    val used: Long = 0,
    val name: String = "",
    @SerialName("created_at") val createdAt: Long = 0
) {
    val isAdmin: Boolean get() = role == "admin"
}

@Serializable
data class CloudSession(
    val token: String,
    val refresh: String,
    @SerialName("expires_in") val expiresIn: Long = 7200,
    val user: CloudUser
)

@Serializable
data class CloudObject(
    val key: String,
    val kind: String,
    val size: Long,
    @SerialName("sha256") val sha: String = "",
    @SerialName("updated_at") val updatedAt: Long = 0
)

@Serializable
data class CloudTomb(
    val key: String,
    val kind: String,
    val at: Long = 0
)

@Serializable
data class StorageState(
    val used: Long = 0,
    val quota: Long = 0,
    val objects: List<CloudObject> = emptyList(),
    val tombs: List<CloudTomb> = emptyList()
)

@Serializable
data class TemplateItem(
    val id: Long,
    val title: String,
    val summary: String = "",
    val tag: String = "",
    val downloads: Long = 0,
    val cover: String = "",
    val author: String = "",
    @SerialName("created_at") val createdAt: Long = 0,
    val payload: String = "",
    /** 官方模板才会掷概率事件。只是个角标，概率本身不随模板下发。 */
    val official: Boolean = false,
    /** single = 单人角色；duo = 双人（{"duo":[A,B]}）；gameplay = 玩法任务；group = 群聊（≥3 人）。 */
    val kind: String = "single",
    /** 管理员置顶标记：置顶模板排在模板列表最前。 */
    val pinned: Boolean = false
)

/** 概率事件池里的一条。 */
@Serializable
data class EventItem(
    val id: String = "",
    val text: String = "",
    val weight: Int = 1,
    val once: Boolean = false
)

@Serializable
private data class EventRollResp(val event: EventItem? = null)

/** 管理员看到的完整事件配置。普通用户拿不到这个结构。 */
@Serializable
data class EventConfig(
    val id: Long = 0,
    val title: String = "",
    val official: Boolean = false,
    @SerialName("event_chance") val chance: Int = 0,
    @SerialName("event_cooldown") val cooldown: Int = 0,
    val events: List<EventItem> = emptyList()
)

@Serializable
private data class EventConfigPut(
    val official: Boolean,
    @SerialName("event_chance") val chance: Int,
    @SerialName("event_cooldown") val cooldown: Int,
    val events: List<EventItem>
)

@Serializable
data class AdminUser(
    val id: Long,
    val email: String,
    val role: String = "normal",
    val quota: Long = 0,
    val used: Long = 0,
    val name: String = "",
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("last_login") val lastLogin: Long = 0,
    val objects: Long = 0
)

@Serializable
data class InviteItem(
    val code: String,
    @SerialName("max_uses") val maxUses: Int = 1,
    val uses: Int = 0,
    @SerialName("expires_at") val expiresAt: Long = 0,
    val note: String = "",
    @SerialName("created_at") val createdAt: Long = 0
)

@Serializable
private data class ErrBody(val error: String = "", val message: String = "")

@Serializable
private data class MeResp(val user: CloudUser)

@Serializable
private data class CodeResp(val ok: Boolean = true, val ttl: Int = 600)

@Serializable
data class VerifyStart(
    val ok: Boolean = true,
    @SerialName("ttl") val ttl: Int = 900,
    val ticket: String = ""
)

@Serializable
private data class VerifyStatus(
    val ok: Boolean = true,
    val verified: Boolean = false,
    val email: String = ""
)

@Serializable
private data class TemplateList(val items: List<TemplateItem> = emptyList())

@Serializable
private data class SkillList(val items: List<SkillItem> = emptyList())

@Serializable
private data class SkillUpload(
    val name: String,
    val summary: String,
    val body: String,
    val files: List<SkillFile> = emptyList()
)

@Serializable
private data class UserList(val items: List<AdminUser> = emptyList())

@Serializable
private data class InviteList(val items: List<InviteItem> = emptyList())

@Serializable
private data class CodesResp(val codes: List<String> = emptyList())

class CloudException(message: String, val status: Int = 0) : IOException(message)

/**
 * 云端接口。
 *
 * 这里只用 OkHttp + kotlinx.serialization，不引 Retrofit —— 接口一共十来个，
 * 多一层抽象反而要写更多样板。所有方法都在 IO 线程，返回 Result 由调用方决定怎么提示。
 */
class CloudClient(private val ctx: Context, private val base: String = BASE) {

    companion object {
        const val BASE = "https://roleplay.lucifer.yoga"
        private const val PREFS = "jing_cloud"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    var token: String? by mutableStateOf(prefs.getString("token", null))
        private set

    var me: CloudUser? by mutableStateOf(loadUser())
        private set

    val loggedIn: Boolean get() = token != null

    private fun loadUser(): CloudUser? {
        val raw = prefs.getString("user", null) ?: return null
        return runCatching { json.decodeFromString<CloudUser>(raw) }.getOrNull()
    }

    private fun saveSession(s: CloudSession) {
        token = s.token
        me = s.user
        prefs.edit()
            .putString("token", s.token)
            .putString("refresh", s.refresh)
            .putString("user", json.encodeToString(CloudUser.serializer(), s.user))
            .apply()
    }

    fun updateQuota(used: Long, quota: Long) {
        val u = me ?: return
        me = u.copy(used = used, quota = quota)
        prefs.edit().putString("user", json.encodeToString(CloudUser.serializer(), me!!)).apply()
    }

    /** 只清会话，保留「自动同步」「同步密钥」这些用户设置。 */
    fun clearSession() {
        token = null
        me = null
        prefs.edit()
            .remove("token")
            .remove("refresh")
            .remove("user")
            .apply()
    }

    /** 彻底清空本机云端相关数据，包括设置。仅在用户主动重置时用。 */
    fun clear() {
        clearSession()
        prefs.edit().clear().apply()
    }

    private var autoSyncState by mutableStateOf(prefs.getBoolean("auto_sync", true))
    var autoSync: Boolean
        get() = autoSyncState
        set(v) {
            autoSyncState = v
            prefs.edit().putBoolean("auto_sync", v).apply()
        }

    private var secretsState by mutableStateOf(prefs.getBoolean("sync_secrets", false))
    var syncSecrets: Boolean
        get() = secretsState
        set(v) {
            secretsState = v
            prefs.edit().putBoolean("sync_secrets", v).apply()
        }

    /**
     * 上次同步的对象哈希表，用来推断哪些被删了。
     *
     * 必须按账号分开存：同一台手机换账号登录时，如果沿用上一个人的索引，
     * 新账号云端里「本机没有」的对象会被当成删除项批量清掉。
     */
    var syncIndex: String
        get() = prefs.getString("sync_index_" + (me?.id ?: 0L), "").orEmpty()
        set(v) {
            prefs.edit().putString("sync_index_" + (me?.id ?: 0L), v).apply()
        }

    var lastSync: Long by mutableStateOf(prefs.getLong("last_sync", 0L))
        private set

    fun markSynced(at: Long = System.currentTimeMillis() / 1000) {
        lastSync = at
        prefs.edit().putLong("last_sync", at).apply()
    }

    // ---------- 底层 ----------

    /**
     * query 值单独编码。
     *
     * key 拼进 URL 再交给 OkHttp 是不够的：它只编码非 ASCII，`&`、`+`、`#` 会原样保留，
     * 一个带 `&` 的 key 就能把参数拆成两半，服务端读到的是截断后的 key。
     */
    private fun q(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    private fun build(method: String, path: String, body: okhttp3.RequestBody? = null, auth: Boolean = true): Request {
        val b = Request.Builder().url(base + path).method(method, body)
        if (auth) token?.let { b.header("Authorization", "Bearer $it") }
        return b.build()
    }

    private fun parseError(code: Int, text: String): CloudException {
        val msg = runCatching { json.decodeFromString(ErrBody.serializer(), text).message }.getOrNull()
        return CloudException(if (!msg.isNullOrBlank()) msg else "HTTP $code", code)
    }

    private fun exec(req: Request): String {
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw parseError(resp.code, text)
            return text
        }
    }

    /** 刷新会话时只允许一个线程进去，其余的在锁上等，等到直接复用结果。 */
    private val refreshLock = Any()

    /** 401 时自动刷新一次再重试，用户看不到「登录过期」这种噪音。 */
    private fun execAuth(req: Request): String {
        val used = token
        return try {
            exec(req)
        } catch (e: CloudException) {
            if (e.status != 401 || !refreshBlocking(used)) throw e
            // req 的 Authorization 头是 build() 那一刻写死的，刷新完直接重试还是旧 token，
            // 必然再吃一个 401。必须拿新 token 重建一次。
            exec(withToken(req))
        }
    }

    private fun withToken(req: Request): Request {
        val b = req.newBuilder()
        val t = token
        if (t != null) b.header("Authorization", "Bearer $t") else b.removeHeader("Authorization")
        return b.build()
    }

    /**
     * 刷新会话。并发安全：多个请求同时 401 时只会真正刷一次。
     *
     * [stale] 是调用方这次请求用的 access token。等锁期间如果 token 已经变了，
     * 说明别的线程刷过了，直接返回成功，让调用方带新 token 重试即可——
     * 否则第二个请求会拿着已被轮换掉的 refresh 去换，服务端 401，客户端再把登录态清空，
     * 用户看到的就是「老是掉登录」。
     */
    private fun refreshBlocking(stale: String?): Boolean = synchronized(refreshLock) {
        val current = token
        if (current != null && current != stale) {
            true
        } else {
            val rt = prefs.getString("refresh", null)
            if (rt == null) {
                false
            } else {
                try {
                    val body = """{"refresh":${json.encodeToString(String.serializer(), rt)}}"""
                        .toRequestBody("application/json".toMediaType())
                    val text = exec(build("POST", "/api/v1/auth/refresh", body, auth = false))
                    saveSession(json.decodeFromString(CloudSession.serializer(), text))
                    true
                } catch (e: CloudException) {
                    // 服务端明确不认这组凭证才登出。5xx 是它自己的问题，不该连坐用户。
                    if (e.status == 401 || e.status == 403) clearSession()
                    false
                } catch (e: IOException) {
                    // 超时、断网、DNS 失败：登录态留着，下一次请求再试。
                    false
                }
            }
        }
    }

    // ---------- 账号 ----------

    suspend fun sendCode(email: String): Result<Int> = io {
        val body = """{"email":${json.encodeToString(String.serializer(), email)}}"""
            .toRequestBody("application/json".toMediaType())
        val text = exec(build("POST", "/api/v1/auth/code", body, auth = false))
        json.decodeFromString(CodeResp.serializer(), text).ttl
    }

    /** 发确认邮件。返回的 ticket 用来轮询「用户点了没有」。 */
    suspend fun startVerify(email: String): Result<VerifyStart> = io {
        val body = """{"email":${json.encodeToString(String.serializer(), email)}}"""
            .toRequestBody("application/json".toMediaType())
        json.decodeFromString(VerifyStart.serializer(), exec(build("POST", "/api/v1/auth/verify/start", body, auth = false)))
    }

    suspend fun verifyStatus(ticket: String): Result<Boolean> = io {
        val body = """{"ticket":${json.encodeToString(String.serializer(), ticket)}}"""
            .toRequestBody("application/json".toMediaType())
        json.decodeFromString(VerifyStatus.serializer(), exec(build("POST", "/api/v1/auth/verify/status", body, auth = false))).verified
    }

    /** App 内直接输 6 位码，不等用户去点邮件里的按钮。 */
    suspend fun confirmVerify(email: String, code: String): Result<Unit> = io {
        val body = buildString {
            append("{")
            append("\"email\":").append(json.encodeToString(String.serializer(), email)).append(",")
            append("\"code\":").append(json.encodeToString(String.serializer(), code))
            append("}")
        }.toRequestBody("application/json".toMediaType())
        exec(build("POST", "/api/v1/auth/verify/confirm", body, auth = false))
        Unit
    }

    /** 注册。邮箱必须先确认过，服务端会拦。 */
    suspend fun register(email: String, password: String, invite: String): Result<CloudSession> = io {
        val body = buildString {
            append("{")
            append("\"email\":").append(json.encodeToString(String.serializer(), email)).append(",")
            append("\"password\":").append(json.encodeToString(String.serializer(), password)).append(",")
            append("\"invite\":").append(json.encodeToString(String.serializer(), invite))
            append("}")
        }.toRequestBody("application/json".toMediaType())
        val s = json.decodeFromString(CloudSession.serializer(), exec(build("POST", "/api/v1/auth/register", body, auth = false)))
        saveSession(s)
        s
    }

    suspend fun login(email: String, password: String): Result<CloudSession> = io {
        val body = buildString {
            append("{")
            append("\"email\":").append(json.encodeToString(String.serializer(), email)).append(",")
            append("\"password\":").append(json.encodeToString(String.serializer(), password))
            append("}")
        }.toRequestBody("application/json".toMediaType())
        val s = json.decodeFromString(CloudSession.serializer(), exec(build("POST", "/api/v1/auth/login", body, auth = false)))
        saveSession(s)
        s
    }

    suspend fun refreshMe(): Result<CloudUser> = io {
        val text = execAuth(build("GET", "/api/v1/me"))
        val u = json.decodeFromString(MeResp.serializer(), text).user
        me = u
        prefs.edit().putString("user", json.encodeToString(CloudUser.serializer(), u)).apply()
        u
    }

    suspend fun rename(name: String): Result<Unit> = io {
        val body = """{"name":${json.encodeToString(String.serializer(), name)}}""".toRequestBody("application/json".toMediaType())
        execAuth(build("POST", "/api/v1/me/name", body))
        me?.let { me = it.copy(name = name) }
        Unit
    }

    suspend fun changePassword(old: String, new: String): Result<Unit> = io {
        val body = buildString {
            append("{\"old\":").append(json.encodeToString(String.serializer(), old))
            append(",\"new\":").append(json.encodeToString(String.serializer(), new)).append("}")
        }.toRequestBody("application/json".toMediaType())
        execAuth(build("POST", "/api/v1/me/password", body))
        Unit
    }

    suspend fun logout() {
        val rt = prefs.getString("refresh", null)
        if (rt != null) {
            runCatching {
                withContext(Dispatchers.IO) {
                    val body = """{"refresh":${json.encodeToString(String.serializer(), rt)}}"""
                        .toRequestBody("application/json".toMediaType())
                    exec(build("POST", "/api/v1/auth/logout", body, auth = false))
                }
            }
        }
        // 主动退出只清会话：下次登录不该发现同步开关被重置了
        clearSession()
    }

    // ---------- 存储 ----------

    suspend fun storage(since: Long = 0): Result<StorageState> = io {
        json.decodeFromString(StorageState.serializer(), execAuth(build("GET", "/api/v1/storage?since=$since")))
    }

    suspend fun putObject(kind: String, key: String, bytes: ByteArray): Result<Unit> = io {
        val body = bytes.toRequestBody("application/octet-stream".toMediaType())
        execAuth(build("PUT", "/api/v1/storage/object?kind=$kind&key=${q(key)}", body))
        Unit
    }

    suspend fun getObject(kind: String, key: String): Result<ByteArray> = io {
        val req = build("GET", "/api/v1/storage/object?kind=$kind&key=${q(key)}")
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw parseError(resp.code, resp.body?.string().orEmpty())
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun deleteObject(kind: String, key: String): Result<Unit> = io {
        execAuth(build("DELETE", "/api/v1/storage/object?kind=$kind&key=${q(key)}"))
        Unit
    }

    suspend fun batchDelete(pairs: List<Pair<String, String>>): Result<Int> = io {
        val arr = pairs.joinToString(",") { (k, v) -> """{"kind":${json.encodeToString(String.serializer(), k)},"key":${json.encodeToString(String.serializer(), v)}}""" }
        val body = """{"deletes":[$arr]}""".toRequestBody("application/json".toMediaType())
        val text = execAuth(build("POST", "/api/v1/storage/batch-delete", body))
        runCatching { text.substringAfter("\"deleted\":").substringBefore(",").toInt() }.getOrDefault(pairs.size)
    }

    // ---------- 模板 ----------

    /**
     * 模板列表。默认拉全部（客户端按 tab 分类），传 [kind] 时由服务端按类型过滤。
     */
    suspend fun templates(q: String = "", kind: String = ""): Result<List<TemplateItem>> = io {
        val url = buildString {
            append("/api/v1/templates?q=")
            append(java.net.URLEncoder.encode(q, "UTF-8"))
            if (kind.isNotBlank()) {
                append("&kind=")
                append(java.net.URLEncoder.encode(kind, "UTF-8"))
            }
        }
        val text = execAuth(build("GET", url))
        json.decodeFromString(TemplateList.serializer(), text).items
    }

    suspend fun template(id: Long): Result<TemplateItem> = io {
        json.decodeFromString(TemplateItem.serializer(), execAuth(build("GET", "/api/v1/templates/$id")))
    }

    /** 取用计数。纯统计，失败不影响本地导入。 */
    suspend fun takeTemplate(id: Long): Result<Unit> = io {
        val body = "{}".toRequestBody("application/json".toMediaType())
        execAuth(build("POST", "/api/v1/templates/$id/take", body))
        Unit
    }

    /**
     * 每轮对话前掷一次骰子，由服务端决定这轮是否发生特殊事件。
     *
     * 返回 null 有四种可能：不是模板角色、没登录、超时、服务端没掷中。
     * 全部当作「这轮没有事件」，绝不挡着对话 —— 小概率事件晚一轮出现没人会察觉，
     * 但为它卡住聊天是本末倒置。
     */
    suspend fun rollEvent(tplId: Long, chatId: String): EventItem? {
        if (tplId <= 0L || !loggedIn) return null
        return withTimeoutOrNull(3_000) {
            runCatching {
                withContext(Dispatchers.IO) {
                    val body = """{"chat":${json.encodeToString(String.serializer(), chatId)}}"""
                        .toRequestBody("application/json".toMediaType())
                    val text = execAuth(build("POST", "/api/v1/templates/$tplId/event", body))
                    json.decodeFromString(EventRollResp.serializer(), text).event
                }
            }.getOrNull()
        }
    }

    suspend fun templateEvents(id: Long): Result<EventConfig> = io {
        json.decodeFromString(
            EventConfig.serializer(),
            execAuth(build("GET", "/api/v1/admin/templates/$id/events"))
        )
    }

    suspend fun saveTemplateEvents(
        id: Long,
        official: Boolean,
        chance: Int,
        cooldown: Int,
        events: List<EventItem>
    ): Result<Int> = io {
        val body = json.encodeToString(
            EventConfigPut.serializer(),
            EventConfigPut(official, chance, cooldown, events)
        ).toRequestBody("application/json".toMediaType())
        execAuth(build("PUT", "/api/v1/admin/templates/$id/events", body))
        events.count { it.text.isNotBlank() }
    }

    suspend fun uploadTemplate(
        title: String,
        summary: String,
        tag: String,
        payload: String,
        cover: ByteArray?,
        kind: String = "single"
    ): Result<Long> = io {
        val meta = buildString {
            append("{\"title\":").append(json.encodeToString(String.serializer(), title))
            append(",\"summary\":").append(json.encodeToString(String.serializer(), summary))
            append(",\"tag\":").append(json.encodeToString(String.serializer(), tag))
            // kind 必须显式带上：服务端靠它决定要不要校验「正好两个角色」，
            // 漏了就一律按单人存，双人模板取用时会被当成一个角色解析失败。
            append(",\"kind\":").append(json.encodeToString(String.serializer(), kind))
            append("}")
        }
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("meta", meta)
            .addFormDataPart("payload", payload)
        if (cover != null && cover.isNotEmpty()) {
            mb.addFormDataPart("cover", "cover.jpg", cover.toRequestBody("image/jpeg".toMediaType()))
        }
        val text = execAuth(build("POST", "/api/v1/admin/templates", mb.build()))
        runCatching { text.substringAfter("\"id\":").substringBefore("}").trim().toLong() }.getOrElse { 0L }
    }

    /**
     * 管理员编辑任意云端模板：标题、简介、标签、类型、内容全量覆盖，封面可换可去。
     *
     * 与服务端上传接口用同一套 multipart 字段；[cover] 非空时替换封面，
     * [removeCover] 为 true 且没有新封面时去掉旧封面，两者都没有则保持原封面不动。
     */
    suspend fun updateTemplate(
        id: Long,
        title: String,
        summary: String,
        tag: String,
        payload: String,
        cover: ByteArray? = null,
        removeCover: Boolean = false,
        kind: String = "single"
    ): Result<Unit> = io {
        val meta = buildString {
            append("{\"title\":").append(json.encodeToString(String.serializer(), title))
            append(",\"summary\":").append(json.encodeToString(String.serializer(), summary))
            append(",\"tag\":").append(json.encodeToString(String.serializer(), tag))
            append(",\"kind\":").append(json.encodeToString(String.serializer(), kind))
            append("}")
        }
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("meta", meta)
            .addFormDataPart("payload", payload)
        if (removeCover) mb.addFormDataPart("remove_cover", "1")
        if (cover != null && cover.isNotEmpty()) {
            mb.addFormDataPart("cover", "cover.jpg", cover.toRequestBody("image/jpeg".toMediaType()))
        }
        execAuth(build("PUT", "/api/v1/admin/templates/$id", mb.build()))
        Unit
    }

    /** 管理员置顶 / 取消置顶云端模板。 */
    suspend fun setTemplatePinned(id: Long, pinned: Boolean): Result<Unit> = io {
        val body = """{"pinned":$pinned}""".toRequestBody("application/json".toMediaType())
        execAuth(build("PUT", "/api/v1/admin/templates/$id/pin", body))
        Unit
    }

    suspend fun deleteTemplate(id: Long): Result<Unit> = io {
        execAuth(build("DELETE", "/api/v1/admin/templates/$id"))
        Unit
    }

    // ---------- 技能 ----------

    suspend fun skills(): Result<List<SkillItem>> = io {
        json.decodeFromString(SkillList.serializer(), execAuth(build("GET", "/api/v1/skills"))).items
    }

    suspend fun skill(id: Long): Result<SkillItem> = io {
        json.decodeFromString(SkillItem.serializer(), execAuth(build("GET", "/api/v1/skills/$id")))
    }

    suspend fun uploadSkill(
        name: String,
        summary: String,
        body: String,
        files: List<SkillFile> = emptyList()
    ): Result<Long> = io {
        val payload = json.encodeToString(SkillUpload.serializer(), SkillUpload(name, summary, body, files))
        val text = execAuth(build("POST", "/api/v1/skills", payload.toRequestBody("application/json".toMediaType())))
        runCatching { text.substringAfter("\"id\":").substringBefore(",").substringBefore("}").trim().toLong() }
            .getOrElse { 0L }
    }

    suspend fun deleteSkill(id: Long): Result<Unit> = io {
        execAuth(build("DELETE", "/api/v1/skills/$id"))
        Unit
    }

    // ---------- 管理 ----------

    suspend fun adminUsers(): Result<List<AdminUser>> = io {
        val text = execAuth(build("GET", "/api/v1/admin/users"))
        json.decodeFromString(UserList.serializer(), text).items
    }

    suspend fun updateUser(id: Long, quota: Long? = null, role: String? = null): Result<Unit> = io {
        val parts = mutableListOf<String>()
        if (quota != null) parts += "\"quota\":$quota"
        if (role != null) parts += "\"role\":${json.encodeToString(String.serializer(), role)}"
        val body = "{${parts.joinToString(",")}}".toRequestBody("application/json".toMediaType())
        execAuth(build("POST", "/api/v1/admin/users/$id", body))
        Unit
    }

    suspend fun invites(): Result<List<InviteItem>> = io {
        val text = execAuth(build("GET", "/api/v1/admin/invites"))
        json.decodeFromString(InviteList.serializer(), text).items
    }

    suspend fun createInvites(count: Int, maxUses: Int, days: Int, note: String): Result<List<String>> = io {
        val body = """{"count":$count,"max_uses":$maxUses,"days":$days,"note":${json.encodeToString(String.serializer(), note)}}"""
            .toRequestBody("application/json".toMediaType())
        val text = execAuth(build("POST", "/api/v1/admin/invites", body))
        json.decodeFromString(CodesResp.serializer(), text).codes
    }

    suspend fun revokeInvite(code: String): Result<Unit> = io {
        execAuth(build("DELETE", "/api/v1/admin/invites/$code"))
        Unit
    }

    private suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: Throwable) {
            Result.failure(if (e is CloudException) e else CloudException(e.message ?: "网络不通"))
        }
    }
}
