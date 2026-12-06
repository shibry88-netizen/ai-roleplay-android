package com.airoleplay.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.AppData
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.data.ImageStore
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.ModelCatalog
import com.airoleplay.app.data.ModelMeta
import com.airoleplay.app.data.ModelOption
import com.airoleplay.app.data.RawModel
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.Store
import com.airoleplay.app.data.World
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.ImagePrompt
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StateText
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.data.CloudSync
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.ImageClient
import com.airoleplay.app.net.LlmClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppViewModel @JvmOverloads constructor(
    app: Application,
    // 测试里换成指向 MockWebServer 的实例；线上走默认地址
    val cloud: CloudClient = CloudClient(app)
) : AndroidViewModel(app) {

    val store = Store(app)
    val data: StateFlow<AppData> = store.data

    // ---------- 云端 ----------
    private val cloudSync = CloudSync(store, cloud, app)

    var syncing by mutableStateOf(false)
        private set
    var cloudMsg by mutableStateOf<String?>(null)
        private set
    var lastSyncAt by mutableStateOf(cloud.lastSync)
        private set

    init {
        // 连续改动只在停手 8 秒后推一次，避免每敲一个字都发请求
        viewModelScope.launch {
            store.data.collectLatest {
                if (!cloud.loggedIn || !cloud.autoSync) return@collectLatest
                kotlinx.coroutines.delay(8000)
                syncNow(silent = true)
            }
        }
        viewModelScope.launch {
            if (cloud.loggedIn) {
                cloud.refreshMe().onSuccess { lastSyncAt = cloud.lastSync }
            }
        }
    }

    fun sendCode(email: String, done: (Result<Int>) -> Unit) {
        viewModelScope.launch { done(cloud.sendCode(email)) }
    }

    fun login(email: String, password: String, done: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val r = cloud.login(email, password).map { }
            if (r.isSuccess) {
                // 登录后先拉一次用量，再决定要不要自动推
                cloud.refreshMe()
                lastSyncAt = cloud.lastSync
                if (cloud.autoSync) syncNow(silent = true)
            }
            done(r)
        }
    }

    fun startVerify(email: String, done: (Result<com.airoleplay.app.net.VerifyStart>) -> Unit) {
        viewModelScope.launch { done(cloud.startVerify(email)) }
    }

    /** 轮询用，挂在 Compose 的 LaunchedEffect 里。 */
    suspend fun verifyStatus(ticket: String): Result<Boolean> = cloud.verifyStatus(ticket)

    fun confirmVerify(email: String, code: String, done: (Result<Unit>) -> Unit) {
        viewModelScope.launch { done(cloud.confirmVerify(email, code)) }
    }

    fun register(
        email: String, password: String, invite: String,
        done: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val r = cloud.register(email, password, invite).map { }
            if (r.isSuccess) {
                cloud.refreshMe()
                if (cloud.autoSync) syncNow(silent = true)
            }
            done(r)
        }
    }

    fun logout() {
        viewModelScope.launch {
            cloud.logout()
            lastSyncAt = 0
            cloudMsg = "已退出云端账号"
        }
    }

    fun syncNow(silent: Boolean = false) {
        if (!cloud.loggedIn || syncing) return
        viewModelScope.launch {
            syncing = true
            val r = cloudSync.push()
            syncing = false
            if (r.error == null) {
                cloud.markSynced()
                lastSyncAt = cloud.lastSync
                if (!silent) cloudMsg = "已同步 " + r.uploaded + " 项" + if (r.deleted > 0) "，删除 " + r.deleted + " 项" else ""
            } else if (!silent) {
                cloudMsg = r.error
            }
        }
    }

    fun restoreFromCloud(done: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            syncing = true
            val r = cloudSync.pull()
            syncing = false
            if (r.error == null) {
                cloud.markSynced()
                lastSyncAt = cloud.lastSync
                done(Result.success(r.uploaded))
            } else {
                done(Result.failure(Exception(r.error)))
            }
        }
    }

    fun clearCloudMsg() { cloudMsg = null }

    private val llm = LlmClient()
    private val painter = ImageClient()

    var activeChatId by mutableStateOf<String?>(null)
        private set
    var streamingText by mutableStateOf("")
        private set
    var generating by mutableStateOf(false)
        private set

    /** 正在出图。与 generating 分开：一条对话和一张画面可以互不阻塞地提示。 */
    var imaging by mutableStateOf(false)
        private set
    var lastImagePrompt by mutableStateOf("")
        private set
    var banner by mutableStateOf<String?>(null)
        private set
    var pendingInput by mutableStateOf<String?>(null)
        private set

    /** 上一次拉取到的模型列表，切换页面后仍保留，避免反复请求上游。 */
    var modelCache by mutableStateOf<List<ModelOption>>(emptyList())
        private set

    /** 生图模型的候选列表。只存 id —— 出图用不到上下文长度和思考档位。 */
    var imageModelCache by mutableStateOf<List<String>>(emptyList())
        private set

    /** 拉取结果的一句话统计：「图像模型 3 个 / 共 42 个」。 */
    var imageModelStat by mutableStateOf("")
        private set

    /** OpenRouter 公开模型库，作为上下文长度的兜底；null 表示还没查过。 */
    private var catalogCache: Map<String, ModelMeta>? = null

    /** 单测里关掉，避免真发外网请求。 */
    internal var probeOnlineCatalog = true

    /** 本次拉取里有多少模型的能力信息来自接口/模型库，供设置页显示。 */
    var modelProbeStat by mutableStateOf("")
        private set

    private var genJob: Job? = null
    private var imageJob: Job? = null

    fun clearBanner() { banner = null }

    fun queueInput(text: String) { pendingInput = text }

    fun takePendingInput(): String? {
        val v = pendingInput
        pendingInput = null
        return v
    }
    fun say(msg: String) { banner = msg }

    // ---------------- 会话 ----------------

    fun chatOf(id: String?): ChatSession? = store.chat(id)

    fun startChat(ownerId: String, ownerName: String): String {
        val existing = store.data.value.chats
            .filter { it.ownerId == ownerId }
            .maxByOrNull { it.updatedAt }
        val chat = existing ?: ChatSession(
            id = newId("ch_"),
            ownerId = ownerId,
            ownerName = ownerName,
            title = "第 1 段对话",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        ).also { c ->
            val greeting = greetingOf(ownerId)
            val withGreeting = if (greeting.isNotBlank()) {
                c.copy(messages = listOf(ChatMessage(id = newId("m_"), role = "ai", text = greeting, speakerId = ownerId, ts = System.currentTimeMillis())))
            } else c
            store.upsertChat(withGreeting)
        }
        activeChatId = chat.id
        return chat.id
    }

    fun openChat(chatId: String) { activeChatId = chatId }

    fun closeChat() {
        stopGenerating()
        activeChatId = null
    }

    private fun greetingOf(ownerId: String): String {
        store.character(ownerId)?.let { return it.greeting }
        return store.group(ownerId)?.let { g ->
            val first = g.memberIds.firstOrNull()?.let { store.character(it) }
            first?.greeting.orEmpty()
        } ?: ""
    }

    fun deleteChat(id: String) {
        if (activeChatId == id) activeChatId = null
        store.deleteChat(id)
    }

    fun newChatFor(ownerId: String, ownerName: String) {
        val count = store.data.value.chats.count { it.ownerId == ownerId } + 1
        val chat = ChatSession(
            id = newId("ch_"),
            ownerId = ownerId,
            ownerName = ownerName,
            title = "第 $count 段对话",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val greeting = greetingOf(ownerId)
        val withGreeting = if (greeting.isNotBlank()) {
            chat.copy(messages = listOf(ChatMessage(id = newId("m_"), role = "ai", text = greeting, speakerId = ownerId, ts = System.currentTimeMillis())))
        } else chat
        store.upsertChat(withGreeting)
        activeChatId = withGreeting.id
    }

    // ---------------- 生成 ----------------

    fun sendMessage(rawText: String) = startTurn(rawText, appendUser = true)

    fun retryLast() {
        val chat = store.chat(activeChatId) ?: return
        val lastUser = chat.messages.lastOrNull { it.role == "user" && !it.failed } ?: return
        val cleaned = chat.copy(messages = chat.messages.filterNot { it.failed })
        store.upsertChat(cleaned)
        startTurn(lastUser.text, appendUser = false)
    }

    private fun startTurn(rawText: String, appendUser: Boolean) {
        val text = rawText.trim()
        if (text.isEmpty() || generating) return
        val chat = store.chat(activeChatId) ?: return
        val cfg = store.config.value
        if (cfg.key.isBlank() || cfg.base.isBlank()) {
            banner = "先在「设置」里填写 API 地址与密钥"
            return
        }

        val base = if (appendUser) {
            val userMsg = ChatMessage(id = newId("m_"), role = "user", text = text, ts = System.currentTimeMillis())
            chat.copy(messages = chat.messages + userMsg, updatedAt = System.currentTimeMillis())
        } else {
            chat.copy(messages = chat.messages.filterNot { it.failed }, updatedAt = System.currentTimeMillis())
        }
        store.upsertChat(base)

        val ownerIsGroup = store.group(chat.ownerId) != null
        val character = store.character(chat.ownerId)
        val group = store.group(chat.ownerId)
        val state = character?.state ?: group?.state ?: CharState()

        val memberNames = group?.memberIds?.mapNotNull { store.character(it)?.name }.orEmpty()
        val memberLooks = group?.memberIds
            ?.mapNotNull { id -> store.character(id)?.let { it.name to it.appearance } }
            ?.filter { it.second.isNotBlank() }
            ?.toMap()
            .orEmpty()
        val memberSupplements = group?.memberIds
            ?.mapNotNull { id -> store.character(id)?.let { it.name to it.supplement } }
            ?.filter { it.second.isNotBlank() }
            ?.toMap()
            .orEmpty()
        val system = Prompt.build(
            name = character?.name ?: group?.name ?: "角色",
            desc = character?.desc ?: group?.desc.orEmpty(),
            persona = character?.persona.orEmpty(),
            scenario = character?.scenario.orEmpty(),
            greeting = character?.greeting.orEmpty(),
            example = character?.example.orEmpty(),
            state = state,
            worlds = worldsOf(character, group),
            memories = store.data.value.memories.filter { it.ownerId == chat.ownerId },
            isGroup = ownerIsGroup,
            memberNames = memberNames,
            appearance = character?.appearance.orEmpty(),
            looks = memberLooks,
            supplement = character?.supplement.orEmpty(),
            supplements = memberSupplements
        )
        val historyMessages = if (appendUser) base.messages.dropLast(1)
        else base.messages.dropLastWhile { it.role == "user" }
        val history = buildHistory(historyMessages)
        val cfgNow = store.config.value
        var promptUser = text
        if (group != null) {
            val mentioned = group.memberIds
                .mapNotNull { store.character(it) }
                .filter { text.contains("@" + it.name) }
            if (mentioned.isNotEmpty()) {
                promptUser += "\n\n（本轮只让 ${mentioned.joinToString("、") { it.name }} 回应，其他人保持沉默）"
            }
        }

        generating = true
        streamingText = ""
        val sb = StringBuilder()

        genJob = viewModelScope.launch {
            try {
                llm.stream(cfgNow, system, history, promptUser).collect { chunk ->
                    sb.append(chunk)
                    streamingText = visiblePart(sb.toString())
                }
                commit(chat.id, text, sb.toString(), ownerIsGroup)
            } catch (c: CancellationException) {
                if (sb.isNotEmpty()) commit(chat.id, text, sb.toString(), ownerIsGroup, partial = true)
                throw c
            } catch (t: Throwable) {
                val msg = t.message ?: "网络异常"
                val err = ChatMessage(
                    id = newId("m_"), role = "ai",
                    text = "没能连上模型：$msg",
                    ts = System.currentTimeMillis(), failed = true
                )
                store.chat(chat.id)?.let { c ->
                    store.upsertChat(c.copy(messages = c.messages + err, updatedAt = System.currentTimeMillis()))
                }
            } finally {
                generating = false
                streamingText = ""
                genJob = null
                saveNow()
            }
        }
    }

    fun stopGenerating() {
        genJob?.cancel()
        genJob = null
        generating = false
        streamingText = ""
    }

    fun stopImaging() {
        imageJob?.cancel()
        imageJob = null
        imaging = false
    }

    // ---------------- 出图 ----------------

    fun imageConfig(): ImageConfig = store.imageConfig.value

    fun saveImageConfig(cfg: ImageConfig) = store.saveImageConfig(cfg)

    /** 这个会话里「她」是谁：单聊是角色本人，群聊取最近开口的那位。 */
    fun speakerOf(chat: ChatSession): Character? {
        store.character(chat.ownerId)?.let { return it }
        chat.messages.lastOrNull { it.role == "ai" && it.speakerId != null && it.image == null }
            ?.speakerId
            ?.let { store.character(it) }
            ?.let { return it }
        val group = store.group(chat.ownerId) ?: return null
        return group.memberIds.firstOrNull()?.let { store.character(it) }
    }

    /**
     * 按「外貌 + 当前状态 + 最近几轮」出一张画面。
     * 出图是旁支，失败不写失败气泡（那会污染对话），只弹一条可以再点的提示。
     */
    fun generateImage(extra: String = "") {
        val chat = store.chat(activeChatId) ?: return
        if (imaging) return
        val who = speakerOf(chat)
        if (who == null) {
            banner = "这个会话里还没有角色"
            return
        }
        val img = store.imageConfig.value
        val prompt = ImagePrompt.build(
            character = who,
            state = who.state,
            recent = chat.messages,
            styleKey = img.style,
            suffix = listOf(img.suffix, extra).filter { it.isNotBlank() }.joinToString("，")
        )
        lastImagePrompt = prompt
        imaging = true
        imageJob = viewModelScope.launch {
            try {
                val bytes = painter.generate(img, store.config.value, prompt)
                val path = ImageStore.saveImage(getApplication(), bytes)
                    ?: throw java.io.IOException("返回的不是有效图片")
                val now = System.currentTimeMillis()
                val msg = ChatMessage(
                    id = newId("m_"),
                    role = "ai",
                    text = "",
                    speakerId = who.id,
                    speakerName = who.name,
                    image = path,
                    ts = now
                )
                store.chat(chat.id)?.let { c ->
                    store.upsertChat(c.copy(messages = c.messages + msg, updatedAt = now))
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                banner = "出图失败：${t.message ?: "网络异常"}"
            } finally {
                imaging = false
                imageJob = null
                saveNow()
            }
        }
    }

    private fun commit(chatId: String, userText: String, raw: String, isGroup: Boolean, partial: Boolean = false) {
        val chat = store.chat(chatId) ?: return
        if (raw.isBlank()) return
        val (visible, parsed) = Prompt.splitState(raw)
        if (visible.isBlank()) return

        val ownerId = chat.ownerId
        val character = store.character(ownerId)
        val group = store.group(ownerId)
        val state = character?.state ?: group?.state ?: CharState()
        val delta = parsed ?: Prompt.fallbackDelta(userText, state)
        val newState = Prompt.apply(state, delta)
        store.updateState(ownerId, newState)

        val now = System.currentTimeMillis()
        val card = StateCard(
            m = newState.m, d = newState.d, de = newState.de, shame = newState.shame,
            dm = delta.m, dd = delta.d, dde = delta.de, dshame = delta.shame,
            reason = delta.reason.ifBlank { "这一轮的情绪变化" },
            scene = newState.scene,
            thought = newState.thought
        )

        val newMessages = mutableListOf<ChatMessage>()
        if (isGroup && group != null) {
            val segs = splitGroup(visible, group)
            segs.forEachIndexed { idx, (speaker, body) ->
                newMessages += ChatMessage(
                    id = newId("m_"), role = "ai", text = body,
                    speakerId = speaker?.id, speakerName = speaker?.name,
                    card = if (idx == segs.lastIndex) card else null,
                    ts = now + idx
                )
            }
        } else {
            newMessages += ChatMessage(
                id = newId("m_"), role = "ai", text = visible,
                speakerId = character?.id, speakerName = character?.name,
                card = card, ts = now
            )
        }

        val updated = chat.copy(messages = chat.messages + newMessages, updatedAt = now)
        store.upsertChat(updated)

        maybeRemember(updated, userText, visible, newState)
    }

    private fun maybeRemember(chat: ChatSession, userText: String, reply: String, state: CharState) {
        val rounds = store.config.value.memoryRounds.coerceIn(2, 20)
        val aiCount = chat.messages.count { it.role == "ai" }
        if (aiCount % rounds != 0) return
        val summary = buildString {
            append("第 ${aiCount} 次交谈：")
            append("你说「${userText.take(36)}」；")
            append("她回应「${reply.replace("\n", " ").take(40)}」。")
            append("（[m]${state.m} [d]${state.d} [de]${state.de} [shame]${state.shame}）")
        }
        store.addMemory(
            MemoryNode(
                id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id,
                text = summary, ts = System.currentTimeMillis()
            )
        )
    }

    private fun splitGroup(text: String, group: GroupChat): List<Pair<Character?, String>> {
        val members = group.memberIds.mapNotNull { store.character(it) }
        val result = mutableListOf<Pair<Character?, String>>()
        var current: Character? = null
        val buffer = StringBuilder()
        text.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val hit = members.firstOrNull { m ->
                trimmed.startsWith("${m.name}：") || trimmed.startsWith("${m.name}:") ||
                    trimmed.startsWith("【${m.name}】")
            }
            if (hit != null) {
                if (buffer.isNotBlank()) result += current to buffer.toString().trim()
                buffer.clear()
                current = hit
                buffer.append(
                    trimmed.removePrefix("${hit.name}：").removePrefix("${hit.name}:")
                        .removePrefix("【${hit.name}】").trim()
                )
            } else {
                if (buffer.isNotEmpty()) buffer.append("\n")
                buffer.append(trimmed)
            }
        }
        if (buffer.isNotBlank()) result += current to buffer.toString().trim()
        if (result.isEmpty()) return listOf(members.firstOrNull() to text.trim())
        return result
    }

    private fun worldsOf(character: Character?, group: GroupChat?): List<World> {
        val ids = buildSet {
            character?.worldRefs?.let { addAll(it) }
            group?.memberIds?.forEach { mid ->
                store.character(mid)?.worldRefs?.let { addAll(it) }
            }
        }
        return ids.mapNotNull { store.world(it) }
    }

    private fun buildHistory(messages: List<ChatMessage>): List<Pair<String, String>> {
        return messages.takeLast(24).mapNotNull { m ->
            // 画面不是对话，喂回去会让模型开始描述图片
            if (m.image != null) return@mapNotNull null
            // 旧版本存下来的乱码要在这里洗一遍，否则模型会照着乱码往下写
            val body = TextRepair.fixLines(m.text).trim()
            if (body.isEmpty() || m.failed) null
            else if (m.role == "user") "user" to body else "assistant" to body
        }
    }

    private fun visiblePart(raw: String): String {
        val start = raw.indexOf("<state>")
        val body = if (start >= 0) {
            val end = raw.indexOf("</state>", start)
            if (end >= 0) (raw.substring(0, start) + raw.substring(end + 8)).trim()
            else raw.substring(0, start).trim()
        } else raw.trim()
        // 流式过程中就修，避免先看到一屏乱码再突然变成正常中文
        return TextRepair.fixLines(body)
    }

    private fun saveNow() {
        store.flush()
    }

    // ---------------- 配置 ----------------

    fun saveConfig(cfg: ApiConfig) = store.saveConfig(cfg)

    fun fetchModels(onDone: (Result<List<ModelOption>>) -> Unit) {
        viewModelScope.launch {
            runCatching { llm.listModels(store.config.value) }
                .onSuccess { raw ->
                    var list = raw.map { toOption(it) }

                    // 上游没给上下文时，去公开模型库补一次（只查一次，之后用缓存）
                    if (probeOnlineCatalog && list.any { it.contextTokens == null }) {
                        val catalog = catalogCache ?: llm.fetchModelCatalog().also { catalogCache = it }
                        if (catalog.isNotEmpty()) {
                            list = list.map { mergeCatalog(it, catalog) }
                        }
                    }

                    // 去重；把 embedding / tts / 绘图等非对话模型沉到末尾
                    val final = list.distinctBy { it.id }
                        .sortedBy { if (isChatModel(it.id)) 0 else 1 }
                    modelCache = final
                    modelProbeStat = probeSummary(final)
                    onDone(Result.success(final))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    /**
     * 拉取出图模型。
     *
     * 出图和对话可能走两家网关，所以这里按「沿用对话密钥」开关拼一份配置再请求，
     * 而不是永远拿对话那份。返回的是全部模型，图像模型排前面 —— 上游经常把
     * dall-e / gpt-image 和几十个 chat 模型混在一张表里，也只标个 id，没法过滤太干净。
     */
    fun fetchImageModels(onDone: (Result<List<String>>) -> Unit) {
        val chat = store.config.value
        val img = store.imageConfig.value
        val cfg = if (img.reuseChatApi) chat else ApiConfig(
            base = img.base.ifBlank { chat.base },
            key = img.key.ifBlank { chat.key },
            model = img.model,
            format = "openai"
        )
        viewModelScope.launch {
            runCatching { llm.listModels(cfg) }
                .onSuccess { raw ->
                    val ids = raw.map { it.id }.distinct()
                    val visual = ids.count { looksLikeImageModel(it) }
                    val ordered = orderImageModels(ids)
                    imageModelCache = ordered
                    imageModelStat = if (visual == 0) {
                        "上游没标出图像模型，共 ${ids.size} 个"
                    } else {
                        "图像模型 $visual 个 / 共 ${ids.size} 个"
                    }
                    onDone(Result.success(ordered))
                }
                .onFailure { onDone(Result.failure(it)) }
        }
    }

    /**
     * 这个名字像不像生图模型。
     *
     * 只按名字判断，宁可多列不可漏 —— 漏掉的用户就没法从列表里选到；
     * 多列的代价只是多几行，而且列表里还有搜索框。
     */
    fun isImageModel(id: String): Boolean = looksLikeImageModel(id)

    private fun toOption(raw: RawModel): ModelOption {        val builtin = ModelCatalog.lookup(raw.id)
        val tokens = raw.contextTokens ?: builtin.contextTokens
        val src = when {
            raw.contextTokens != null -> CtxSource.API
            builtin.contextTokens != null -> builtin.ctxSource
            else -> CtxSource.NONE
        }
        val efforts = when {
            raw.efforts.isNotEmpty() -> raw.efforts
            raw.supportsEffort == true || builtin.supportsEffort -> ModelCatalog.defaultEfforts()
            else -> emptyList()
        }
        return ModelOption(
            id = raw.id,
            label = raw.id,
            context = ModelCatalog.label(tokens, src),
            reasoning = raw.reasoning ?: builtin.reasoning,
            contextTokens = tokens,
            ctxSource = src,
            supportsEffort = efforts.isNotEmpty(),
            efforts = efforts
        )
    }

    /** 只覆盖比现状更弱的来源：推测 < 内置表 < 模型库。 */
    private fun mergeCatalog(opt: ModelOption, catalog: Map<String, ModelMeta>): ModelOption {
        if (opt.ctxSource == CtxSource.API) return opt
        val meta = catalog[ModelCatalog.normalize(opt.id)] ?: return opt
        val better = meta.contextTokens != null &&
            (opt.contextTokens == null || opt.ctxSource == CtxSource.GUESS)
        if (!better) return opt
        return opt.copy(
            context = ModelCatalog.label(meta.contextTokens, CtxSource.CATALOG),
            contextTokens = meta.contextTokens,
            ctxSource = CtxSource.CATALOG,
            reasoning = opt.reasoning || meta.reasoning,
            supportsEffort = opt.supportsEffort || meta.supportsEffort,
            efforts = opt.efforts.ifEmpty { meta.efforts }
        )
    }

    private fun probeSummary(list: List<ModelOption>): String {
        if (list.isEmpty()) return ""
        val api = list.count { it.ctxSource == CtxSource.API }
        val cat = list.count { it.ctxSource == CtxSource.CATALOG }
        val builtin = list.count { it.ctxSource == CtxSource.BUILTIN }
        val guess = list.count { it.ctxSource == CtxSource.GUESS }
        val unknown = list.count { it.ctxSource == CtxSource.NONE }
        val known = api + cat + builtin
        val parts = mutableListOf<String>()
        if (api > 0) parts += "接口 $api"
        if (cat > 0) parts += "模型库 $cat"
        if (builtin > 0) parts += "内置 $builtin"
        if (guess > 0) parts += "推测 $guess"
        if (unknown > 0) parts += "未知 $unknown"
        return "已知 $known / ${list.size}（${parts.joinToString(" · ")}）"
    }

    private fun isChatModel(id: String): Boolean {
        val l = id.lowercase()
        val nonChat = listOf(
            "embedding", "embed-", "whisper", "tts", "dall-e", "dalle", "moderation",
            "rerank", "bge-", "clip-", "stable-diffusion", "sdxl", "audio", "image", "ocr"
        )
        return nonChat.none { l.contains(it) }
    }

    /** 离线解析单个模型，供手填模型名时即时显示能力。 */
    fun inferModel(id: String): ModelOption {
        val meta = ModelCatalog.lookup(id)
        val efforts = if (meta.supportsEffort) ModelCatalog.defaultEfforts() else emptyList()
        return ModelOption(
            id = id,
            label = id,
            context = ModelCatalog.label(meta.contextTokens, meta.ctxSource),
            reasoning = meta.reasoning,
            contextTokens = meta.contextTokens,
            ctxSource = meta.ctxSource,
            supportsEffort = efforts.isNotEmpty(),
            efforts = efforts
        )
    }

    /** 当前选中模型的能力，设置页用它决定是否允许调思考强度。 */
    fun currentModelMeta(): ModelOption = modelMetaFor(store.config.value.model)

    fun modelMetaFor(id: String): ModelOption =
        modelCache.firstOrNull { it.id == id } ?: inferModel(id)

    // ---------------- 数据操作 ----------------

    fun saveCharacter(c: Character) = store.upsertCharacter(c)

    fun deleteCharacter(id: String) {
        store.deleteCharacter(id)
        if (activeChatId != null && store.chat(activeChatId)?.ownerId == id) activeChatId = null
    }

    fun saveWorld(w: World) = store.upsertWorld(w)
    fun deleteWorld(id: String) = store.deleteWorld(id)
    fun saveGroup(g: GroupChat) = store.upsertGroup(g)
    fun deleteGroup(id: String) = store.deleteGroup(id)

    fun memoriesFor(ownerId: String): List<MemoryNode> =
        store.data.value.memories.filter { it.ownerId == ownerId }.sortedBy { it.ts }

    fun deleteMemory(id: String) = store.deleteMemory(id)
    fun clearMemories(ownerId: String) = store.clearMemories(ownerId)

    fun resetState(ownerId: String) {
        val ch = store.character(ownerId)
        if (ch != null) store.updateState(ownerId, ch.state.copy(m = 50, d = 20, de = 10, shame = 40))
        val g = store.group(ownerId)
        if (g != null) store.updateState(ownerId, g.state.copy(m = 50, d = 20, de = 10, shame = 40))
    }

    fun stateSummary(state: CharState): String =
        "[m] ${state.m} · [d] ${state.d} · [de] ${state.de} · [shame] ${state.shame}"

    fun moodLabel(v: Int) = StateText.moodLabel(v)

    fun timeLabel(ts: Long): String {
        if (ts <= 0) return ""
        val fmt = SimpleDateFormat("MM.dd HH:mm", Locale.CHINA)
        return fmt.format(Date(ts))
    }

    fun chatsFor(ownerId: String): List<ChatSession> =
        store.data.value.chats.filter { it.ownerId == ownerId }.sortedByDescending { it.updatedAt }
}

/**
 * 判断「这个名字像不像生图模型」的关键词。
 *
 * 上游的模型表没有统一的类型字段，绝大多数只给 id，所以只能看名字。
 * 这里刻意不写 "vision"：那是看图理解，不是画图。
 */
internal fun looksLikeImageModel(id: String): Boolean {
    val l = id.lowercase()
    return IMAGE_HINTS.any { l.contains(it) }
}

/** 图像模型排前面，其余保持上游顺序。 */
internal fun orderImageModels(ids: List<String>): List<String> {
    val visual = ids.filter { looksLikeImageModel(it) }
    return visual + ids.filterNot { it in visual }
}

private val IMAGE_HINTS = listOf(
    "dall-e", "dalle", "gpt-image", "image", "imagen",
    "flux", "stable-diffusion", "sdxl", "sd3", "sd-3",
    "kolors", "seedream", "cogview", "qwen-image", "wanx",
    "midjourney", "mj-", "ideogram", "recraft", "playground-v2",
    "hidream", "janus", "luma", "photon"
)
