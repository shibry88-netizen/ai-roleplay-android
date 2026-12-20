package com.airoleplay.app.data

import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.CloudException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * 本地数据与云端的同步。
 *
 * 不做「整包上传」，一条对话/一个角色就是一个对象：这样 500 MB 的额度才有意义，
 * 删掉一条也不用重传别的东西。
 *
 * 判断「要不要传」不靠时间戳，靠内容哈希 —— 改一个字就换一个 sha，
 * 多台设备同时改也只是后者覆盖前者，不会出现时间线错乱。
 * 删除靠「上次同步记录里有、这次本地没有」来推断，所以离线删的东西联网后会自己补删。
 */
class CloudSync(
    private val store: Store,
    private val cloud: CloudClient,
    private val context: android.content.Context
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    /** 上次同步成功的「对象 → 哈希」快照，用来判断哪些被删了。 */
    private var index: MutableMap<String, String> = mutableMapOf()

    private fun loadIndex() {
        val raw = cloud.syncIndex
        if (raw.isBlank()) return
        runCatching { index = json.decodeFromString<Map<String, String>>(raw).toMutableMap() }
    }

    private fun saveIndex() {
        cloud.syncIndex = json.encodeToString(index)
    }

    // ---------- 本地清单 ----------

    companion object {
        /**
         * 把任意 id 压成服务端认的 key 片段：`[A-Za-z0-9._-]`，首字符必须是字母或数字。
         *
         * 不能用 `isLetterOrDigit()`：它对中文、全角字母、假名都返回 true，中文 id 会被原样留下，
         * 服务端按「key 不合法」把整次同步拒掉，而报错文案完全指向不了真正的原因。
         * 长度留 72：加 `c_`/`a_` 这类前缀后仍远小于服务端的 128。
         */
        internal fun safeId(id: String): String {
            fun ascii(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9'
            val cleaned = id.map { c -> if (ascii(c) || c == '-' || c == '_' || c == '.') c else '_' }.joinToString("")
            val trimmed = cleaned.takeLast(72)
            return if (trimmed.firstOrNull()?.let(::ascii) == true) trimmed else "x$trimmed"
        }
    }

    private fun manifest(): Map<String, Pair<String, ByteArray>> {
        val d = store.data.value
        val out = LinkedHashMap<String, Pair<String, ByteArray>>()

        // 模板：只有设定，state 是初始值。游玩进度在 save 里，不在这里。
        d.characters.filterNot { it.builtIn }.forEach { c ->
            val key = "c_" + safeId(c.id)
            out["char\u0000$key"] = key to json.encodeToString(Character.serializer(), c).toByteArray()
            // 头像是本地文件，单独作为一个对象传，别塞进 JSON 里当路径
            val path = c.avatar
            if (!path.isNullOrBlank()) {
                val f = java.io.File(path)
                if (f.exists() && f.length() in 1..(2L * 1024 * 1024)) {
                    val ak = "a_" + safeId(c.id)
                    out["other\u0000$ak"] = ak to f.readBytes()
                }
            }
        }
        // 存档：进度 + 设定快照 + 这一局的对话与记忆。单独一个 kind，
        // 换设备能接着玩，但不会和模板混在一起。
        d.saves.forEach { sv ->
            val key = "s_" + safeId(sv.id)
            out["save\u0000$key"] = key to json.encodeToString(SaveSlot.serializer(), sv).toByteArray()
        }
        d.worlds.filter { it.custom }.forEach { w ->
            val key = "w_" + safeId(w.id)
            out["world\u0000$key"] = key to json.encodeToString(World.serializer(), w).toByteArray()
        }
        d.groups.filterNot { it.builtIn }.forEach { g ->
            val key = "g_" + safeId(g.id)
            out["group\u0000$key"] = key to json.encodeToString(GroupChat.serializer(), g).toByteArray()
        }
        d.chats.forEach { c ->
            val key = "t_" + safeId(c.id)
            // 画面是本地文件，路径传到别的设备只会变成空白，传之前先摘掉
            val clean = if (c.messages.any { it.image != null }) {
                c.copy(messages = c.messages.map { if (it.image != null) it.copy(image = null) else it })
            } else c
            out["chat\u0000$key"] = key to json.encodeToString(ChatSession.serializer(), clean).toByteArray()
        }
        d.memories.forEach { m ->
            val key = "n_" + safeId(m.id)
            out["memory\u0000$key"] = key to json.encodeToString(MemoryNode.serializer(), m).toByteArray()
        }
        // 设置：默认抹掉密钥，避免把 API Key 传到云端
        val cfg = store.config.value.let { if (cloud.syncSecrets) it else it.copy(key = "") }
        out["settings\u0000settings"] = "settings" to json.encodeToString(ApiConfig.serializer(), cfg).toByteArray()

        return out
    }

    private fun sha(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    data class Outcome(
        val uploaded: Int = 0,
        val deleted: Int = 0,
        val usage: Long = 0,
        val quota: Long = 0,
        val error: String? = null
    )

    /**
     * 推一次。失败不抛异常，把原因放在返回值里 —— 自动同步失败不该弹窗打断写作。
     */
    suspend fun push(): Outcome = withContext(Dispatchers.IO) {
        if (!cloud.loggedIn) return@withContext Outcome(error = "未登录")
        try {
            if (index.isEmpty()) loadIndex()
            val local = manifest()
            val server = cloud.storage().getOrThrow()
            val remote = server.objects.associateBy { it.kind + "\u0000" + it.key }

            var up = 0
            for ((id, pair) in local) {
                val (key, bytes) = pair
                val kind = id.substringBefore("\u0000")
                val r = remote[id]
                if (r == null || r.sha != sha(bytes)) {
                    cloud.putObject(kind, key, bytes).getOrThrow()
                    up++
                }
            }

            // 上次同步过、这次本地没了的，就是要删的
            val gone = index.keys.filter { it !in local.keys }
            var del = 0
            if (gone.isNotEmpty()) {
                val pairs = gone.map { it.substringBefore("\u0000") to it.substringAfter("\u0000") }
                pairs.chunked(200).forEach { chunk ->
                    del += cloud.batchDelete(chunk).getOrDefault(chunk.size)
                }
            }

            index = local.keys.associateWith { id -> sha(local.getValue(id).second) }.toMutableMap()
            saveIndex()
            val fresh = cloud.refreshMe().getOrNull()
            if (fresh != null) cloud.updateQuota(fresh.used, fresh.quota)
            Outcome(up, del, fresh?.used ?: server.used, fresh?.quota ?: server.quota)
        } catch (e: Throwable) {
            Outcome(error = e.message ?: "同步失败")
        }
    }

    /**
     * 从云端拉回来。只补本地没有的：同一条对话以更长的为准，
     * 这样换手机能恢复，但不会把本机刚写的覆盖掉。
     */
    suspend fun pull(): Outcome = withContext(Dispatchers.IO) {
        if (!cloud.loggedIn) return@withContext Outcome(error = "未登录")
        try {
            val state = cloud.storage().getOrThrow()
            var n = 0
            val chars = mutableListOf<Character>()
            val avatars = mutableMapOf<String, String>()
            val worlds = mutableListOf<World>()
            val groups = mutableListOf<GroupChat>()
            val chats = mutableListOf<ChatSession>()
            val saves = mutableListOf<SaveSlot>()
            val memories = mutableListOf<MemoryNode>()
            var cfg: ApiConfig? = null

            for (o in state.objects) {
                val bytes = cloud.getObject(o.kind, o.key).getOrNull() ?: continue
                val text = bytes.toString(Charsets.UTF_8)
                when (o.kind) {
                    "char" -> runCatching { json.decodeFromString(Character.serializer(), text) }.getOrNull()?.let { chars += it; n++ }
                    "world" -> runCatching { json.decodeFromString(World.serializer(), text) }.getOrNull()?.let { worlds += it; n++ }
                    "group" -> runCatching { json.decodeFromString(GroupChat.serializer(), text) }.getOrNull()?.let { groups += it; n++ }
                    "chat" -> runCatching { json.decodeFromString(ChatSession.serializer(), text) }.getOrNull()?.let { chats += it; n++ }
                    "save" -> runCatching { json.decodeFromString(SaveSlot.serializer(), text) }.getOrNull()?.let { saves += it; n++ }
                    "memory" -> runCatching { json.decodeFromString(MemoryNode.serializer(), text) }.getOrNull()?.let { memories += it; n++ }
                    "settings" -> runCatching { json.decodeFromString(ApiConfig.serializer(), text) }.getOrNull()?.let { cfg = it }
                    "other" -> if (o.key.startsWith("a_")) {
                        ImageStore.saveAvatar(context, o.key.removePrefix("a_"), bytes)?.let { p -> avatars[o.key.removePrefix("a_")] = p }
                    }
                }
            }

            store.update { d ->
                var nd = d
                chars.forEach { c ->
                    val withAvatar = avatars[c.id]?.let { c.copy(avatar = it) } ?: c
                    nd = if (nd.characters.any { it.id == withAvatar.id }) nd
                    else nd.copy(characters = nd.characters + withAvatar)
                }
                worlds.forEach { w ->
                    nd = if (nd.worlds.any { it.id == w.id }) nd.copy(worlds = nd.worlds.map { if (it.id == w.id) maxOf(it, w) else it })
                    else nd.copy(worlds = nd.worlds + w)
                }
                groups.forEach { g ->
                    nd = if (nd.groups.any { it.id == g.id }) nd
                    else nd.copy(groups = nd.groups + g)
                }
                chats.forEach { c ->
                    val old = nd.chats.find { it.id == c.id }
                    nd = if (old == null) nd.copy(chats = nd.chats + c)
                    else nd.copy(chats = nd.chats.map { if (it.id == c.id) mergeChat(it, c) else it })
                }
                // 存档与记忆只补本地没有的：本机正在玩的那一局不能被云端旧版本覆盖
                saves.forEach { sv ->
                    if (nd.saves.none { it.id == sv.id }) nd = nd.copy(saves = nd.saves + sv)
                }
                memories.forEach { m ->
                    if (nd.memories.none { it.id == m.id }) nd = nd.copy(memories = nd.memories + m)
                }
                // 云端可能还留着以前的重复角色对象；拉回来后先合并引用，
                // 下一次推送会把本地清单里已经没有的副本对象从云端删掉。
                CharacterDedupe.dedupe(nd)
            }
            cfg?.let { c ->
                val cur = store.config.value
                store.saveConfig(cur.copy(
                    base = c.base, model = c.model, format = c.format,
                    temperature = c.temperature, maxTokens = c.maxTokens,
                    memoryRounds = c.memoryRounds, stream = c.stream,
                    key = if (cur.key.isBlank()) c.key else cur.key
                ))
            }

            index = state.objects.associate { (it.kind + "\u0000" + it.key) to it.sha }.toMutableMap()
            saveIndex()
            if (state.quota > 0) cloud.updateQuota(state.used, state.quota)
            Outcome(uploaded = n, usage = state.used, quota = state.quota)
        } catch (e: CloudException) {
            Outcome(error = e.message ?: "恢复失败")
        } catch (e: Throwable) {
            Outcome(error = e.message ?: "恢复失败")
        }
    }

    /** 两条同名对话合并：消息按 id 取并集，按时间排序。两边都有的取本地那条。 */
    private fun mergeChat(a: ChatSession, b: ChatSession): ChatSession {
        val byId = LinkedHashMap<String, ChatMessage>()
        b.messages.forEach { byId[it.id] = it }
        a.messages.forEach { byId[it.id] = it }
        val merged = byId.values.sortedBy { it.ts }
        if (merged.size == a.messages.size) return a.copy(updatedAt = maxOf(a.updatedAt, b.updatedAt))
        return a.copy(
            messages = merged,
            updatedAt = maxOf(a.updatedAt, b.updatedAt),
            title = if (a.title.isBlank()) b.title else a.title
        )
    }

    private fun maxOf(a: World, b: World): World = if (a.createdAt >= b.createdAt) a else b
}
