package com.airoleplay.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.airoleplay.app.domain.TextRepair
import kotlinx.serialization.json.Json
import java.io.File

class Store(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "jing_v3.json")
    private val configPrefs = appContext.getSharedPreferences("jing_v3_cfg", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data.asStateFlow()

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<ApiConfig> = _config.asStateFlow()

    private val _imageConfig = MutableStateFlow(loadImageConfig())
    val imageConfig: StateFlow<ImageConfig> = _imageConfig.asStateFlow()

    private var saveJob: Job? = null

    private fun load(): AppData {
        val data = try {
            if (file.exists()) {
                val text = file.readText()
                if (text.isBlank()) Defaults.freshData()
                else json.decodeFromString<AppData>(text).let { d ->
                    if (d.characters.isEmpty() && d.worlds.isEmpty()) Defaults.freshData() else d
                }
            } else {
                Defaults.freshData().also { d ->
                    file.writeText(json.encodeToString(AppData.serializer(), d))
                }
            }
        } catch (t: Throwable) {
            Defaults.freshData()
        }
        val fixed = repairLegacy(data)
        if (fixed != data) {
            // 旧版本存下来的乱码，启动时一次性洗掉，避免每轮都带着脏文本喂给模型
            runCatching { file.writeText(json.encodeToString(AppData.serializer(), fixed)) }
        }
        return fixed
    }

    private fun repairLegacy(d: AppData): AppData {
        val chats = d.chats.map { c ->
            val msgs = c.messages.map { m ->
                val t = TextRepair.fixLines(m.text)
                val card = m.card?.let { k ->
                    val reason = TextRepair.fix(k.reason)
                    val scene = TextRepair.fixLines(k.scene)
                    val thought = TextRepair.fixLines(k.thought)
                    if (reason == k.reason && scene == k.scene && thought == k.thought) k
                    else k.copy(reason = reason, scene = scene, thought = thought)
                }
                if (t == m.text && card == m.card) m else m.copy(text = t, card = card)
            }
            if (msgs == c.messages) c else c.copy(messages = msgs)
        }
        val memories = d.memories.map { n ->
            val t = TextRepair.fixLines(n.text)
            if (t == n.text) n else n.copy(text = t)
        }
        if (chats == d.chats && memories == d.memories) return d
        return d.copy(chats = chats, memories = memories)
    }

    private fun loadConfig(): ApiConfig {
        val raw = configPrefs.getString("config", null) ?: return ApiConfig()
        return try {
            json.decodeFromString<ApiConfig>(raw)
        } catch (t: Throwable) {
            ApiConfig()
        }
    }

    fun saveConfig(cfg: ApiConfig) {
        _config.value = cfg
        configPrefs.edit().putString("config", json.encodeToString(ApiConfig.serializer(), cfg)).apply()
    }

    private fun loadImageConfig(): ImageConfig {
        val raw = configPrefs.getString("image_config", null) ?: return ImageConfig()
        return try {
            json.decodeFromString<ImageConfig>(raw)
        } catch (t: Throwable) {
            ImageConfig()
        }
    }

    fun saveImageConfig(cfg: ImageConfig) {
        _imageConfig.value = cfg
        configPrefs.edit().putString("image_config", json.encodeToString(ImageConfig.serializer(), cfg)).apply()
    }

    fun update(block: (AppData) -> AppData) {
        _data.update(block)
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(250)
            runCatching {
                val snapshot = _data.value
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(AppData.serializer(), snapshot))
                if (file.exists()) file.delete()
                tmp.renameTo(file)
            }
        }
    }

    fun flush() {
        runCatching {
            val snapshot = _data.value
            file.writeText(json.encodeToString(AppData.serializer(), snapshot))
        }
    }

    // ---------- 查询 ----------
    fun character(id: String?): Character? = id?.let { cid -> _data.value.characters.find { it.id == cid } }
    fun world(id: String?): World? = id?.let { wid -> _data.value.worlds.find { it.id == wid } }
    fun group(id: String?): GroupChat? = id?.let { gid -> _data.value.groups.find { it.id == gid } }
    fun chat(id: String?): ChatSession? = id?.let { cid -> _data.value.chats.find { it.id == cid } }

    // ---------- 写入 ----------
    fun upsertCharacter(c: Character) = update { d ->
        val exists = d.characters.any { it.id == c.id }
        d.copy(characters = if (exists) d.characters.map { if (it.id == c.id) c else it } else d.characters + c)
    }

    fun deleteCharacter(id: String) = update { d ->
        d.copy(
            characters = d.characters.filterNot { it.id == id },
            groups = d.groups.map { g -> g.copy(memberIds = g.memberIds.filterNot { it == id }) },
            chats = d.chats.filterNot { it.ownerId == id },
            memories = d.memories.filterNot { it.ownerId == id }
        )
    }

    fun upsertWorld(w: World) = update { d ->
        val exists = d.worlds.any { it.id == w.id }
        d.copy(worlds = if (exists) d.worlds.map { if (it.id == w.id) w else it } else d.worlds + w)
    }

    fun deleteWorld(id: String) = update { d ->
        d.copy(
            worlds = d.worlds.filterNot { it.id == id },
            characters = d.characters.map { c -> c.copy(worldRefs = c.worldRefs.filterNot { it == id }) }
        )
    }

    fun upsertGroup(g: GroupChat) = update { d ->
        val exists = d.groups.any { it.id == g.id }
        d.copy(groups = if (exists) d.groups.map { if (it.id == g.id) g else it } else d.groups + g)
    }

    fun deleteGroup(id: String) = update { d ->
        d.copy(
            groups = d.groups.filterNot { it.id == id },
            chats = d.chats.filterNot { it.ownerId == id },
            memories = d.memories.filterNot { it.ownerId == id }
        )
    }

    fun upsertChat(chat: ChatSession) = update { d ->
        val exists = d.chats.any { it.id == chat.id }
        d.copy(chats = if (exists) d.chats.map { if (it.id == chat.id) chat else it } else d.chats + chat)
    }

    fun deleteChat(id: String) = update { d ->
        d.copy(chats = d.chats.filterNot { it.id == id }, memories = d.memories.filterNot { it.chatId == id })
    }

    fun addMemory(node: MemoryNode) = update { d -> d.copy(memories = d.memories + node) }

    fun deleteMemory(id: String) = update { d -> d.copy(memories = d.memories.filterNot { it.id == id }) }

    fun clearMemories(ownerId: String) = update { d -> d.copy(memories = d.memories.filterNot { it.ownerId == ownerId }) }

    fun updateState(ownerId: String, state: CharState) = update { d ->
        d.copy(
            characters = d.characters.map { if (it.id == ownerId) it.copy(state = state) else it },
            groups = d.groups.map { if (it.id == ownerId) it.copy(state = state) else it }
        )
    }
}
