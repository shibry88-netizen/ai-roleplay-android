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
import com.airoleplay.app.domain.Summary
import com.airoleplay.app.domain.TextRepair
import kotlinx.serialization.builtins.ListSerializer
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

    private val _summaryConfig = MutableStateFlow(loadSummaryConfig())
    val summaryConfig: StateFlow<SummaryConfig> = _summaryConfig.asStateFlow()

    private val _ttsConfig = MutableStateFlow(loadTtsConfig())
    val ttsConfig: StateFlow<TtsConfig> = _ttsConfig.asStateFlow()

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<PlayerProfile> = _profile.asStateFlow()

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
        // 先拆模板/存档，再洗乱码：迁移要读 state 判断玩没玩过，乱码不影响判断，
        // 但反过来先洗乱码会让迁移把「洗过的旧数据」当成干净数据，顺序不能换。
        val migrated = Migration.toV2(data)
        val fixed = repairLegacy(migrated)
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

    private fun loadSummaryConfig(): SummaryConfig {
        val raw = configPrefs.getString("summary_config", null) ?: return SummaryConfig()
        val cfg = try {
            json.decodeFromString<SummaryConfig>(raw)
        } catch (t: Throwable) {
            return SummaryConfig()
        }
        // 3.11.0 把「摘要」升级成「核心记忆」，默认字数从 600 提到 8000。
        // 老用户存着旧默认值，不迁的话升级后还是 600 字，等于没改。
        // 只在仍是旧默认时迁移：已经手改过别的数值就不动。
        return if (cfg.maxChars == 600 && cfg.everyMemories == 4) {
            // 不在这里写回：属性初始化期间 _summaryConfig 还没赋值。
            // 内存里先按新默认跑，用户下次改设置时自然落盘。
            cfg.copy(maxChars = 8000, everyMemories = 6)
        } else cfg
    }

    fun saveSummaryConfig(cfg: SummaryConfig) {
        _summaryConfig.value = cfg
        configPrefs.edit().putString("summary_config", json.encodeToString(SummaryConfig.serializer(), cfg)).apply()
    }

    // ---------- 朗读 ----------

    private fun loadTtsConfig(): TtsConfig {
        val raw = configPrefs.getString("tts_config", null) ?: return TtsConfig()
        return try {
            json.decodeFromString<TtsConfig>(raw)
        } catch (t: Throwable) {
            TtsConfig()
        }
    }

    fun saveTtsConfig(cfg: TtsConfig) {
        _ttsConfig.value = cfg
        configPrefs.edit().putString("tts_config", json.encodeToString(TtsConfig.serializer(), cfg)).apply()
    }

    // ---------- 前置文档 ----------
    // 存成独立文件而不是塞进 JSON：用户可能传几万字，混进 AppData 会让每次
    // 改角色都重写一遍这个大字符串，也会被云同步当成角色数据推上去。

    private val preDocFile = File(appContext.filesDir, "preprompt.txt")
    private var preDocCache: String? = null

    private val _preDocName = MutableStateFlow(configPrefs.getString("predoc_name", "").orEmpty())
    val preDocName: StateFlow<String> = _preDocName.asStateFlow()

    /** 前置文档正文。没传过就是空串。 */
    fun preDocText(): String {
        preDocCache?.let { return it }
        val t = runCatching {
            if (preDocFile.exists()) preDocFile.readText().take(PRE_DOC_MAX) else ""
        }.getOrDefault("")
        preDocCache = t
        return t
    }

    /** 保存前置文档，超长截断；返回实际写入的字符数。 */
    fun savePreDoc(name: String, text: String): Int {
        val body = text.trim().take(PRE_DOC_MAX)
        runCatching {
            preDocFile.parentFile?.mkdirs()
            preDocFile.writeText(body)
        }
        preDocCache = body
        _preDocName.value = name.take(120)
        configPrefs.edit().putString("predoc_name", _preDocName.value).apply()
        return body.length
    }

    fun deletePreDoc() {
        runCatching { if (preDocFile.exists()) preDocFile.delete() }
        preDocCache = ""
        _preDocName.value = ""
        configPrefs.edit().remove("predoc_name").apply()
    }

    // ---------- 技能 ----------

    private val skillsFile = File(appContext.filesDir, "skills.json")
    private var skillsCache: List<SkillItem>? = null

    /**
     * 云端技能的本地副本。
     *
     * 必须落到磁盘：拼提示词是同步的，等不了网络；而且用户断网时也得照常带上技能，
     * 否则「昨天还生效的写法，今天开飞行模式就没了」。
     */
    fun skills(): List<SkillItem> {
        skillsCache?.let { return it }
        val list = runCatching {
            if (skillsFile.exists()) {
                json.decodeFromString(ListSerializer(SkillItem.serializer()), skillsFile.readText())
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        skillsCache = list
        return list
    }

    fun saveSkills(items: List<SkillItem>) {
        skillsCache = items
        runCatching {
            skillsFile.parentFile?.mkdirs()
            skillsFile.writeText(json.encodeToString(ListSerializer(SkillItem.serializer()), items))
        }
    }

    companion object {
        /** 前置文档上限（字符）。三万汉字已远超任何模型的 system 预算，再多只会挤掉对话。 */
        const val PRE_DOC_MAX = 30000
    }

    /**
     * 玩家画像单独存一份，不进 [AppData]。
     *
     * 两个原因：
     *  - 它不属于任何角色或存档，塞进 AppData 会被云同步当成角色数据一起推上去，
     *    而画像里可能写着用户不想外传的个人信息；
     *  - 它是全局的、一次设定长期有效，用键值存比塞进大 JSON 更省事，也不会被迁移逻辑碰到。
     */
    private fun loadProfile(): PlayerProfile {
        val raw = configPrefs.getString("player_profile", null) ?: return PlayerProfile()
        return try {
            json.decodeFromString<PlayerProfile>(raw)
        } catch (t: Throwable) {
            PlayerProfile()
        }
    }

    fun saveProfile(p: PlayerProfile) {
        _profile.value = p
        configPrefs.edit().putString("player_profile", json.encodeToString(PlayerProfile.serializer(), p)).apply()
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

    // ---------- 生成草稿 ----------
    //
    // 单独存小文件，不进 AppData：草稿每两秒更新一次，塞进主 JSON 会带着
    // 全部头像 base64 反复序列化，写完还要跟 scheduleSave 抢同一个文件。

    private val draftDir = File(appContext.filesDir, "drafts")

    private fun draftFile(chatId: String): File =
        File(draftDir, chatId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".txt")

    fun saveDraft(chatId: String, text: String) {
        runCatching {
            if (!draftDir.exists()) draftDir.mkdirs()
            draftFile(chatId).writeText(text)
        }
    }

    fun readDraft(chatId: String): String = runCatching {
        draftFile(chatId).takeIf { it.exists() }?.readText().orEmpty()
    }.getOrDefault("")

    fun clearDraft(chatId: String) {
        runCatching { draftFile(chatId).delete() }
    }

    // ---------- 查询 ----------
    fun character(id: String?): Character? = id?.let { cid -> _data.value.characters.find { it.id == cid } }
    fun world(id: String?): World? = id?.let { wid -> _data.value.worlds.find { it.id == wid } }
    fun group(id: String?): GroupChat? = id?.let { gid -> _data.value.groups.find { it.id == gid } }
    fun chat(id: String?): ChatSession? = id?.let { cid -> _data.value.chats.find { it.id == cid } }
    fun save(id: String?): SaveSlot? = id?.let { sid -> _data.value.saves.find { it.id == sid } }

    /** 某个模板名下的全部存档，新的在前。 */
    fun savesOf(ownerId: String): List<SaveSlot> =
        _data.value.saves.filter { it.ownerId == ownerId }.sortedByDescending { it.updatedAt }

    // ---------- 写入 ----------
    fun upsertCharacter(c: Character) = update { d ->
        val exists = d.characters.any { it.id == c.id }
        d.copy(characters = if (exists) d.characters.map { if (it.id == c.id) c else it } else d.characters + c)
    }

    fun deleteCharacter(id: String) = update { d ->
        val own = d.saves.filter { it.ownerId == id }.map { it.id }.toSet()
        d.copy(
            characters = d.characters.filterNot { it.id == id },
            groups = d.groups.map { g -> g.copy(memberIds = g.memberIds.filterNot { it == id }) },
            chats = d.chats.filterNot { it.ownerId == id },
            memories = d.memories.filterNot { it.ownerId == id },
            saves = d.saves.filterNot { it.ownerId == id }.map { s ->
                // 别的存档里可能带着她的快照（群聊成员），一并清掉，否则会指向一个已不存在的角色
                s.copy(
                    characters = s.characters.filterNot { it.id == id },
                    group = s.group?.copy(memberIds = s.group.memberIds.filterNot { it == id })
                )
            }
        ).let { nd ->
            // 群聊存档失去全部成员就没有意义了
            nd.copy(saves = nd.saves.filterNot { it.id !in own && it.isGroup && it.characters.isEmpty() })
        }
    }

    fun upsertSave(s: SaveSlot) = update { d ->
        val exists = d.saves.any { it.id == s.id }
        d.copy(saves = if (exists) d.saves.map { if (it.id == s.id) s else it } else d.saves + s)
    }

    /** 删存档：连带这一局的对话与记忆一起走，模板不受影响。 */
    fun deleteSave(id: String) = update { d ->
        d.copy(
            saves = d.saves.filterNot { it.id == id },
            chats = d.chats.filterNot { it.saveId == id },
            memories = d.memories.filterNot { it.saveId == id }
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
            memories = d.memories.filterNot { it.ownerId == id },
            saves = d.saves.filterNot { it.ownerId == id }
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

    /**
     * 删一条对话记忆。
     *
     * 如果它已经并进核心记忆（下标小于 summarizedCount），计数要跟着减一。
     * 不减的话「已压条数」会比实际总数还大，之后要攒很久才会再触发重写，
     * 表现就是核心记忆长期停在旧版本。
     *
     * 钉住的记忆从不参与摘要，所以排序时要把它摘出去 —— 否则下标对不上，
     * 删一条没压过的普通记忆会把计数减掉，等于核心记忆少压了一条。
     */
    fun deleteMemory(id: String) = update { d ->
        val node = d.memories.find { it.id == id }
        val rest = d.memories.filterNot { it.id == id }
        val saves = if (node?.saveId != null) {
            val all = d.memories
                .filter { it.saveId == node.saveId && !it.pinned }
                .sortedBy { it.ts }
            val idx = all.indexOfFirst { it.id == id }
            d.saves.map { s ->
                if (s.id == node.saveId && idx >= 0 && idx < s.summarizedCount) {
                    s.copy(summarizedCount = (s.summarizedCount - 1).coerceAtLeast(0))
                } else s
            }
        } else d.saves
        d.copy(memories = rest, saves = saves)
    }

    /**
     * 删掉「从这几条消息里抽出来」的记忆。
     *
     * 回溯和隐藏以前只改对话文本，记忆里那句「你说 X；她回应 Y」还留着。
     * 记忆每轮都进 system prompt，于是界面上已经看不到的回复，模型照样知道
     * —— 这是「我删了它却还记得」的真正来源，比气泡本身重要得多。
     *
     * 精确匹配靠 [MemoryNode.sourceIds]；老记忆没有这个字段，用正文片段兜底。
     * 删到已经并进核心记忆的部分时，摘要没法摘掉某一句，只能整段作废重建
     * —— 宁可让她重新记一遍，也不能让她继续记得用户明确抹掉的事。
     *
     * @return 实际删掉的条数
     */
    fun dropMemoriesOf(messages: List<ChatMessage>): Int {
        if (messages.isEmpty()) return 0
        val before = _data.value.memories
        if (before.isEmpty()) return 0
        val ids = messages.mapTo(HashSet()) { it.id }
        // 10 个字够在一局里唯一定位一句话，又短到不会因为记忆正文的 48 字截断而匹配不上。
        // 尾巴上的标点要去掉：记忆里那句是「她回应「X」」，X 和句号之间隔着引号，
        // 带着句号去匹配反而找不到。
        val probes = messages.mapNotNull { m ->
            m.text.replace("\n", "").trim()
                .take(10)
                .trimEnd('。', '，', '、', '！', '？', '.', ',', '!', '?', '…', '」', '』')
                .takeIf { it.length >= 6 }
        }
        val drop = before.filter { node ->
            node.sourceIds.any { it in ids } || probes.any { node.text.contains(it) }
        }.mapTo(HashSet()) { it.id }
        if (drop.isEmpty()) return 0

        update { d ->
            val kept = d.memories.filterNot { it.id in drop }
            val saves = d.saves.map { s ->
                val ordered = d.memories.filter { it.saveId == s.id && !it.pinned }.sortedBy { it.ts }
                // 这一局已压进摘要的记忆里，有没有被删掉的
                val hitCore = ordered.take(s.summarizedCount).any { it.id in drop }
                when {
                    hitCore -> s.copy(summary = "", summarizedCount = 0, coreAt = 0L)
                    else -> {
                        val left = kept.count { it.saveId == s.id && !it.pinned }
                        if (s.summarizedCount > left) s.copy(summarizedCount = left) else s
                    }
                }
            }
            d.copy(memories = kept, saves = saves)
        }
        return drop.size
    }

    /**
     * 清掉「她上一轮没说完的心里话」。
     *
     * 这句会以「她上一轮没说完的心里话」整段注入下一轮 prompt，比任何记忆都直接。
     * 隐藏或丢弃那一轮之后还留着它，模型就会接着聊用户已经藏起来的事。
     */
    fun clearThought(saveId: String?) = update { d ->
        if (saveId == null) return@update d
        d.copy(saves = d.saves.map {
            if (it.id == saveId && it.state.thought.isNotBlank()) {
                it.copy(state = it.state.copy(thought = ""))
            } else it
        })
    }

    /** 钉住 / 取消钉住一条记忆。钉住的每轮必带，不占召回名额，也不进摘要。 */
    fun setMemoryPinned(id: String, pinned: Boolean) = update { d ->
        d.copy(memories = d.memories.map { if (it.id == id) it.copy(pinned = pinned) else it })
    }

    /** 这一局（存档）钉住了几条。设置页和记忆页用它显示上限。 */
    fun pinnedCount(saveId: String?): Int =
        _data.value.memories.count { it.pinned && (saveId == null || it.saveId == saveId) }

    fun clearMemories(ownerId: String) = update { d ->
        d.copy(
            // 钉住的是「她不能忘的事」，一键清空不该把它一起带走
            memories = d.memories.filterNot { it.ownerId == ownerId && !it.pinned },
            // 摘要也是记忆。只清条目不清摘要，用户点完「清空」她还会记得，
            // 而且 summarizedCount 不归零会让下一轮少压几条。
            saves = d.saves.map {
                if (it.ownerId == ownerId && (it.summary.isNotEmpty() || it.keyEvents.isNotEmpty())) {
                    it.copy(summary = "", summarizedCount = 0, coreAt = 0L, keyEvents = emptyList())
                } else it
            }
        )
    }

    /** 按存档清记忆。记忆属于某一局，不是属于模板。 */
    fun clearSaveMemories(saveId: String) = update { d ->
        d.copy(
            memories = d.memories.filterNot { it.saveId == saveId && !it.pinned },
            saves = d.saves.map {
                if (it.id == saveId && (it.summary.isNotEmpty() || it.keyEvents.isNotEmpty())) {
                    it.copy(summary = "", summarizedCount = 0, keyEvents = emptyList())
                } else it
            }
        )
    }

    /**
     * 写游玩进度。
     *
     * 3.5.0 以前这里改的是角色本身（模板），所以玩一局模板就脏一局。
     * 现在只改存档，模板的初始状态永远不动。
     */
    fun updateSaveState(saveId: String, state: CharState) = update { d ->
        d.copy(saves = d.saves.map { if (it.id == saveId) it.copy(state = state, updatedAt = System.currentTimeMillis()) else it })
    }

    /** 状态值、游戏内天数、计划一次写回：拆成三次会多存三次盘，也可能写到一半被杀。 */
    fun updateSaveProgress(
        saveId: String,
        state: CharState,
        day: Int,
        plans: List<Plan>,
        minuteOfDay: Int,
        memberStates: Map<String, CharState> = emptyMap()
    ) = update { d ->
        d.copy(saves = d.saves.map {
            if (it.id == saveId) it.copy(
                state = state, day = day, plans = plans, minuteOfDay = minuteOfDay,
                memberStates = memberStates,
                updatedAt = System.currentTimeMillis()
            ) else it
        })
    }

    /** 写核心记忆。[summarizedCount] 记录压到第几条记忆，下次只压新增部分。 */
    fun updateSaveSummary(
        saveId: String,
        summary: String,
        summarizedCount: Int,
        keyEvents: List<KeyEvent>? = null
    ) = update { d ->
        d.copy(saves = d.saves.map {
            if (it.id == saveId) {
                it.copy(
                    summary = summary,
                    summarizedCount = summarizedCount,
                    // null = 这次只改正文（比如手动编辑），事件簿原样不动
                    keyEvents = keyEvents ?: it.keyEvents,
                    coreAt = System.currentTimeMillis()
                )
            } else it
        })
    }

    /** 手动往事件簿加一条。manual = true，摘要重写不会把它冲掉。 */
    fun addKeyEvent(saveId: String, text: String) = update { d ->
        val t = text.trim()
        if (t.isEmpty()) return@update d
        d.copy(saves = d.saves.map { s ->
            if (s.id != saveId) s
            else if (s.keyEvents.size >= Summary.EVENTS_MAX) s
            else s.copy(
                keyEvents = s.keyEvents + KeyEvent(
                    id = "ev_m_${System.currentTimeMillis()}",
                    text = t.take(80),
                    day = s.day,
                    ts = System.currentTimeMillis(),
                    manual = true
                ),
                updatedAt = System.currentTimeMillis()
            )
        })
    }

    fun deleteKeyEvent(saveId: String, eventId: String) = update { d ->
        d.copy(saves = d.saves.map {
            if (it.id == saveId) it.copy(keyEvents = it.keyEvents.filterNot { e -> e.id == eventId }) else it
        })
    }

    /** 手动编辑核心记忆：只改正文，不动 [SaveSlot.summarizedCount]。 */
    fun updateCoreText(saveId: String, text: String) = update { d ->
        d.copy(saves = d.saves.map {
            if (it.id == saveId) it.copy(summary = text, coreAt = System.currentTimeMillis()) else it
        })
    }

    /** 清空核心记忆与全部对话记忆，让下一轮从头重建。钉住的那几条留着。 */
    fun clearMemoryFor(saveId: String) = update { d ->
        d.copy(
            memories = d.memories.filterNot { it.saveId == saveId && !it.pinned },
            saves = d.saves.map {
                if (it.id == saveId) {
                    it.copy(summary = "", summarizedCount = 0, coreAt = 0L, keyEvents = emptyList())
                } else it
            }
        )
    }

    // ---------- 全量备份 ----------

    /**
     * 把这台手机上的全部数据打成一个 JSON 串。
     *
     * [withSecrets] 为假时四把密钥全部抹掉 —— 备份文件会被随手丢进网盘，
     * 默认带上 API Key 等于替用户泄漏。
     */
    fun exportBackup(withSecrets: Boolean, appVersion: String = ""): String {
        val d = _data.value
        val cfg = _config.value
        val img = _imageConfig.value
        val sum = _summaryConfig.value
        val (c, i, s) = if (withSecrets) Triple(cfg, img, sum) else Backup.scrubSecrets(cfg, img, sum)
        val avatars = d.characters.mapNotNull { ch ->
            Backup.readAvatar(ch.avatar)?.let { ch.id to Backup.toBase64(it) }
        }.toMap()
        return Backup.encode(
            BackupFile(
                app = Backup.APP_TAG,
                format = Backup.FORMAT,
                exportedAt = System.currentTimeMillis(),
                appVersion = appVersion,
                withSecrets = withSecrets,
                data = Backup.stripImages(d),
                config = c,
                imageConfig = i,
                summaryConfig = s,
                profile = _profile.value,
                preDoc = preDocText(),
                preDocName = _preDocName.value,
                skills = skills(),
                avatars = avatars
            )
        )
    }

    /**
     * 覆盖式导入：备份里有什么，本机就变成什么。
     *
     * 「导出 → 清空 → 导入」要能完全还原，所以不做合并 —— 合并出来的状态
     * 谁也说不清是哪一版，用户看到「我的对话少了一半」只会更不敢用。
     *
     * [keepSecrets] 为真时沿用本机现有密钥：备份默认不含密钥，
     * 导入后要是把本机密钥清成空串，用户还得回去重填一遍。
     */
    fun importBackup(text: String, keepSecrets: Boolean): Result<BackupReport> = runCatching {
        val b = Backup.parse(text) ?: throw IllegalArgumentException("这不是「境」的备份文件")
        val data = repairLegacy(Migration.toV2(b.data))
        // 头像先落盘，再把新路径写回角色；老路径在别的设备上不存在
        val paths = b.avatars.mapNotNull { (id, b64) ->
            val bytes = Backup.fromBase64(b64) ?: return@mapNotNull null
            ImageStore.saveAvatar(appContext, id, bytes)?.let { id to it }
        }.toMap()
        val restored = if (paths.isEmpty()) data else data.copy(
            characters = data.characters.map { ch -> paths[ch.id]?.let { ch.copy(avatar = it) } ?: ch }
        )
        _data.value = restored
        // 覆盖式导入不能等 250ms 的防抖：用户可能导完立刻关掉应用
        flush()

        val localCfg = _config.value
        val localImg = _imageConfig.value
        val localSum = _summaryConfig.value
        saveConfig(if (keepSecrets) b.config.copy(key = localCfg.key) else b.config)
        saveImageConfig(
            if (keepSecrets) b.imageConfig.copy(
                key = localImg.key,
                localTranslateKey = localImg.localTranslateKey
            ) else b.imageConfig
        )
        saveSummaryConfig(if (keepSecrets) b.summaryConfig.copy(key = localSum.key) else b.summaryConfig)
        saveProfile(b.profile)
        if (b.preDoc.isNotBlank() || b.preDocName.isNotBlank()) {
            savePreDoc(b.preDocName, b.preDoc)
        } else {
            deletePreDoc()
        }
        if (b.skills.isNotEmpty()) saveSkills(b.skills)

        BackupReport(
            characters = restored.characters.size,
            saves = restored.saves.size,
            chats = restored.chats.size,
            messages = restored.chats.sumOf { it.messages.size },
            memories = restored.memories.size,
            pinned = restored.memories.count { it.pinned },
            withSecrets = b.withSecrets
        )
    }
}
