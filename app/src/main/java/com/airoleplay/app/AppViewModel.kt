package com.airoleplay.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airoleplay.app.data.AgendaItem
import com.airoleplay.app.data.LifeConfig
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.AppData
import com.airoleplay.app.data.BackupReport
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.DateEntry
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.Fact
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.data.ImageStore
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.Migration
import com.airoleplay.app.data.ModelCatalog
import com.airoleplay.app.data.ModelMeta
import com.airoleplay.app.data.ModelOption
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.data.PendingProactive
import com.airoleplay.app.data.Plan
import com.airoleplay.app.data.ProactiveConfig
import com.airoleplay.app.data.RawModel
import com.airoleplay.app.data.SaveSlot
import com.airoleplay.app.data.SkillItem
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.StateDelta
import com.airoleplay.app.data.Store
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.data.TtsConfig
import com.airoleplay.app.data.World
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.ContextMeter
import com.airoleplay.app.domain.ContextReport
import com.airoleplay.app.domain.DateBook
import com.airoleplay.app.domain.DaySkip
import com.airoleplay.app.domain.GroupSegment
import com.airoleplay.app.domain.GroupSplit
import com.airoleplay.app.domain.GameplayFlow
import com.airoleplay.app.domain.ImagePrompt
import com.airoleplay.app.domain.Impersonate
import com.airoleplay.app.domain.Incident
import com.airoleplay.app.domain.Intimacy
import com.airoleplay.app.domain.ImageTranslate
import com.airoleplay.app.domain.LocationPick
import com.airoleplay.app.domain.MemoryPick
import com.airoleplay.app.domain.PlanBook
import com.airoleplay.app.domain.DuoMember
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StoryClock
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.domain.StateText
import com.airoleplay.app.domain.SkillText
import com.airoleplay.app.domain.SkillZip
import com.airoleplay.app.domain.Summary
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.data.CloudSync
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.ImageClient
import com.airoleplay.app.net.LocalImageClient
import com.airoleplay.app.net.Announcement
import com.airoleplay.app.net.LlmClient
import com.airoleplay.app.net.UpdateClient
import com.airoleplay.app.net.UpdateInfo
import com.airoleplay.app.net.TtsSpeaker
import com.airoleplay.app.work.ProactiveNotifier
import com.airoleplay.app.work.ProactiveScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppViewModel @JvmOverloads constructor(
    app: Application,
    // 测试里换成指向 MockWebServer 的实例；线上走默认地址
    val cloud: CloudClient = CloudClient(app),
    // 测试专用：跳过启动时的网络请求与自动同步，只留本地数据层
    private val quiet: Boolean = false
) : AndroidViewModel(app) {

    val store = Store(app)
    val data: StateFlow<AppData> = store.data

    // ---------- 更新与公告 ----------
    val updater = UpdateClient(app)

    // ---------- 朗读 ----------
    /** 系统语音。懒初始化：App 启动时不碰 TTS，第一次点朗读才创建引擎。 */
    val tts = TtsSpeaker(app)

    /** 「替我说」正在生成。界面据此把胶囊换成「正在想…」。 */
    var suggesting by mutableStateOf(false)
        private set

    private var suggestJob: Job? = null

    /**
     * 正在准备一轮（等服务端掷骰 + 组 prompt）。
     *
     * 掷骰那几百毫秒里 [generating] 还是 false，只靠它防不住连点两次发送。
     */
    private var turnStarting = false

    fun ttsConfig(): TtsConfig = store.ttsConfig.value

    fun saveTtsConfig(cfg: TtsConfig) = store.saveTtsConfig(cfg)

    // ---------- 主动消息 ----------

    fun proactiveConfig(): ProactiveConfig = store.proactiveConfig.value

    fun saveProactiveConfig(cfg: ProactiveConfig) {
        store.saveProactiveConfig(cfg)
        ProactiveScheduler.sync(getApplication(), cfg)
    }

    /**
     * 把后台生成的主动消息补进会话。App 启动和回到前台都调一次；
     * 后台只写共享偏好，不碰存档文件，所以这里插入是幂等的（按消息 id 去重）。
     */
    fun consumePendingProactive() {
        val pending = ProactiveNotifier.takePending(getApplication()) ?: return
        val chat = store.chat(pending.chatId) ?: return
        if (chat.messages.any { it.id == pending.id }) return
        if (pending.text.isBlank()) return
        val msg = ChatMessage(
            id = pending.id,
            role = "ai",
            text = pending.text,
            speakerId = chat.ownerId,
            ts = pending.ts,
            day = pending.day
        )
        store.upsertChat(chat.copy(messages = chat.messages + msg, updatedAt = pending.ts))
        saveNow()
    }

    /** 读一条消息。失败原因放在 tts.error，由界面统一提示一次。 */
    fun speakMessage(m: ChatMessage) {
        if (m.text.isBlank()) return
        tts.error = null
        tts.speak(m.id, m.text, ttsConfig().rate)
    }

    fun stopSpeaking() = tts.stop()

    /** 设置页的试听：用当前语速读一句，让用户先听见再决定。 */
    fun speakPreview() {
        tts.error = null
        tts.speak("preview", "晚上好。今天辛苦了，先把外套脱了吧。", ttsConfig().rate)
    }

    fun clearTtsError() { tts.error = null }

    /** 检测到的新版本。null 表示没有更新或已经提示过。 */
    var update by mutableStateOf<UpdateInfo?>(null)
        private set
    var announcements by mutableStateOf<List<Announcement>>(emptyList())
        private set
    /** 0..1，下载进度；null 表示没在下载。 */
    var updateProgress by mutableStateOf<Float?>(null)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set

    // ---------- 云端 ----------
    private val cloudSync = CloudSync(store, cloud, app)

    var syncing by mutableStateOf(false)
        private set
    var cloudMsg by mutableStateOf<String?>(null)
        private set
    var lastSyncAt by mutableStateOf(cloud.lastSync)
        private set

    // ---------- 技能 ----------

    /** 云端技能列表（含正文）。启动先读本地副本，登录后再静默刷新。 */
    var skills by mutableStateOf<List<SkillItem>>(emptyList())
        private set
    var skillsLoading by mutableStateOf(false)
        private set
    var skillsError by mutableStateOf<String?>(null)
        private set

    // ---------- 本地出图的模型 ----------

    /** 从 LocalDream 8808 读到的模型列表（只在设置页用，不持久化）。 */
    var localModels by mutableStateOf<List<LocalImageClient.LocalModel>>(emptyList())
        private set
    var localModelsLoading by mutableStateOf(false)
        private set
    /** 切模型时的进度文案（「正在加载 FLUX.2 Klein 9B…」）。 */
    var localModelMsg by mutableStateOf<String?>(null)
        private set
    /** 出图前的准备提示（加载模型、等待 running），显示在生成占位行里。 */
    var imageHint by mutableStateOf("")
        private set
    /** 出图进度：LocalDream 每推一条 progress 更新一次，0 表示还没开始采样。 */
    var imageStep by mutableStateOf(0)
        private set
    var imageTotal by mutableStateOf(0)
        private set

    init {
        skills = store.skills()
        consumePendingProactive()
        // quiet 只给测试用：单元测试里每个用例都会 new 一个 ViewModel，
        // 每个都发一遍更新检查、公告和自动同步收集器，几十个残留协程挂在主线程上，
        // 后面跑界面测试时 Espresso 会一直等不到 idle。
        if (!quiet) {
            // 确保主动消息的周期任务跟当前开关一致（系统重启/升级后也能自愈）
            runCatching {
                val p = store.proactiveConfig.value
                if (p.enabled) ProactiveScheduler.sync(getApplication(), p)
            }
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
            // 打开软件就查一次更新与公告。失败静默 —— 查不到不该弹错误打断用户。
            //
            // 两个请求并行，但公告最多等 5 秒，且**等齐了再一起交给界面**。
            // 原来先 set update 再 set announcements：更新弹窗刚冒出来，
            // 公告一到就被顶掉，看起来就是「更新提示闪了一下就没了」。
            viewModelScope.launch {
                val up = async { updater.check() }
                val ann = withTimeoutOrNull(5_000) { updater.announcements() }
                announcements = ann?.getOrNull().orEmpty()
                update = up.await().getOrNull()
            }
            // 技能是「云端库 + 本地副本」：先用手上的，再悄悄对一次云端。
            if (cloud.loggedIn) refreshSkills()
        }
    }

    /** 用户点了「稍后」：这个版本不再弹。 */
    fun dismissUpdate() {
        update?.let { updater.dismiss(it.version) }
        update = null
    }

    /**
     * 只是这一次把弹窗收起来，不记住「稍后」。
     *
     * 点弹窗外、按返回键都走这里：下次启动还会提示。
     * 以前这些路径也写 dismissed，误触一次就再也收不到这个版本了。
     */
    fun hideUpdate() {
        update = null
    }

    fun dismissAnnouncements() {
        updater.markAnnounceSeen(announcements.map { it.id })
        announcements = emptyList()
    }

    fun clearUpdateError() { updateError = null }

    /** 下载并拉起安装。下载失败或验签不过会把原因交给 [updateError]。 */
    fun startUpdate() {
        val info = update ?: return
        if (updateProgress != null) return
        viewModelScope.launch {
            updateProgress = 0f
            updateError = null
            val r = updater.download(info) { done, total ->
                updateProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
            }
            updateProgress = null
            r.onSuccess { res ->
                if (!updater.install(res.file)) {
                    updateError = "系统不允许安装，请在设置里打开「安装未知应用」后重试"
                } else {
                    update = null
                }
            }.onFailure {
                updateError = it.message ?: "下载失败"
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

    /** 本地出图（LocalDream）。和云端客户端分开持有：超时、重试策略完全不同。 */
    private val localPainter = LocalImageClient()

    var activeChatId by mutableStateOf<String?>(null)
        private set
    var streamingText by mutableStateOf("")
        private set
    /** 群聊流式阶段已切好的发言段；为空时按单气泡显示。 */
    var streamingSegments by mutableStateOf<List<GroupSegment>>(emptyList())
        private set
    var generating by mutableStateOf(false)
        private set

    /**
     * 每个会话最近一轮的请求构成，按会话 id 存。
     *
     * 只在内存里、只在发过请求之后才有：它描述的是「刚才那次到底发了什么」，
     * 不是可以长期展示的统计。切换会话再切回来还能看到，进程重启就没了。
     */
    var contextReports by mutableStateOf<Map<String, ContextReport>>(emptyMap())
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

    /**
     * 正在生成的那一轮：已经收到多少字、属于哪个会话、玩家那句话是什么。
     *
     * 提到字段里而不是留在协程内，是因为「停止」和「崩溃」两条路都需要它：
     * 原来停止按钮只是 cancel 协程，半截内容随协程一起消失；进程被杀更彻底，
     * 连个念想都不剩。有了这份实时快照，至少能把已经花钱换来的字留下来。
     */
    private var liveBuf = StringBuilder()
    private var liveChatId: String? = null
    private var liveUserText = ""
    private var liveGroup = false

    /**
     * liveBuf 的锁。
     *
     * 流式回调在网络线程一遍遍 append，用户点「停止」是主线程来读 ——
     * StringBuilder 不是线程安全的，不加锁偶尔会读出半截甚至越界。
     */
    private val liveLock = Any()

    /**
     * 第几轮生成。回溯时 +1，让还在路上的那一轮作废。
     *
     * 生成是协程，取消是协作式的：点完回溯，collect 可能还挂在那儿，
     * 回来时照样 commit。commit 拿的是「截断之后的会话」，会把一条按旧上下文
     * 生成的回复追加上去 —— 用户刚丢掉的东西又以另一种方式回来了。
     */
    private var turnSeq = 0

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

    /**
     * 开对话。
     *
     * [saveId] 传空表示「从全新模板开始」：现开一份存档，快照取模板当前设定。
     * 传了存档 id 就是继续那一局 —— 进度、设定快照、对话与记忆都还是那一局的。
     */
    fun startChat(ownerId: String, ownerName: String, saveId: String? = null): String {
        val target = saveId?.let { store.save(it) }
            ?: Migration.newSaveFromTemplate(store.data.value, ownerId, nextSaveTitle(ownerId))
            ?: return ""
        if (store.save(target.id) == null) store.upsertSave(target)

        val existing = store.data.value.chats
            .filter { it.saveId == target.id }
            .maxByOrNull { it.updatedAt }
        val chat = existing ?: ChatSession(
            id = newId("ch_"),
            ownerId = ownerId,
            ownerName = ownerName,
            title = "第 1 段对话",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            saveId = target.id
        ).also { c ->
            val greeting = greetingOf(target)
            val withGreeting = if (greeting.isNotBlank()) {
                c.copy(messages = listOf(ChatMessage(id = newId("m_"), role = "ai", text = greeting, speakerId = ownerId, ts = System.currentTimeMillis(), day = 1)))
            } else c
            store.upsertChat(withGreeting)
        }
        activeChatId = chat.id
        return chat.id
    }

    /** 这个模板已经开过几份存档，下一份叫什么。 */
    fun nextSaveTitle(ownerId: String): String {
        val n = store.savesOf(ownerId).size + 1
        return "存档 $n"
    }

    fun openChat(chatId: String) {
        activeChatId = chatId
        recoverDraft(chatId)
    }

    /**
     * 上次生成被系统打断（进程回收、闪退）时留下的草稿。
     *
     * 只在「最后一条还是玩家的话」时接上 —— 那说明这一轮确实没等到回复。
     * 接成一条 [ChatMessage.partial] 消息，正文照常进上下文，气泡上标「生成中断」。
     */
    private fun recoverDraft(chatId: String) {
        if (generating) return
        val raw = store.readDraft(chatId)
        if (raw.isBlank()) return
        val chat = store.chat(chatId) ?: return
        store.clearDraft(chatId)
        if (chat.messages.lastOrNull()?.role != "user") return
        val text = visiblePart(raw)
        if (text.isBlank()) return
        store.upsertChat(
            chat.copy(
                messages = chat.messages + ChatMessage(
                    id = newId("m_"), role = "ai", text = text,
                    ts = System.currentTimeMillis(), partial = true,
                    day = store.save(chat.saveId)?.day ?: 0
                ),
                updatedAt = System.currentTimeMillis()
            )
        )
        banner = "上次生成被打断了，已经收到的部分帮你接在这里"
    }

    fun closeChat() {
        stopGenerating()
        activeChatId = null
    }

    /** 开场白取自存档的设定快照，而不是模板 —— 模板改了不该影响正在玩的这一局。 */
    private fun greetingOf(save: SaveSlot): String {
        val c = save.primary ?: save.group?.let { g ->
            g.memberIds.firstOrNull()?.let { save.character(it) }
        } ?: return ""
        // 导入了多开场（alternate_greetings）的角色卡：每次开新对话随机挑一条
        val pool = (listOf(c.greeting) + c.altGreetings).map { it.trim() }.filter { it.isNotEmpty() }
        return if (pool.isEmpty()) "" else pool.random()
    }

    fun deleteChat(id: String) {
        if (activeChatId == id) activeChatId = null
        store.deleteChat(id)
    }

    /** 在当前存档里另起一段对话，进度接着上一段。 */
    fun newChatFor(ownerId: String, ownerName: String, saveId: String? = null) {
        val save = saveId?.let { store.save(it) }
            ?: store.data.value.chats.find { it.id == activeChatId }?.saveId?.let { store.save(it) }
            ?: Migration.newSaveFromTemplate(store.data.value, ownerId, nextSaveTitle(ownerId))
            ?: return
        if (store.save(save.id) == null) store.upsertSave(save)

        val count = store.data.value.chats.count { it.saveId == save.id } + 1
        val chat = ChatSession(
            id = newId("ch_"),
            ownerId = ownerId,
            ownerName = ownerName,
            title = "第 $count 段对话",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            saveId = save.id
        )
        val greeting = greetingOf(save)
        val withGreeting = if (greeting.isNotBlank()) {
            chat.copy(messages = listOf(ChatMessage(id = newId("m_"), role = "ai", text = greeting, speakerId = ownerId, ts = System.currentTimeMillis(), day = 1)))
        } else chat
        store.upsertChat(withGreeting)
        activeChatId = withGreeting.id
    }

    /** 删一份存档，连带它的对话与记忆。模板不动。 */
    fun deleteSave(id: String) {
        if (activeChatId != null && store.chat(activeChatId)?.saveId == id) activeChatId = null
        store.deleteSave(id)
    }

    // ---------------- 消息控制 ----------------
    // 这几件事的共同点是「把控制权还给用户」：模型写错了能改、写崩了能藏、
    // 走岔了能分叉。删掉从来不是唯一选项 —— 删了上下文就断了。

    /**
     * 改一条消息的正文，AI 的回复也能改。
     *
     * 模型写错一句「眼睛是灰的」，之后每一轮都会顺着这个错往下写。
     * 允许直接改，比「重说一次」省事，也比重说更可控 —— 重说出来的还是它编的。
     */
    fun editMessage(chatId: String, messageId: String, newText: String) {
        val chat = store.chat(chatId) ?: return
        val text = newText.trim()
        if (text.isEmpty()) return
        val msgs = chat.messages.map { if (it.id == messageId) it.copy(text = text, edited = true) else it }
        if (msgs == chat.messages) return
        store.upsertChat(chat.copy(messages = msgs, updatedAt = System.currentTimeMillis()))
        saveNow()
    }

    /** 隐藏 / 取消隐藏一条消息：人看得见，模型看不见。 */
    fun toggleHidden(chatId: String, messageId: String) {
        val chat = store.chat(chatId) ?: return
        val target = chat.messages.firstOrNull { it.id == messageId } ?: return
        val msgs = chat.messages.map { if (it.id == messageId) it.copy(hidden = !it.hidden) else it }
        if (msgs == chat.messages) return
        store.upsertChat(chat.copy(messages = msgs))
        // 隐藏不只是气泡变淡。那一轮已经写进记忆、也留在了她的「心里话」里，
        // 这两样每轮都进 system prompt —— 不清掉的话，用户藏起来的事模型照样知道。
        if (!target.hidden) {
            store.dropMemoriesOf(listOf(target))
            store.clearThought(chat.saveId)
        }
        saveNow()
    }

    // ---------- 作者注释 ----------

    /**
     * 这一轮该带哪段作者注释。
     *
     * [ChatSession.authorNoteAt] 是生效起点（设注释那一刻的玩家轮数）。
     * 「只下一次」只在紧接着的那一轮命中；「每 N 轮」从下一轮起每 N 轮命中一次 ——
     * 刚写完立刻生效，比「等 N 轮才第一次出现」符合直觉。
     */
    internal fun authorNoteFor(chat: ChatSession, rounds: Int): String? {
        val note = chat.authorNote.trim()
        if (note.isEmpty()) return null
        val delta = rounds - chat.authorNoteAt
        if (delta <= 0) return null
        val every = chat.authorNoteEvery
        val hit = if (every <= 0) delta == 1 else (delta - 1) % every == 0
        if (!hit) return null
        // 明确写「不要复述本段」：这类指令最容易被模型当成台词念出来
        return "【作者注释 · 只影响接下来这几轮的写法，不要复述本段】\n$note"
    }

    /**
     * 写作者注释。[every] = 0 表示只下一次，N 表示每 N 轮一次。
     *
     * 存的是「生效起点」而不是 `used` 标记：只有下一次时靠 `delta == 1` 天然只命中一次，
     * 之后用户想再用，重新保存一次就会把起点挪到当前轮。
     */
    fun setAuthorNote(chatId: String, text: String, every: Int) {
        val chat = store.chat(chatId) ?: return
        val rounds = chat.messages.count { it.role == "user" }
        store.upsertChat(
            chat.copy(
                authorNote = text.trim().take(600),
                authorNoteEvery = every.coerceIn(0, 20),
                authorNoteAt = rounds
            )
        )
        saveNow()
    }

    /**
     * 校正剧情时钟。
     *
     * 这是全应用**唯一允许往回拨**的入口。自动推进有 `forwardOnly` 兜着，
     * 但解析器再严也会有漏网的说法（「整整一天」就是一例），一旦推错，
     * 没有出口就只能重开一局。这里是玩家的明确指令，所以不套那层限制。
     *
     * 只动存档上的天数与钟点，不碰消息、不碰状态值。
     */
    fun setClock(chatId: String, day: Int, minuteOfDay: Int) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val d = day.coerceIn(1, 9999)
        val m = minuteOfDay.coerceIn(0, 1439)
        if (save.day == d && save.minuteOfDay == m) return
        store.upsertSave(save.copy(day = d, minuteOfDay = m, updatedAt = System.currentTimeMillis()))
        // 跨日结算按轮次节流。玩家可能先把时间拨回去、再重新过一遍，
        // 不重置的话那一轮羞耻不会减半。
        daySettledAt.remove(chatId)
    }

    /**
     * 设置/修改剧情日历的起点（第 1 天对应的公历日期）。
     *
     * 只改存档上的 anchor，不动 day 与钟点：日期是「第 N 天」的投影，
     * 改起点等于把整条时间线整体挪到另一段公历上，剧情天数本身不变。
     * 传 null 表示关闭日历，界面与提示词退回「第 N 天」。
     */
    fun setCalendarStart(chatId: String, epochDay: Int?) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        // null = 明确关闭日历；非 null 但越界视为脏输入，直接忽略，不能顺手清掉已有起点
        val valid = if (epochDay == null) null else (StoryCalendar.validAnchor(epochDay) ?: return)
        if (save.calendarStart == valid) return
        store.upsertSave(save.copy(calendarStart = valid, updatedAt = System.currentTimeMillis()))
    }

    /** 作者注释是否还在生效（只下一次的，过了那一轮就不再生效）。 */
    fun authorNoteActive(chat: ChatSession): Boolean {
        if (chat.authorNote.isBlank()) return false
        val rounds = chat.messages.count { it.role == "user" }
        return if (chat.authorNoteEvery <= 0) {
            rounds - chat.authorNoteAt < 1
        } else true
    }

    /**
     * 从某条消息分叉：复制切点之前的消息到新会话，另开一份存档，原会话原样保留。
     *
     * 为什么要另开存档而不是共用：两个分支共用一份进度，state 和核心记忆会互相改写，
     * 「试另一条线」就会把原来那局的状态带歪。复制一份快照才是真正的平行世界。
     *
     * 记忆只带走钉住的那几条 —— 它们是用户明确说「不能忘」的事实；
     * 普通记忆属于原来那条世界线，带过去只会串戏。
     */
    fun forkChat(chatId: String, messageId: String): String {
        val chat = store.chat(chatId) ?: return ""
        val idx = chat.messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return ""
        val now = System.currentTimeMillis()
        val kept = chat.messages.take(idx + 1)
        // 隐藏的消息不跟着分支走：用户已经把这几轮从模型世界里摘掉了，
        // 换一条线又原样带过去，等于白藏。
        val visible = kept.filterNot { it.hidden }
        val hadHidden = visible.size < kept.size
        val oldSave = store.save(chat.saveId)
        val newSave = oldSave?.copy(
            id = newId("sv_"),
            title = oldSave.title + " · 分支",
            // 核心记忆留着当起点，但计数归零：这一局的新记忆从零开始压。
            // 有隐藏消息时整段作废 —— 摘要里可能已经写了被藏起来的事，摘不出单句，
            // 宁可让这条线重新记一遍，也不能让她带着用户明确抹掉的东西继续。
            summary = if (hadHidden) "" else oldSave.summary,
            // 事件簿同理：它是「原话级别」的记录，比摘要更容易留下被藏起来的那一轮
            keyEvents = if (hadHidden) emptyList() else oldSave.keyEvents,
            summarizedCount = 0,
            coreAt = now,
            // 心里话是最后一轮的心理活动，最直接地泄漏刚被藏起来的那一轮
            state = oldSave.state.copy(thought = ""),
            createdAt = now,
            updatedAt = now
        )
        if (newSave != null) store.upsertSave(newSave)

        val branch = ChatSession(
            id = newId("ch_"),
            ownerId = chat.ownerId,
            ownerName = chat.ownerName,
            title = chat.title + " · 分支",
            // 消息 id 重新生成：分支与主线在云端是两个对象，id 撞上会被合并逻辑搅乱
            messages = visible.map { it.copy(id = newId("m_")) },
            createdAt = now,
            updatedAt = now,
            saveId = newSave?.id ?: chat.saveId,
            enabledSkills = chat.enabledSkills,
            parentId = chat.id,
            forkAt = idx + 1,
            // 注释跟着世界线走：用户写的是「接下来这几轮怎么写」，换条线通常还想接着用。
            // 生效起点重设到分支的当前轮数，否则「只下一次」在分支里永远不会命中。
            authorNote = chat.authorNote,
            authorNoteEvery = chat.authorNoteEvery,
            authorNoteAt = visible.count { it.role == "user" }
        )
        store.upsertChat(branch)

        if (newSave != null) {
            store.data.value.memories
                .filter { it.saveId == oldSave?.id && it.pinned }
                .forEach { node ->
                    store.addMemory(
                        node.copy(
                            id = newId("mem_"),
                            chatId = branch.id,
                            saveId = newSave.id,
                            ts = now,
                            // 新存档摘要从零开始，带过来的钉住记忆也要重新排队
                            summarized = false
                        )
                    )
                }
        }
        activeChatId = branch.id
        saveNow()
        return branch.id
    }

    /**
     * 回到某条消息：丢弃它之后的全部消息。
     *
     * 只回滚对话，不回滚状态数值 —— 状态没有历史可回退。
     * 但「由对话派生的东西」必须一起清：那一轮的对话记忆、她没说完的心里话。
     * 不清就会变成「界面上删了，模型还记得」。
     *
     * @param regenerate 为真且切点在玩家消息上时，丢弃后立刻让她重新回复这一条。
     *   回溯通常不是为了把话停在半空，而是「这句不算，重来」。
     */
    fun rewindTo(chatId: String, messageId: String, regenerate: Boolean = false) {
        val chat = store.chat(chatId) ?: return
        val idx = chat.messages.indexOfFirst { it.id == messageId }
        if (idx < 0 || idx >= chat.messages.lastIndex) return
        val target = chat.messages[idx]
        val dropped = chat.messages.drop(idx + 1)

        // 先作废在跑的那一轮，再截断：反过来的话，回来时 commit 会读到截断后的列表，
        // 把一条按旧上下文生成的回复重新接上去。
        discardTurn()
        store.upsertChat(
            chat.copy(messages = chat.messages.take(idx + 1), updatedAt = System.currentTimeMillis())
        )
        store.dropMemoriesOf(dropped)
        store.clearThought(chat.saveId)
        saveNow()

        if (regenerate && target.role == "user") {
            // startTurn 走的是 activeChatId，不是入参。回溯发生在后台会话上时
            // （比如从会话列表进来又切走），不切回去就会把别人的消息重发一遍。
            activeChatId = chatId
            launchTurn { startTurn(target.text, appendUser = false) }
        }
    }

    /** 作废正在进行的那一轮，连已经流出来的半截也不要。 */
    private fun discardTurn() {
        turnSeq++
        genJob?.cancel()
        genJob = null
        generating = false
        streamingText = ""
    }

    // ---------------- 置顶记忆 ----------------

    /** 钉住 / 取消钉住一条记忆。超过上限时提示而不是静默失败。 */
    fun togglePin(memoryId: String) {
        val node = store.data.value.memories.find { it.id == memoryId } ?: return
        if (!node.pinned && store.pinnedCount(node.saveId) >= MemoryPick.MAX_PINNED) {
            say("最多钉住 ${MemoryPick.MAX_PINNED} 条，再多会挤掉对话")
            return
        }
        store.setMemoryPinned(memoryId, !node.pinned)
    }

    fun pinnedCount(saveId: String?): Int = store.pinnedCount(saveId)

    // ---------------- 备份与迁移 ----------------

    /** 导出成 JSON 串。[withSecrets] 为真时连 API 密钥一起带走。 */
    fun exportBackup(withSecrets: Boolean): String =
        store.exportBackup(withSecrets, BuildConfig.VERSION_NAME)

    /** 覆盖式导入。成功后当前会话作废，回首页重新选。 */
    fun importBackup(text: String, keepSecrets: Boolean): Result<BackupReport> {
        val r = store.importBackup(text, keepSecrets)
        if (r.isSuccess) {
            activeChatId = null
            daySettledAt.clear()
        }
        return r
    }

    // ---------------- 生成 ----------------

    /**
     * 替玩家写下一句。
     *
     * 只回填输入框、不直接发送：写得好不好，用户自己看一眼再决定。
     * 提示词和正常回合共用 [systemPack]，人设、事实卡、当前场景、记忆都在里面，
     * 否则写出来的话会像另一个人。
     */
    fun suggestPlayerLine(chatId: String, onDone: (String) -> Unit) {
        if (suggesting) return
        val cfg = store.config.value
        if (cfg.key.isBlank() || cfg.base.isBlank()) {
            banner = "先在「设置」里填写 API 地址与密钥"
            return
        }
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId)
        val character = save?.character(chat.ownerId) ?: store.character(chat.ownerId)
        val group = save?.group ?: store.group(chat.ownerId)
        val state = save?.state ?: character?.state ?: group?.state ?: CharState()
        val ownerIsGroup = save?.isGroup == true || store.group(chat.ownerId) != null
        // 用最近几条对话当检索关键词：替写要贴着当前的语气，隔太远的记忆反而干扰
        val query = chat.messages.takeLast(4).joinToString("\n") { it.text }
        val dayNow = save?.day ?: 1
        val saveNow = if (save != null) ensureAgendaForSave(save, character, group, dayNow) else null
        val pack = systemPack(
            chat, saveNow, character, group, state,
            dayNow,
            StoryClock.minute(saveNow?.minuteOfDay ?: StoryClock.UNKNOWN),
            query, ownerIsGroup
        )
        val charName = character?.name ?: group?.name ?: "角色"
        val player = store.profile.value
        val history = buildHistory(chat.messages, store.save(chat.saveId)?.calendarStart, prefixSpeaker = ownerIsGroup) +
            ("system" to Impersonate.task(player.name))

        suggesting = true
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            val sb = StringBuilder()
            val ok = withTimeoutOrNull(60_000) {
                try {
                    llm.stream(cfg, pack.text, history, Impersonate.instruction(player)) { sb.append(it) }
                    true
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    false
                }
            } ?: false
            suggesting = false
            val cleaned = Impersonate.clean(sb.toString(), charName, player.name)
            when {
                cleaned.isNotBlank() -> onDone(cleaned)
                !ok -> banner = "没替你想出来：网络或模型没有响应，稍后再试"
                else -> banner = "这次没写出合适的句子，再点一次试试"
            }
        }
    }

    fun sendMessage(rawText: String) = launchTurn { startTurn(rawText, appendUser = true) }

    fun retryLast() {
        val chat = store.chat(activeChatId) ?: return
        val lastUser = chat.messages.lastOrNull { it.role == "user" && !it.failed } ?: return
        // 半截回复是上一轮中断留下的，重试就是「这一轮重来」，留着会和新的回答并排。
        val cleaned = chat.copy(messages = chat.messages.dropLastWhile { it.failed || it.partial })
        store.upsertChat(cleaned)
        launchTurn { startTurn(lastUser.text, appendUser = false) }
    }

    /**
     * 起一轮对话。
     *
     * startTurn 是 suspend 的（要等服务端掷概率事件的骰子），入口就得放进协程。
     * turnStarting 在同步阶段置位，保证「点下去那一刻」就已经防住了重入。
     */
    private fun launchTurn(block: suspend () -> Unit) {
        if (turnStarting || generating) return
        turnStarting = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                turnStarting = false
            }
        }
    }

    /**
     * 核心记忆本轮能占多少字。
     *
     * 预算按模型上下文算：30% 给核心记忆，其余留给角色设定、历史和回复。
     * 8K 上下文只放得下约 1600 字，128K 基本不裁。不这么做的话，
     * 用户按 8000 字导出的核心记忆会让 8K 模型每次请求都爆上下文。
     */
    private fun coreBudgetChars(model: String, cfg: SummaryConfig): Int {
        // 关掉自动裁剪就完全不裁：用户手写的 12000 字也该整段进去
        if (!cfg.autoFit) return Int.MAX_VALUE
        val ctx = ModelCatalog.lookup(model).contextTokens ?: 8192
        val tokens = (ctx * 0.30f).toInt()
        // 不拿 maxChars 封顶：maxChars 是「生成多长」，不是「注入多长」。
        // 手写超过它的内容，只要上下文放得下就该完整保留。
        return (tokens / 1.5f).toInt().coerceAtLeast(300)
    }

    /**
     * 「她记得的事」的注入文本：核心记忆正文 + 事件簿。
     *
     * 两段分开裁：正文按上下文预算缩，事件簿是固定条数的骨架，被正文挤掉就失去意义了。
     * 所以先给事件簿留 25%（最多 800 字），剩下的全给正文。
     */
    private fun coreTextFor(save: com.airoleplay.app.data.SaveSlot?): String {
        if (save == null) return ""
        val cfg = store.summaryConfig.value
        if (!cfg.enabled) return ""
        val budget = coreBudgetChars(store.config.value.model, cfg)
        val eventRoom = if (budget == Int.MAX_VALUE) 800 else (budget * 0.25f).toInt().coerceIn(200, 800)
        val core = Summary.fit(save.summary, (budget - eventRoom).coerceAtLeast(200))
        val events = Summary.eventsBlock(save.keyEvents, eventRoom, save.calendarStart)
        return listOf(core, events).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** 一轮系统提示，连同预算面板要用的计数。 */
    private data class SystemPack(
        val text: String,
        val memoryCount: Int,
        val pinnedCount: Int,
        val coreChars: Int
    )

    /**
     * 群聊/渐进玩法这一轮真正在场的角色。
     *
     * 分阶段玩法只取当前阶段已解锁的人：未登场角色的整张卡都不进提示词，
     * 也不会出现在允许发言的名单里；普通双人群聊保持原有双人协议（duoMode）。
     */
    private data class GroupVoice(
        val staged: Boolean,
        val allMembers: List<Character>,
        val activeMembers: List<Character>,
        val voiceNames: List<String>,
        val duoMode: Boolean
    )

    private fun groupVoice(save: SaveSlot?, group: GroupChat?): GroupVoice {
        if (group == null) return GroupVoice(false, emptyList(), emptyList(), emptyList(), false)
        val all = group.memberIds.mapNotNull { save?.character(it) ?: store.character(it) }
        val gp = group.gameplay?.takeIf { it.stages.isNotEmpty() }
        val active = if (gp != null) {
            GameplayFlow.activeMembers(all, gp, save?.gameplayStage ?: 0)
        } else all
        val duoMode = gp == null && all.size == 2
        return GroupVoice(
            staged = gp != null,
            allMembers = all,
            activeMembers = active,
            voiceNames = active.map { it.name },
            duoMode = duoMode
        )
    }

    /**
     * 组装这一轮的系统提示。
     *
     * 正常回合和「替我说」共用同一条路径。两套拼法迟早会漂移：改人设注入时
     * 只改了一边，替写出来的话就会突然不像本人，而这种错很难在测试里发现。
     */
    private fun systemPack(
        chat: ChatSession,
        save: SaveSlot?,
        character: Character?,
        group: GroupChat?,
        state: CharState,
        promptDay: Int,
        promptMinute: Int,
        query: String,
        ownerIsGroup: Boolean,
        /** 本轮服务端掷中的概率事件；null 表示这轮没有。 */
        event: String? = null
    ): SystemPack {
        val voice = groupVoice(save, group)
        val activeMembers = if (ownerIsGroup) voice.activeMembers else emptyList()
        // 角色生活的主角：单聊就是本人，多人模式取当前在场的第一位（与日程主角同一口径）。
        val lifeChar = if (ownerIsGroup) activeMembers.firstOrNull() else character
        val lifeState = lifeChar?.let { save?.stateOf(it.id) ?: it.state } ?: state
        val intimacyScore = lifeChar?.let { Intimacy.score(lifeState, it.stats) }
        val lifeCfg = store.lifeConfig.value
        val agendaToday = if (lifeCfg.agendaEnabled && save != null) AgendaBook.today(save.agenda, promptDay) else emptyList()
        val agendaTomorrow = if (lifeCfg.agendaEnabled && save != null) AgendaBook.tomorrow(save.agenda, promptDay) else emptyList()
        val memberIds = activeMembers.map { it.id }
        val memberNames = activeMembers.map { it.name }
        // 群聊成员每人带整张卡：3.30.0 只给双人传了人设，三人以上一直只有名字，
        // 模型只能凭名字瞎编，玩家写的性格、口吻、禁忌全部失效，也更容易写错说话人。
        // 渐进玩法只带当前阶段已登场的人，未解锁角色不出现。
        val groupMembers = if (ownerIsGroup) {
            activeMembers.map { c ->
                DuoMember(
                    name = c.name,
                    state = save?.stateOf(c.id) ?: c.state,
                    stats = c.stats,
                    desc = c.desc,
                    persona = c.persona,
                    scenario = c.scenario,
                    greeting = c.greeting,
                    example = c.example,
                    appearance = c.appearance,
                    supplement = c.supplement,
                    facts = c.facts
                )
            }
        } else emptyList()
        // 双人模式：恰好两个成员且不是渐进玩法时启用独立状态值。
        // 渐进玩法即使只有两个人在场也走群聊协议，避免阶段推进时协议来回切换。
        val duo = if (ownerIsGroup && !voice.staged && memberIds.size == 2) groupMembers else emptyList()
        val memberLooks = activeMembers
            .map { it.name to it.appearance }
            .filter { it.second.isNotBlank() }
            .toMap()
        val memberSupplements = activeMembers
            .map { it.name to it.supplement }
            .filter { it.second.isNotBlank() }
            .toMap()
        // 群聊（三人及以上）的事实卡也要按人注入。以前只给双人模式传了 facts，
        // 群聊里 character 为空，成员写的事实卡一条都进不了提示词。
        val memberFacts = activeMembers
            .mapNotNull { c ->
                val list = Fact.cleanAll(c.facts)
                if (list.isEmpty()) null else c.name to list
            }
            .toMap()
        val memoriesAll = store.data.value.memories.filter {
            if (save != null) it.saveId == save.id else it.ownerId == chat.ownerId
        }
        // 挑一次，两个地方用：拼 prompt 和给预算面板报「带了几条」。
        // 各挑一次的话，面板上的条数和实际注入的可能对不上（相关度打分不该跑两遍）。
        val pickedMemories = MemoryPick.pick(
            memoriesAll, query,
            day = promptDay,
            anchorEpochDay = save?.calendarStart
        )
        val coreText = coreTextFor(save)
        // 世界书只看最近几轮可见对话和本轮输入：聊到的新地点、新人物能把对应条目拉进来。
        val loreScan = buildString {
            chat.messages.filter { !it.hidden && it.image == null }.takeLast(6)
                .forEach { appendLine(it.text) }
            appendLine(query)
        }
        val text = Prompt.build(
            name = character?.name ?: group?.name ?: "角色",
            desc = character?.desc ?: group?.desc.orEmpty(),
            persona = character?.persona.orEmpty(),
            scenario = character?.scenario.orEmpty(),
            greeting = character?.greeting.orEmpty(),
            example = character?.example.orEmpty(),
            state = state,
            worlds = worldsOf(character, group, save),
            // 近的必带、远的按关键词捞：只 takeLast 会让聊得久的人「失忆」
            memories = pickedMemories,
            isGroup = ownerIsGroup,
            memberNames = memberNames,
            appearance = character?.appearance.orEmpty(),
            looks = memberLooks,
            supplement = character?.supplement.orEmpty(),
            supplements = memberSupplements,
            player = store.profile.value,
            preDoc = store.preDocText(),
            // 关掉「核心记忆」就既不生成也不注入：设置页写的是「只靠对话记忆」，
            // 留着旧核心记忆继续注入会和开关说明不符。
            // 事件簿跟着核心记忆一起开关：它也是「折叠过的记忆」。
            summary = coreText,
            // 计划按游戏内天数注入，不进记忆池：池子会淘汰，计划越久越不能丢。
            // 各取 3 条封顶：同一天堆七八个约定只会稀释注意力。
            plansToday = PlanBook.today(save?.plans.orEmpty(), promptDay).take(3).map { it.text },
            planStrong = PlanBook.strongToday(save?.plans.orEmpty(), promptDay).isNotEmpty(),
            plansTomorrow = PlanBook.tomorrow(save?.plans.orEmpty(), promptDay).take(3).map { it.text },
            // 技能原文放在系统提示最前面：用户要的是「AI 先读技能再说话」。
            skills = enabledSkillsOf(chat.id).map { it.name to SkillText.full(it) },
            stats = character?.stats.orEmpty(),
            // 事实卡跟存档快照里的那份角色走（上面 character 已经是 save 优先），
            // 所以回溯旧存档时，称呼、约定也会跟着回到当时的样子。
            facts = character?.facts.orEmpty(),
            memberFacts = memberFacts,
            clockDay = promptDay,
            clockMinute = promptMinute,
            calendarStart = save?.calendarStart,
            plans = save?.plans.orEmpty(),
            intimacy = intimacyScore,
            agendaToday = agendaToday.map { AgendaBook.line(it) },
            agendaStrong = agendaToday.isNotEmpty() && save?.agendaNoticedDay != promptDay,
            agendaTomorrow = agendaTomorrow.map { AgendaBook.line(it) },
            agendaOwner = lifeChar?.name.orEmpty(),
            dateEntries = save?.dateEntries.orEmpty(),
            dateBookBuiltins = lifeCfg.dateBookEnabled,
            event = event,
            gameplay = character?.gameplay ?: group?.gameplay,
            gameplayStage = save?.gameplayStage ?: 0,
            gameplayStageRounds = save?.gameplayStageRounds ?: 0,
            duo = duo,
            duoRelation = group?.desc.orEmpty(),
            members = groupMembers,
            loreScan = loreScan
        )
        return SystemPack(text, pickedMemories.size, pickedMemories.count { it.pinned }, coreText.length)
    }

    private suspend fun startTurn(rawText: String, appendUser: Boolean) {
        val text = rawText.trim()
        if (text.isEmpty() || generating) return
        val chat = store.chat(activeChatId) ?: return
        val cfg = store.config.value
        if (cfg.key.isBlank() || cfg.base.isBlank()) {
            banner = "先在「设置」里填写 API 地址与密钥"
            return
        }

        var save = store.save(chat.saveId)
        // 玩家自己把时间推到第二天时，这一轮的 prompt 就该按新的一天写。
        // 若等到 commit 里才 +1，「次日清晨」这一轮反而还在用昨天的日程。
        val promptClock = run {
            val today = save?.day ?: 1
            val baseMinute = StoryClock.minute(save?.minuteOfDay ?: StoryClock.UNKNOWN)
            // 和原来一样按「这轮发送后」的玩家轮数判断，先算时钟再建消息，消息才能带上正确的游戏日
            val rounds = chat.messages.count { it.role == "user" } + if (appendUser) 1 else 0
            val settled = daySettledAt[chat.id]
            // 这一轮已经结算过（重试 / 中止后重发）就不再预判，否则会按明天写 prompt 却只加一天
            val already = settled != null && rounds <= settled
            if (!already && DaySkip.hit(text)) {
                val stated = StoryClock.parseClockMinute(text)
                (today + 1) to (stated ?: StoryClock.DEFAULT_MINUTE)
            } else {
                // 这一句里如果明说了钟点（「现在是下午三点」），本轮 prompt 就该按新钟点写
                today to (StoryClock.parseClockMinute(text) ?: baseMinute)
            }
        }
        val promptDay = promptClock.first
        val promptMinute = promptClock.second
        val base = if (appendUser) {
            // 消息记下所属游戏日：下一轮它进了历史，模型能看见「这是第几天说的话」
            val userMsg = ChatMessage(
                id = newId("m_"), role = "user", text = text,
                ts = System.currentTimeMillis(), day = promptDay
            )
            chat.copy(messages = chat.messages + userMsg, updatedAt = System.currentTimeMillis())
        } else {
            chat.copy(messages = chat.messages.filterNot { it.failed }, updatedAt = System.currentTimeMillis())
        }
        store.upsertChat(base)
        val ownerIsGroup = save?.isGroup == true || store.group(chat.ownerId) != null
        // 设定一律取存档快照；万一这条对话没有存档（极旧的脏数据），退回模板
        val character = save?.character(chat.ownerId) ?: store.character(chat.ownerId)
        val group = save?.group ?: store.group(chat.ownerId)
        val state = save?.state ?: character?.state ?: group?.state ?: CharState()

        // 角色自己的日程：按剧情日期确定性铺开，不额外调模型。
        // 更新后的存档要带进这一轮 prompt，否则新铺的日程这一轮看不到。
        if (save != null) {
            save = ensureAgendaForSave(save, character, group, promptDay)
        }

        // 概率事件：只有从云端模板取来的角色才掷骰，而且必须在拼 prompt 之前问完。
        // 失败、超时、没登录都返回 null，这轮就当没有事件。
        val cloudEvent = cloud.rollEvent(character?.tplId ?: 0L, chat.id)?.text

        // 云端事件没来时，再按亲密度掷本地突发事件：
        // 亲密阶段越高越容易发生，事件池只取与当前阶段和时段相符的条目，
        // 同一轮重试按存档/会话/轮次得到同一结果，不会靠重试刷事件。
        val lifeCfg = store.lifeConfig.value
        var localEvent: String? = null
        if (cloudEvent == null && lifeCfg.incidentsEnabled && save != null) {
            val lifeChar = lifeCharacterFor(save, character, group)
            if (lifeChar != null) {
                val lifeState = save.stateOf(lifeChar.id)
                val score = Intimacy.score(lifeState, lifeChar.stats)
                val turnNo = base.messages.count { it.role == "user" }
                val hit = Incident.maybeTrigger(
                    save.incidents, score, promptDay, promptMinute, turnNo, save.id, chat.id
                )
                if (hit != null) {
                    localEvent = hit.text
                    val next = save.copy(
                        incidents = Incident.triggered(save.incidents, hit, turnNo, promptDay)
                    )
                    store.upsertSave(next)
                    save = next
                }
            }
        }
        val eventText = cloudEvent ?: localEvent

        val pack = systemPack(chat, save, character, group, state, promptDay, promptMinute, text, ownerIsGroup, eventText)
        // 群聊成员名单：生成完拿它体检输出（双人、群聊/渐进玩法都走这里），不合格重试一次。
        // 渐进玩法只拿当前阶段已登场的角色，未解锁的人不在允许发言名单里。
        val voice = groupVoice(save, group)
        val duoNames = if (ownerIsGroup) voice.voiceNames else emptyList()
        val system = pack.text
        val historyMessages = if (appendUser) base.messages.dropLast(1)
        else base.messages.dropLastWhile { it.role == "user" }
        val history = buildHistory(historyMessages, save?.calendarStart, prefixSpeaker = ownerIsGroup)
        // 作者注释插在历史末尾：越靠近生成位置，指令权重越高。
        // 它不写进 chat.messages —— 写进去下一轮就成了「说过的话」，会被当成剧情复述。
        val roundsNow = base.messages.count { it.role == "user" }
        val note = authorNoteFor(chat, roundsNow)
        val historyWithNote = if (note != null) history + ("system" to note) else history
        val cfgNow = store.config.value
        // 玩家消息里的（）是旁白，不是对角色说的话。必须在输入端打标：
        // 只靠 system 里的一条规则，模型仍会把旁白当成「玩家告诉她的信息」。
        var promptUser = Prompt.annotateUser(text)
        val mentionedNames = if (group != null) {
            voice.activeMembers
                .filter { text.contains("@" + it.name) }
                .map { it.name }
        } else emptyList()
        // 阶段切换后的第一轮：要求新解锁的人必须登场开口，不能只用旁白一笔带过。
        val stageRequiredNames = run {
            val gp = group?.gameplay?.takeIf { it.stages.isNotEmpty() } ?: return@run emptyList<String>()
            val info = GameplayFlow.active(gp, voice.allMembers.map { it.name }, save?.gameplayStage ?: 0)
            val stageRounds = save?.gameplayStageRounds ?: 0
            if (!info.done && info.stageIndex >= 1 && stageRounds == 0) info.newNames else emptyList()
        }
        val requiredNames = (mentionedNames + stageRequiredNames).distinct()
        if (mentionedNames.isNotEmpty()) {
            promptUser += "\n\n（本轮只让 ${mentionedNames.joinToString("、")} 回应，其他人保持沉默）"
        }
        if (stageRequiredNames.isNotEmpty()) {
            promptUser += "\n\n（本轮必须让刚登场的 ${stageRequiredNames.joinToString("、")} 出场并至少写一段 <turn name=\"角色名\">；这是本阶段第一次见面，不要写成早就认识）"
        }

        // 量一遍这一轮到底发了什么。放在真正发起请求之前，数字和接下来
        // 交给 llm.stream 的四个参数完全同源，不存在「面板一套、实际一套」。
        val historyDropped = run {
            // 24 条是窗口，不是全部。被挤掉多少条，才是「她怎么忘了」的答案。
            val eligible = historyMessages.count {
                it.image == null && !it.hidden && !it.failed && it.text.isNotBlank()
            }
            (eligible - history.size).coerceAtLeast(0)
        }
        val summaryCfg = store.summaryConfig.value
        contextReports = contextReports + (
            chat.id to ContextMeter.measure(
                chatId = chat.id,
                model = cfgNow.model,
                contextTokens = ModelCatalog.lookup(cfgNow.model).contextTokens ?: 8192,
                system = system,
                history = history,
                historyDropped = historyDropped,
                userText = promptUser,
                noteText = note.orEmpty(),
                memoryCount = pack.memoryCount,
                pinnedCount = pack.pinnedCount,
                coreChars = pack.coreChars,
                coreBudget = if (summaryCfg.enabled) coreBudgetChars(cfgNow.model, summaryCfg) else 0
            )
        )

        generating = true
        streamingText = ""
        streamingSegments = emptyList()
        val sb = StringBuilder()
        liveBuf = sb
        liveChatId = chat.id
        liveUserText = text
        liveGroup = ownerIsGroup
        // 这一轮的身份。回溯会把 turnSeq +1，之后无论正常结束还是取消回调，
        // 只要对不上就说明这一轮已经被用户作废，不能再往会话里写。
        val seq = ++turnSeq
        // 界面推送节流：模型一秒能吐几十个 chunk，每个都重组一次没必要
        var lastPush = 0L

        genJob = viewModelScope.launch {
            // 每两秒把已收到的字落一次盘。进程被系统回收时 finally 不会执行，
            // 这份草稿就是唯一的遗物；下次打开会话会把它接成一条「生成中断」的消息。
            val draft = launch(Dispatchers.IO) {
                while (isActive) {
                    delay(2000)
                    val snap = synchronized(liveLock) {
                        if (liveBuf === sb && sb.isNotEmpty()) visiblePart(sb.toString()) else ""
                    }
                    if (snap.isNotBlank()) store.saveDraft(chat.id, snap)
                }
            }
            try {
                llm.stream(cfgNow, system, historyWithNote, promptUser) { chunk ->
                    // onDelta 在网络线程上跑。Compose 的 state 写在这里，主线程
                    // 读到的可能还是旧值（快照隔离），界面就不刷新了 —— 明明在收字，
                    // 用户却看着一片空白。所以只在这里累积，显示交给主线程。
                    val shown = synchronized(liveLock) {
                        sb.append(chunk)
                        visiblePart(sb.toString())
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastPush >= 50) {
                        lastPush = now
                        val segs = if (duoNames.isNotEmpty()) {
                            val parsedSegs = GroupSplit.parse(shown, duoNames, store.profile.value.name).segments
                            if (duoNames.size == 1) {
                                parsedSegs.map { if (it.speaker == null) it.copy(speaker = duoNames[0]) else it }
                            } else parsedSegs
                        } else emptyList()
                        viewModelScope.launch(Dispatchers.Main) {
                            if (seq == turnSeq) {
                                streamingText = shown
                                streamingSegments = segs
                            }
                        }
                    }
                }
                // 群聊先体检，不合格就带着问题重试一次。
                // 串台一旦写进历史，后面每一轮都带着它往下滚，必须在进历史之前拦掉。
                var finalRaw = sb.toString()
                val problem = if (seq == turnSeq) {
                    when {
                        voice.duoMode && duoNames.size == 2 -> Prompt.duoProblem(finalRaw, duoNames)
                        ownerIsGroup && duoNames.isNotEmpty() -> GroupSplit.problem(
                            Prompt.splitState(finalRaw).first,
                            duoNames,
                            requiredNames,
                            store.profile.value.name,
                            allowPlainSingle = duoNames.size == 1
                        )
                        else -> null
                    }
                } else null
                if (problem != null) {
                    val retry = StringBuilder()
                    val retryRule = if (voice.duoMode && duoNames.size == 2) {
                        "请重写这一轮，严格按【输出格式】给出两个人各自的 <turn> 段，不要解释。"
                    } else {
                        "请重写这一轮，严格按【输出格式】用 <turn name=\"角色名\"> 分段写出各成员的段落，每个角色段首带该角色自己的 <state> 状态块，不要解释。"
                    }
                    runCatching {
                        llm.stream(
                            cfgNow, system,
                            historyWithNote + ("user" to
                                "你上一轮的输出不合格：$problem\n$retryRule"),
                            promptUser
                        ) { chunk -> retry.append(chunk) }
                    }
                    if (retry.isNotBlank()) {
                        synchronized(liveLock) {
                            sb.clear()
                            sb.append(retry)
                        }
                        finalRaw = retry.toString()
                    }
                }
                if (seq == turnSeq) commit(chat.id, text, finalRaw, ownerIsGroup)
            } catch (c: CancellationException) {
                if (sb.isNotEmpty() && seq == turnSeq) {
                    commit(chat.id, text, sb.toString(), ownerIsGroup, partial = true)
                }
                throw c
            } catch (t: Throwable) {
                val msg = t.message ?: "网络异常"
                // 断在第 800 字，不该连这 800 字一起扔 —— 服务端已经按 800 字收了钱。
                // 先落已生成的部分，再补一条说明，用户至少知道发生了什么。
                val wrote = if (sb.isNotEmpty() && seq == turnSeq) {
                    commit(chat.id, text, sb.toString(), ownerIsGroup, partial = true)
                } else false
                if (seq == turnSeq && !wrote) {
                    appendSysNote(chat.id, "这一轮没拿到回复：$msg")
                }
            } finally {
                draft.cancel()
                store.clearDraft(chat.id)
                // 只清自己那一轮的缓冲：用户点完停止立刻发下一句时，这里可能
                // 已经被新一轮换成别的 StringBuilder 了，无脑重置会把它清空。
                synchronized(liveLock) {
                    if (liveBuf === sb) {
                        liveBuf = StringBuilder()
                        liveChatId = null
                        liveUserText = ""
                    }
                }
                // 只有自己还是「当前这一轮」时才收尾。用户点停止后立刻发下一句时，
                // 新的一轮已经把 genJob / generating 换掉了，旧协程再写一遍会把
                // 新流标记成「没在生成」—— 界面不显示，字却一直在扣 token。
                if (seq == turnSeq) {
                    generating = false
                    streamingText = ""
                    streamingSegments = emptyList()
                    genJob = null
                }
                saveNow()
            }
        }
    }

    /** 系统提示气泡：红色、带重试，不参与上下文。 */
    private fun appendSysNote(chatId: String, text: String) {
        store.chat(chatId)?.let { c ->
            store.upsertChat(
                c.copy(
                    messages = c.messages + ChatMessage(
                        id = newId("m_"), role = "ai", text = text,
                        ts = System.currentTimeMillis(), failed = true
                    ),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun stopGenerating() {
        val job = genJob
        // 先落盘再取消。原来直接 cancel，协程里的半截内容随 sb 一起被回收，
        // 用户点「停止」反而把刚看到的一大段弄没了。
        val snapshot = synchronized(liveLock) { liveBuf.toString() }
        if (job != null && snapshot.isNotEmpty() && liveChatId != null) {
            turnSeq++          // 让协程自己的回调闭嘴，避免重复提交
            commit(liveChatId!!, liveUserText, snapshot, liveGroup, partial = true)
            synchronized(liveLock) { liveBuf = StringBuilder() }
            liveChatId = null
        }
        job?.cancel()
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

    /**
     * 设置页的「测试连接」：只探活，不出图。
     *
     * 单独做一条而不是让用户点一次出图去试，是因为出图失败要等 5 秒连接超时，
     * 而且分不清「服务没开」和「模型没加载」。
     */
    // ---------- 技能 ----------

    /**
     * 拉一次云端技能列表。
     *
     * 列表接口不带正文（100 条 × 200 KB 太重），所以按 updated_at 判断要不要补拉详情：
     * 本地有且没更新过就直接沿用，省一次往返，也让断网时刷新失败不至于把正文清空。
     */
    fun refreshSkills(quiet: Boolean = true) {
        if (!cloud.loggedIn) {
            if (!quiet) skillsError = "先登录云账号才能下载技能"
            return
        }
        if (skillsLoading) return
        skillsLoading = true
        skillsError = null
        viewModelScope.launch {
            val remote = cloud.skills().getOrElse { e ->
                skillsLoading = false
                if (!quiet) skillsError = e.message ?: "拉取技能失败"
                return@launch
            }
            val cached = store.skills().associateBy { it.id }
            val merged = ArrayList<SkillItem>(remote.size)
            for (item in remote) {
                val old = cached[item.id]
                if (old != null && old.updatedAt == item.updatedAt && old.body.isNotBlank()) {
                    merged += item.copy(body = old.body)
                } else {
                    val full = cloud.skill(item.id).getOrNull()
                    merged += (full ?: item.copy(body = old?.body.orEmpty()))
                }
            }
            skills = merged
            store.saveSkills(merged)
            skillsLoading = false
        }
    }

    /** 勾选/取消一个技能，只影响这一个会话。 */
    fun toggleSkill(chatId: String, skillId: Long) {
        val chat = store.chat(chatId) ?: return
        val set = chat.enabledSkills.toMutableSet()
        if (!set.add(skillId)) set.remove(skillId)
        store.upsertChat(chat.copy(enabledSkills = set.toList(), updatedAt = System.currentTimeMillis()))
    }

    /** 当前会话启用的技能（正文齐全的），拼提示词时原样传进去。 */
    fun enabledSkillsOf(chatId: String?): List<SkillItem> {
        val chat = store.chat(chatId) ?: return emptyList()
        if (chat.enabledSkills.isEmpty()) return emptyList()
        val byId = skills.associateBy { it.id }
        return chat.enabledSkills.mapNotNull { byId[it] }.filter { it.body.isNotBlank() }
    }

    fun uploadSkill(chatId: String?, parsed: SkillZip.Parsed, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            cloud.uploadSkill(parsed.name, parsed.summary, parsed.body, parsed.files)
                .onSuccess { id ->
                    // 先把刚上传的塞进本地列表再勾选：不等下一次列表请求，传完立刻能用。
                    val now = System.currentTimeMillis()
                    val item = SkillItem(
                        id = id,
                        name = parsed.name,
                        summary = parsed.summary,
                        body = parsed.body,
                        files = parsed.files,
                        size = parsed.chars.toLong(),
                        mine = true,
                        createdAt = now,
                        updatedAt = now
                    )
                    skills = skills.filterNot { it.id == id } + item
                    store.saveSkills(skills)
                    chatId?.let { cid -> store.chat(cid) }?.let { c ->
                        if (id > 0 && id !in c.enabledSkills) {
                            store.upsertChat(
                                c.copy(enabledSkills = c.enabledSkills + id, updatedAt = now)
                            )
                        }
                    }
                    onDone(true, "已上传「${parsed.name}」，已为当前会话启用")
                    refreshSkills()
                }
                .onFailure { onDone(false, it.message ?: "上传失败") }
        }
    }

    fun deleteSkill(id: Long, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            cloud.deleteSkill(id)
                .onSuccess {
                    skills = skills.filterNot { it.id == id }
                    store.saveSkills(skills)
                    onDone(true, "已删除")
                }
                .onFailure { onDone(false, it.message ?: "删除失败") }
        }
    }

    /** 读 LocalDream 的模型列表（8808）。 */
    fun loadLocalModels(cfg: ImageConfig, onDone: (Boolean, String) -> Unit) {
        if (localModelsLoading) return
        localModelsLoading = true
        viewModelScope.launch {
            localPainter.models(cfg)
                .onSuccess {
                    localModels = it
                    onDone(true, if (it.isEmpty()) "LocalDream 里还没有下载模型" else "找到 ${it.size} 个模型")
                }
                .onFailure { onDone(false, it.message ?: "读取模型失败") }
            localModelsLoading = false
        }
    }

    /**
     * 选中一个模型：先存配置，再让 LocalDream 加载它。
     *
     * 存配置放在加载之前，是因为 ensureReady 读的就是配置里的 localModel；即使这次
     * 加载失败，用户重试时也不用再选一遍。分辨率跟着模型的 generation_size 走——
     * NPU 模式要求生成尺寸与加载尺寸完全一致，用 512 去跑 1024 的模型会直接报错。
     */
    fun pickLocalModel(
        cfg: ImageConfig,
        model: LocalImageClient.LocalModel,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val next = cfg.copy(
                localModel = model.id,
                localModelName = model.name,
                localSize = model.generationSize.coerceIn(256, 1536)
            )
            store.saveImageConfig(next)
            localModelMsg = "正在加载 ${model.name}…"
            val r = localPainter.ensureReady(next) { hint -> localModelMsg = hint }
            r.onSuccess {
                localModelMsg = "已加载 ${model.name}"
                onDone(true, "已切换到 ${model.name}")
            }.onFailure {
                localModelMsg = null
                onDone(false, it.message ?: "加载失败")
            }
        }
    }

    /** 当前配置指向的模型类型；没读过列表时按 id 关键词猜。 */
    private fun localModelKind(img: ImageConfig): LocalImageClient.LocalModel {
        localModels.firstOrNull { it.id == img.localModel }?.let { return it }
        val l = img.localModel.lowercase()
        val kind = when {
            l.contains("qwen") -> "qwen21"
            l.contains("klein") || l.contains("flux") -> "klein"
            l.contains("z-image") || l.contains("zimage") -> "zimage"
            l.contains("sdxl") -> "sdxl"
            l.contains("anima") -> "anima"
            else -> ""
        }
        return LocalImageClient.LocalModel(img.localModel, img.localModelName, kind, img.localSize)
    }

    fun testLocalImage(img: ImageConfig, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            // 探活走 POST /tokenize，返回的 detail 已经把「端口没开 / 被冻结 / HTTP 错误码」分开了
            val probe = localPainter.probe(img)
            onDone(probe.ok, probe.detail)
        }
    }

    // ---------------- 玩家画像 ----------------

    fun profile(): PlayerProfile = store.profile.value

    fun saveProfile(p: PlayerProfile) = store.saveProfile(p)

    /** 这个会话里「她」是谁：单聊是角色本人，群聊取最近开口的那位。 */
    /** 当前这句是谁说的。优先存档快照，这样出图用的外貌也是这一局的。 */
    fun speakerOf(chat: ChatSession): Character? {
        val save = store.save(chat.saveId)
        fun of(id: String?): Character? = id?.let { save?.character(it) ?: store.character(it) }
        of(chat.ownerId)?.let { return it }
        chat.messages.lastOrNull { it.role == "ai" && it.speakerId != null && it.image == null }
            ?.speakerId
            ?.let { of(it) }
            ?.let { return it }
        val group = save?.group ?: store.group(chat.ownerId) ?: return null
        return group.memberIds.firstOrNull()?.let { of(it) }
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
        val local = img.backend == "local"
        // 这一轮到底发生了什么，只有状态卡的 reason 说得清：
        // 消息气泡往往是「……刚才，谢谢你。」这种对白，既没有地点也没有动作。
        val lastCard = chat.messages.lastOrNull { it.role == "ai" && it.card != null }?.card
        val moment = lastCard?.reason.orEmpty()
            .takeIf { it.isNotBlank() && it != Prompt.FALLBACK_REASON }
            ?: lastCard?.thought.orEmpty()
        val currentState = store.save(chat.saveId)?.state ?: who.state
        // 两条链路要的提示词形状完全不同：云端 gpt-image 读中文散文，
        // 本地 CLIP 只认英文 tag，超 77 个还会被 NPU 截断。
        // DiT 模型（FLUX.2 Klein / Qwen-Image 2.1 / Z-Image）读长句，SD 系读 tag。
        // auto 时按模型判断，用户也可以在设置里强制成某一种。
        val model = if (local) localModelKind(img) else LocalImageClient.LocalModel("", "", "", img.localSize)
        val prose = local && when (img.localPrompt) {
            "prose" -> true
            "tags" -> false
            else -> model.isDit
        }
        var prompt = if (local) {
            // 先拼一份纯英文兜底；动作与穿着等翻译回来再补。
            // 翻译失败也不会退回中文——宁可少画一点，也不要把汉字送进文本编码器。
            if (prose) {
                ImagePrompt.buildProse(
                    character = who,
                    state = currentState,
                    frame = lastCard?.frame.orEmpty(),
                    moment = moment.orEmpty(),
                    styleKey = img.style
                )
            } else {
                ImagePrompt.buildLocal(
                    character = who,
                    state = currentState,
                    frame = lastCard?.frame.orEmpty(),
                    styleKey = img.style
                )
            }
        } else {
            ImagePrompt.build(
                character = who,
                state = currentState,
                recent = chat.messages,
                styleKey = img.style,
                suffix = listOf(img.suffix, extra).filter { it.isNotBlank() }.joinToString("，"),
                moment = moment
            )
        }
        lastImagePrompt = prompt
        imaging = true
        imageStep = 0
        imageTotal = 0
        imageJob = viewModelScope.launch {
            try {
                // 本地失败直接报错，不自动回退云端：悄悄换成 gpt-image 会扣额度，
                // 风格也和 anythingv5 差得远，用户会以为模型坏了。
                val bytes = if (local) {
                    // 翻译与「拉起模型」并行：加载模型本来就要几十秒，翻译这几秒藏在里面，
                    // 两段等待不叠加。翻译失败返回空，提示词退回纯英文兜底。
                    val translatedJob = async { translateLocalPrompt(img, chat, lastCard, currentState) }
                    // 选了模型就先把它拉起来；没选（localModel 为空）就直接用当前加载的，
                    // 老用法不受影响。
                    localPainter.ensureReady(img) { hint -> imageHint = hint }
                        .getOrElse { throw it }
                    val tags = translatedJob.await()
                    if (tags.action.isNotBlank() || tags.outfit.isNotBlank()) {
                        prompt = if (prose) {
                            ImagePrompt.buildProse(
                                character = who,
                                state = currentState,
                                frame = lastCard?.frame.orEmpty(),
                                moment = moment.orEmpty(),
                                styleKey = img.style,
                                translated = tags.action,
                                outfitEn = tags.outfit
                            )
                        } else {
                            ImagePrompt.buildLocal(
                                character = who,
                                state = currentState,
                                frame = lastCard?.frame.orEmpty(),
                                styleKey = img.style,
                                translated = tags.action,
                                outfitEn = tags.outfit
                            )
                        }
                        lastImagePrompt = prompt
                    }
                    imageHint = ""
                    // LocalDream 每步都会推一条 progress，转成 0..100 喂给显影行。
                    // 提交后到第一步之间可能还有几秒排队，先给一句话，别让界面看起来没反应。
                    imageHint = "已提交，正在采样…"
                    localPainter.generate(img, prompt) { step, total ->
                        if (imageHint.isNotEmpty()) imageHint = ""
                        imageStep = step
                        imageTotal = total
                    }
                } else {
                    painter.generate(img, store.config.value, prompt)
                }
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
                    ts = now,
                    day = store.save(chat.saveId)?.day ?: 0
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

    /**
     * 把最后一条消息翻成 LocalDream 的英文 tag。
     *
     * 本地两条链路都要翻：CLIP 读不了汉字，DiT 虽然能读，中英混排也会让权重飘。
     * 失败返回空，调用方退回纯英文兜底——翻译是增强，不是必需，绝不能卡住出图。
     */
    private suspend fun translateLocalPrompt(
        img: ImageConfig,
        chat: ChatSession,
        card: StateCard?,
        state: CharState
    ): ImageTranslate.Tags {
        val cfg = translateApi(img) ?: return ImageTranslate.Tags("", "")
        val last = chat.messages.lastOrNull {
            it.image == null && !it.failed && it.text.isNotBlank()
        }?.text.orEmpty()
        val frame = card?.frame.orEmpty()
        if (last.isBlank() && frame.isBlank()) return ImageTranslate.Tags("", "")
        val sb = StringBuilder()
        return try {
            // 15 秒：短输出足够，再久用户就该觉得卡了。半截 tag 不如不用。
            val finished = withTimeoutOrNull(15_000) {
                llm.stream(
                    cfg,
                    ImageTranslate.system(),
                    emptyList(),
                    ImageTranslate.user(last, frame, state.outfit, state.scene)
                ) { sb.append(it) }
                true
            }
            if (finished != true) ImageTranslate.Tags("", "") else ImageTranslate.parse(sb.toString())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            ImageTranslate.Tags("", "")
        }
    }

    /** 翻译用哪套接口：默认复用对话模型；独立配置时只换地址、密钥与模型名。 */
    private fun translateApi(img: ImageConfig): ApiConfig? {
        val chat = store.config.value
        val cfg = if (img.localTranslateReuse) chat else chat.copy(
            base = img.localTranslateBase.trim().ifBlank { chat.base },
            key = img.localTranslateKey.trim().ifBlank { chat.key },
            model = img.localTranslateModel.trim()
        )
        if (cfg.base.isBlank() || cfg.key.isBlank() || cfg.model.isBlank()) return null
        // 翻译要短要稳：200 token 够 12 个 tag，温度压到 0.2 免得它自由发挥
        return cfg.copy(maxTokens = 200, temperature = 0.2f, stream = false, reasoningEffort = "minimal")
    }

    /**
     * 上次跨日结算时的玩家轮次，按 chat 记。
     *
     * 只活在内存里：重启后最坏情况是同一段剧情多减一次半，不值得为它改存档结构。
     */
    private val daySettledAt = mutableMapOf<String, Int>()

    /** 模型在状态块里给的约定；时间词不认识、事件太长、或推到一个月以外，都丢掉。 */
    private fun planFrom(delta: StateDelta): PlanBook.Found? {
        val whenText = delta.planWhen ?: return null
        val what = PlanBook.normalize(delta.planWhat ?: return null) ?: return null
        val offset = PlanBook.offsetOf(whenText) ?: return null
        if (offset > PlanBook.MAX_OFFSET) return null
        return PlanBook.Found(whenText, what, offset)
    }

    internal fun commit(chatId: String, userText: String, raw: String, isGroup: Boolean, partial: Boolean = false): Boolean {
        val chat = store.chat(chatId) ?: return false
        // 以前这里两处都是静默 return：模型没吐字、或只吐了个状态块，
        // 界面上什么都不发生，token 却照扣。用户只会觉得「软件把回复吞了」。
        // 现在一律留一条可点击重试的说明。
        if (raw.isBlank()) {
            appendSysNote(chatId, "模型这次一个字都没返回（多半是网关截断或额度问题），点这条重试。")
            return false
        }
        // 多角色模式（双人 / 群聊 / 渐进玩法）统一走这里：每个在场角色各自解析状态、各自记账。
        if (isGroup) {
            val save0 = store.save(chat.saveId)
            val group0 = save0?.group ?: store.group(chat.ownerId)
            if (group0 != null) {
                val voice0 = groupVoice(save0, group0)
                return commitGroup(chat, save0, group0, voice0, userText, raw, partial)
            }
        }
        val (visible, parsed) = Prompt.splitState(raw)
        if (visible.isBlank()) {
            appendSysNote(chatId, "模型这轮只返回了状态数据，没有正文。把「回复长度」调大再试一次。")
            return false
        }

        val ownerId = chat.ownerId
        val save = store.save(chat.saveId)
        val group = save?.group ?: store.group(ownerId)
        val voice = groupVoice(save, group)
        val character = save?.character(ownerId) ?: store.character(ownerId)
        // 群聊先按协议/名字前缀切好：后面时间、约定、记忆、消息都只吃去掉标签的纯正文，
        // 避免 <turn>、名字前缀漏进记忆或干扰正则。渐进玩法只认当前已登场的角色，
        // 未解锁角色即使被模型写出来也会被当作名单外的人拦下重试。
        val groupMembers = if (isGroup && group != null) voice.activeMembers else emptyList()
        val groupSplitResult = if (isGroup && group != null) {
            val parsedSplit = GroupSplit.parse(visible, groupMembers.map { it.name }, store.profile.value.name)
            if (groupMembers.size == 1 && parsedSplit.segments.isNotEmpty() &&
                parsedSplit.segments.all { it.speaker == null } && parsedSplit.unknownSpeakers.isEmpty()
            ) {
                // 单人在场的渐进阶段允许自然正文：归属给唯一在场的人，不显示成旁白
                parsedSplit.copy(segments = parsedSplit.segments.map { it.copy(speaker = groupMembers[0].name) })
            } else parsedSplit
        } else null
        val replyText = groupSplitResult?.segments
            ?.joinToString("\n") { it.text }
            ?.takeIf { it.isNotBlank() } ?: visible
        val state = save?.state ?: character?.state ?: group?.state ?: CharState()
        val delta = parsed ?: Prompt.fallbackDelta(userText, state)
        var newState = Prompt.apply(state, delta, character?.stats.orEmpty())
        var shameDelta = delta.shame

        val dayBefore = save?.day ?: 1
        val minuteBefore = StoryClock.minute(save?.minuteOfDay ?: StoryClock.UNKNOWN)
        var plans = save?.plans.orEmpty()

        // 剧情跨到第二天：羞耻度砍半，游戏内天数 +1。
        // 玩家自己写「第二天 / 次日」就是真的翻篇，连着两轮各推一天也照算；
        // 只有模型单方面复述「第二天早上」时才按相邻轮去重，否则 40 会一路掉到 10。
        val byUser = DaySkip.hit(userText)
        val rounds = chat.messages.count { it.role == "user" }
        val last = daySettledAt[chat.id]
        // 同一轮只结算一次：重试、中止后重发时 rounds 没变，不能再加一天
        val already = last != null && rounds <= last
        val crossedByText =
            !already && (byUser || (DaySkip.hit(replyText) && DaySkip.shouldSettle(rounds, last)))
        // prompt 是 startTurn 按「当时的天数」构建的。模型单方面推进的那一轮，
        // 强提示并没有真的注入过，所以 noticedDay 必须按 promptDay 记，
        // 否则到期提醒会在没人看见的情况下被标成「已提过」。
        val promptDay = if (!already && byUser) dayBefore + 1 else dayBefore

        // 时间：模型给的 t / at 是主路，正则只在它没给时兜底。
        //
        // 同一句「15 分钟」，可能是流逝、剩余、也可能是路程，只有模型分得清；
        // 正则只认「过了 / 过去 / 之后」这些明确标记，宁可少走也不乱走。
        //
        // 钟点只认两处：模型在状态块里明确给的 at，和玩家自己说的话。
        // **不再从模型台词里抓** —— 这是时间乱跳的头号来源：台词里随便一句
        // 「她想起昨晚十点的事」「明天早上八点见」都会被当成「现在是十点」，
        // 而钟点是绝对值，认错一次整条时间线就错位。流逝量（过了多久）是相对值，
        // 认错只差几十分钟，所以台词里的流逝仍然兜底。
        //
        // 玩家说几就是几：玩家的钟点压过模型在状态块里给的 at。
        // 3.32.0 是反过来的（at 优先），于是玩家说「晚上六点」、模型给了 at="12:00"，
        // 时间就跳到了中午。玩家是这个世界里唯一有权威定时间的人。
        val statedMinute = StoryClock.parseClockMinute(userText)
            ?: StoryClock.parseClockMinute(delta.at.orEmpty())
        // 玩家的话完整解析（他说「三天后」就是三天）；模型的台词只认分钟/小时，
        // 且封顶 12 小时 —— 「整整一天」「三天后」这类是它在推进剧情，
        // 不是时间真的过去了，日期推进权只属于玩家。
        val advance = delta.t.takeIf { it > 0 }?.coerceAtMost(StoryClock.MAX_MODEL_STEP_MINUTES)
            ?: StoryClock.parseDuration(userText)
            ?: StoryClock.parseDuration(
                replyText,
                allowDays = false,
                capMinutes = StoryClock.MAX_MODEL_STEP_MINUTES
            )

        var day = dayBefore
        var minuteOfDay = minuteBefore
        if (crossedByText) {
            // 跨日不沿用旧钟点（21:40 直接变次日 21:40 明显不对），统一落到 07:20，
            // 除非这一轮把钟点说定了。
            day = dayBefore + 1
            minuteOfDay = statedMinute ?: StoryClock.DEFAULT_MINUTE
        } else {
            // 钟点说死了就不再叠加流逝量：玩家说「晚上六点」意思是「现在就是六点」，
            // 不是「六点之后再过十八小时」。两者叠加会把 18:00 推到第二天 12:00。
            val (d, m) = StoryClock.resolveStated(day, minuteOfDay, statedMinute, advance)
            day = d
            minuteOfDay = m
        }
        // 时间只许往前走。模型在已经 21:40 的剧情里写「现在是下午三点」，
        // 多半是回顾、假设或者干脆在编；往回拨会把约定到期、跨日结算全搞乱。
        val settled = StoryClock.forwardOnly(dayBefore, minuteBefore, day, minuteOfDay)
        day = settled.first
        minuteOfDay = settled.second

        // 跨日（文本推进，或时间累加跨过零点）都要结算，且每轮只结算一次。
        if (day > dayBefore && !already) {
            val (settled, change) = DaySkip.settle(newState)
            newState = settled
            shameDelta += change
            daySettledAt[chat.id] = rounds
        }

        // 玩家用旁白说明换了地方（「东西都搬到新家了」），模型却没更新 scene 时，
        // 用旁白里的地点兜底。只在模型没给、或给的和上一轮一模一样时才覆盖——
        // 它真换了场就听它的，词典不可能比模型更清楚现场。
        val moveTo = LocationPick.from(userText)
        if (moveTo != null && (delta.scene.isNullOrBlank() || delta.scene == state.scene)) {
            newState = newState.copy(scene = moveTo)
        }

        // 新约定：模型给了就用，没给走本地正则兜底。兜底只认字面时间词，宁可漏。
        val found = planFrom(delta) ?: PlanBook.extract(userText) ?: PlanBook.extract(replyText)
        if (found != null) {
            plans = PlanBook.add(
                plans,
                Plan(
                    id = newId("plan_"),
                    text = found.what,
                    dueDay = day + found.offset,
                    createdDay = day,
                    createdAt = System.currentTimeMillis()
                )
            )
        }

        // 完成态：这一轮把某件约定的事做完了，立刻摘卡，不等天数。
        // 玩家改用旁白推进场景时 day 根本不前进，卡片会永远挂在「明天」，
        // 每轮往 prompt 里注入「你们约好明天搬家」，剧情就锁死在搬家前一天。
        // 模型给了 plan.done 就用，没给就从这一轮的话里认。
        val doneWhat = delta.planDone?.takeIf { it.isNotBlank() }
            ?: PlanBook.doneFrom(userText, plans)?.text
        if (doneWhat != null) {
            val (rest, done) = PlanBook.complete(plans, doneWhat)
            if (done.isNotEmpty()) {
                plans = rest
                val now = System.currentTimeMillis()
                // 进记忆时用中性陈述：下一轮她靠这条知道「已经搬完了」，
                // 不至于又去整理「最后一摞书」。
                done.forEach { p ->
                    store.addMemory(
                        MemoryNode(
                            id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id, saveId = chat.saveId,
                            text = "你们一起把「${p.text}」这件事做完了。",
                            day = day, ts = now
                        )
                    )
                }
            }
        }

        // 到期没去成 → 转成一条普通记忆，角色以后还能提起这次爽约
        val (afterTick, missed) = PlanBook.tick(plans, day)
        plans = afterTick
        missed.forEach { p ->
            store.addMemory(
                MemoryNode(
                    id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id, saveId = chat.saveId,
                    text = PlanBook.missedMemory(p), day = day, ts = System.currentTimeMillis()
                )
            )
        }

        // 这一轮已经把「今天要做什么」强提过了，当天不再重复强提。
        // 用 promptDay 而不是 day：模型单方面推进的那一轮并没有真正注入过强提示。
        val strong = PlanBook.strongToday(plans, promptDay)
        if (strong.isNotEmpty()) {
            val ids = strong.map { it.id }.toHashSet()
            plans = plans.map { if (it.id in ids) it.copy(noticedDay = promptDay) else it }
        }

        // 渐进玩法阶段推进：按「玩家消息 id」去重，重试同一轮不重复累加、不连跳两阶段。
        // 模型给的 stageDone=true 可在聊满 1 轮后提前推进；否则聊满阶段最多轮数自动推进。
        var nextStage = save?.gameplayStage ?: 0
        var nextStageRounds = save?.gameplayStageRounds ?: 0
        var nextStageUserId = save?.gameplayStageUserId ?: ""
        var stageAdvancedTo: Int? = null
        val stageGp = group?.gameplay?.takeIf { it.stages.isNotEmpty() }
        if (save != null && stageGp != null && nextStage < stageGp.stages.size) {
            val lastUserId = chat.messages.lastOrNull { it.role == "user" && !it.hidden }?.id.orEmpty()
            if (lastUserId.isNotEmpty() && lastUserId != nextStageUserId) {
                val roundsNow = nextStageRounds + 1
                val next = GameplayFlow.nextStageIndex(
                    stageGp.stages, nextStage, roundsNow, parsed?.stageDone == true
                )
                nextStageUserId = lastUserId
                if (next > nextStage) {
                    nextStage = next
                    nextStageRounds = 0
                    stageAdvancedTo = next
                } else {
                    nextStageRounds = roundsNow
                }
            }
        }

        // 进度只写存档。模板的初始状态永远不变，所以模板随时能拿去发布。
        if (save != null) {
            val noticeAgenda = AgendaBook.today(save.agenda, promptDay).isNotEmpty() &&
                save.agendaNoticedDay != promptDay
            store.updateSaveProgress(
                save.id, newState, day, plans, minuteOfDay,
                gameplayStage = if (stageGp != null) nextStage else null,
                gameplayStageRounds = if (stageGp != null) nextStageRounds else null,
                gameplayStageUserId = if (stageGp != null) nextStageUserId else null,
                agendaNoticedDay = if (noticeAgenda) promptDay else null
            )
        }
        if (stageAdvancedTo != null && stageGp != null && chat.id == activeChatId) {
            val st = stageGp.stages.getOrNull(stageAdvancedTo)
            val stageTitle = st?.title.orEmpty()
            banner = when {
                stageAdvancedTo >= stageGp.stages.size -> "全部 ${stageGp.stages.size} 个阶段已完成"
                stageTitle.isNotBlank() -> "进入第 ${stageAdvancedTo + 1} 阶段 · $stageTitle"
                else -> "进入第 ${stageAdvancedTo + 1} 阶段"
            }
        }

        val now = System.currentTimeMillis()
        val card = StateCard(
            m = newState.m, d = newState.d, de = newState.de, shame = newState.shame,
            dm = delta.m, dd = delta.d, dde = delta.de, dshame = shameDelta,
            reason = delta.reason.ifBlank { Prompt.FALLBACK_REASON },
            scene = newState.scene,
            thought = newState.thought,
            frame = delta.frame.orEmpty(),
            // 趋势图读这份快照。存当轮结束值，不是增量 —— 增量只够解释「这一轮为什么变了」，
            // 画曲线要的是「那时她多少」。
            vars = newState.vars,
            dvars = delta.vars
        )

        val newMessages = mutableListOf<ChatMessage>()
        if (isGroup && group != null) {
            // 未归属的旁白单独成气泡（speaker=null, speakerName="旁白"），绝不塞给某位成员。
            val byName = groupMembers.associateBy { it.name }
            val segs: List<Pair<Character?, String>> = groupSplitResult?.segments
                .orEmpty()
                .map { seg -> seg.speaker?.let { byName[it] } to seg.text.trim() }
                .filter { it.second.isNotBlank() }
                .ifEmpty { listOf(null to replyText) }
            segs.forEachIndexed { idx, (speaker, body) ->
                newMessages += ChatMessage(
                    id = newId("m_"), role = "ai", text = body,
                    speakerId = speaker?.id, speakerName = speaker?.name ?: "旁白",
                    card = if (idx == segs.lastIndex) card else null,
                    ts = now + idx, partial = partial, day = day
                )
            }
        } else {
            newMessages += ChatMessage(
                id = newId("m_"), role = "ai", text = visible,
                speakerId = character?.id, speakerName = character?.name,
                card = card, ts = now, partial = partial, day = day
            )
        }

        val updated = chat.copy(messages = chat.messages + newMessages, updatedAt = now)
        store.upsertChat(updated)

        // 自动朗读：只读「当前正开着的这段对话」的新回复。
        // 后台生成完时用户可能已经切走，突然出声比不读更打扰。
        if (!partial && chat.id == activeChatId && store.ttsConfig.value.auto) {
            // 旁白没有 speakerId，不自动朗读；群聊最后一段是旁白时往前找成员台词
            newMessages.lastOrNull { it.text.isNotBlank() && (!isGroup || it.speakerId != null) }
                ?.let { speakMessage(it) }
        }

        maybeRemember(updated, userText, replyText, newState)
        return true
    }

    /**
     * 多角色模式的一轮：双人、群聊与渐进玩法共用。
     *
     * 每个在场角色各有一份 [SaveSlot.memberStates]，各自解析自己的状态块、
     * 各自更新、各自出一张状态卡（人数越多卡越多；没开口的成员保留原值并标注
     * 「本轮未开口」）。时间、跨日结算、约定与渐进玩法阶段推进仍与单聊同一口径。
     */
    private fun commitGroup(
        chat: ChatSession,
        save: SaveSlot?,
        group: GroupChat,
        voice: GroupVoice,
        userText: String,
        raw: String,
        partial: Boolean
    ): Boolean {
        if (raw.isBlank()) {
            appendSysNote(chat.id, "模型这次一个字都没返回（多半是网关截断或额度问题），点这条重试。")
            return false
        }
        val members = voice.activeMembers.ifEmpty { voice.allMembers }
        if (members.isEmpty()) {
            appendSysNote(chat.id, "群里现在没有可发言的角色。")
            return false
        }
        val names = members.map { it.name }
        val playerName = store.profile.value.name

        // 每段 <turn> 自己的状态块优先；老格式在 <turn> 外整轮写一个共享状态块时，
        // 用 topDelta 兜底，保证升级前的回复与模型偶尔漏写时仍可正常落库。
        val turns = Prompt.splitTurns(raw)
        val firstTurnAt = Regex("""(?i)<turn\b""").find(raw)?.range?.first ?: raw.length
        val topDelta = Prompt.splitState(raw.substring(0, firstTurnAt)).second
        val turnDeltas = mutableMapOf<String, StateDelta>()
        var firstTurnDelta: StateDelta? = null
        turns.forEach { t ->
            val who = members.firstOrNull { it.name == t.name.trim() } ?: return@forEach
            val d = Prompt.splitState(t.raw).second ?: return@forEach
            turnDeltas[who.id] = d
            if (firstTurnDelta == null) firstTurnDelta = d
        }
        val parsedSplit = GroupSplit.parse(raw, names, playerName)
        val split = if (members.size == 1 && parsedSplit.segments.isNotEmpty() &&
            parsedSplit.segments.all { it.speaker == null } && parsedSplit.unknownSpeakers.isEmpty()
        ) {
            parsedSplit.copy(segments = parsedSplit.segments.map { it.copy(speaker = members[0].name) })
        } else parsedSplit
        val segments = split.segments.filter { it.text.isNotBlank() }
        val replyText = segments.joinToString("\n") { it.text.trim() }
        if (replyText.isBlank()) {
            appendSysNote(chat.id, "模型这轮只返回了状态数据，没有正文。把「回复长度」调大再试一次。")
            return false
        }
        val metaDelta = topDelta ?: firstTurnDelta ?: StateDelta()
        val speakerNames = segments.mapNotNull { it.speaker }.toSet()
        val baseStates = members.associate { it.id to (save?.stateOf(it.id) ?: it.state) }
        val deltas = members.associate { c ->
            val d = if (c.name in speakerNames) {
                turnDeltas[c.id] ?: topDelta ?: Prompt.fallbackDelta(userText, baseStates[c.id] ?: c.state)
            } else StateDelta()
            c.id to d
        }
        val newStates = baseStates.toMutableMap()
        members.forEach { c ->
            val before = baseStates[c.id] ?: CharState()
            val d = deltas[c.id] ?: StateDelta()
            newStates[c.id] = Prompt.apply(before, d, c.stats)
        }

        val dayBefore = save?.day ?: 1
        val minuteBefore = StoryClock.minute(save?.minuteOfDay ?: StoryClock.UNKNOWN)
        var plans = save?.plans.orEmpty()
        val rounds = chat.messages.count { it.role == "user" && !it.hidden }
        val last = daySettledAt[chat.id]
        val already = last != null && rounds <= last
        val byUser = DaySkip.hit(userText)
        val crossedByText =
            !already && (byUser || (DaySkip.hit(replyText) && DaySkip.shouldSettle(rounds, last)))
        val promptDay = if (!already && byUser) dayBefore + 1 else dayBefore
        val statedMinute = StoryClock.parseClockMinute(userText)
            ?: StoryClock.parseClockMinute(metaDelta.at.orEmpty())
        val advance = metaDelta.t.takeIf { it > 0 }?.coerceAtMost(StoryClock.MAX_MODEL_STEP_MINUTES)
            ?: StoryClock.parseDuration(userText)
            ?: StoryClock.parseDuration(
                replyText,
                allowDays = false,
                capMinutes = StoryClock.MAX_MODEL_STEP_MINUTES
            )
        var day = dayBefore
        var minuteOfDay = minuteBefore
        if (crossedByText) {
            day = dayBefore + 1
            minuteOfDay = statedMinute ?: StoryClock.DEFAULT_MINUTE
        } else {
            val (d, m) = StoryClock.resolveStated(day, minuteOfDay, statedMinute, advance)
            day = d
            minuteOfDay = m
        }
        val settledClock = StoryClock.forwardOnly(dayBefore, minuteBefore, day, minuteOfDay)
        day = settledClock.first
        minuteOfDay = settledClock.second
        val settleExtra = mutableMapOf<String, Int>()
        if (day > dayBefore && !already) {
            members.forEach { c ->
                val cur = newStates[c.id] ?: CharState()
                val (settledState, change) = DaySkip.settle(cur)
                newStates[c.id] = settledState
                settleExtra[c.id] = change
            }
            daySettledAt[chat.id] = rounds
        }
        // 玩家旁白明确换地方、模型没给新场景时，所有人一起挪过去
        val moveTo = LocationPick.from(userText)
        if (moveTo != null) {
            members.forEach { c ->
                val base = baseStates[c.id] ?: CharState()
                val d = deltas[c.id]
                if (d?.scene.isNullOrBlank() || d.scene == base.scene) {
                    val cur = newStates[c.id] ?: CharState()
                    if (cur.scene != moveTo) newStates[c.id] = cur.copy(scene = moveTo)
                }
            }
        }

        val found = planFrom(metaDelta) ?: PlanBook.extract(userText) ?: PlanBook.extract(replyText)
        if (found != null) {
            plans = PlanBook.add(
                plans,
                Plan(
                    id = newId("plan_"), text = found.what, dueDay = day + found.offset,
                    createdDay = day, createdAt = System.currentTimeMillis()
                )
            )
        }
        val doneWhat = metaDelta.planDone?.takeIf { it.isNotBlank() }
            ?: PlanBook.doneFrom(userText, plans)?.text
        if (doneWhat != null) {
            val (rest, done) = PlanBook.complete(plans, doneWhat)
            if (done.isNotEmpty()) {
                plans = rest
                val nowTs = System.currentTimeMillis()
                done.forEach { p ->
                    store.addMemory(
                        MemoryNode(
                            id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id, saveId = chat.saveId,
                            text = "你们一起把「${p.text}」这件事做完了。",
                            day = day, ts = nowTs
                        )
                    )
                }
            }
        }
        val (afterTick, missed) = PlanBook.tick(plans, day)
        plans = afterTick
        missed.forEach { p ->
            store.addMemory(
                MemoryNode(
                    id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id, saveId = chat.saveId,
                    text = PlanBook.missedMemory(p), day = day, ts = System.currentTimeMillis()
                )
            )
        }
        val strong = PlanBook.strongToday(plans, promptDay)
        if (strong.isNotEmpty()) {
            val ids = strong.map { it.id }.toHashSet()
            plans = plans.map { if (it.id in ids) it.copy(noticedDay = promptDay) else it }
        }

        // 渐进玩法阶段推进（口径同单聊）：按玩家消息 id 去重，不连跳两阶段
        var nextStage = save?.gameplayStage ?: 0
        var nextStageRounds = save?.gameplayStageRounds ?: 0
        var nextStageUserId = save?.gameplayStageUserId ?: ""
        var stageAdvancedTo: Int? = null
        val stageGp = group.gameplay?.takeIf { it.stages.isNotEmpty() }
        val stageDone = metaDelta.stageDone ||
            turns.any { Prompt.splitState(it.raw).second?.stageDone == true }
        if (save != null && stageGp != null && nextStage < stageGp.stages.size) {
            val lastUserId = chat.messages.lastOrNull { it.role == "user" && !it.hidden }?.id.orEmpty()
            if (lastUserId.isNotEmpty() && lastUserId != nextStageUserId) {
                val roundsNow = nextStageRounds + 1
                val next = GameplayFlow.nextStageIndex(
                    stageGp.stages, nextStage, roundsNow, stageDone
                )
                nextStageUserId = lastUserId
                if (next > nextStage) {
                    nextStage = next
                    nextStageRounds = 0
                    stageAdvancedTo = next
                } else {
                    nextStageRounds = roundsNow
                }
            }
        }

        val primary = newStates[members.first().id] ?: CharState()
        if (save != null) {
            // 只把本轮在场的人写回；未解锁成员原有的记录要保留，不能被覆盖掉
            val mergedStates = save.memberStates + newStates
            val noticeAgenda = AgendaBook.today(save.agenda, promptDay).isNotEmpty() &&
                save.agendaNoticedDay != promptDay
            store.updateSaveProgress(
                save.id, primary, day, plans, minuteOfDay,
                memberStates = mergedStates,
                gameplayStage = if (stageGp != null) nextStage else null,
                gameplayStageRounds = if (stageGp != null) nextStageRounds else null,
                gameplayStageUserId = if (stageGp != null) nextStageUserId else null,
                agendaNoticedDay = if (noticeAgenda) promptDay else null
            )
        }
        if (stageAdvancedTo != null && stageGp != null && chat.id == activeChatId) {
            val st = stageGp.stages.getOrNull(stageAdvancedTo)
            val stageTitle = st?.title.orEmpty()
            banner = when {
                stageAdvancedTo >= stageGp.stages.size -> "全部 ${stageGp.stages.size} 个阶段已完成"
                stageTitle.isNotBlank() -> "进入第 ${stageAdvancedTo + 1} 阶段 · $stageTitle"
                else -> "进入第 ${stageAdvancedTo + 1} 阶段"
            }
        }

        val now = System.currentTimeMillis()
        val cardsByMember = members.associate { c ->
            val after = newStates[c.id] ?: baseStates[c.id] ?: CharState()
            val d = deltas[c.id] ?: StateDelta()
            val spoke = c.name in speakerNames
            val card = StateCard(
                m = after.m, d = after.d, de = after.de, shame = after.shame,
                dm = if (spoke) d.m else 0,
                dd = if (spoke) d.d else 0,
                dde = if (spoke) d.de else 0,
                dshame = (if (spoke) d.shame else 0) + (settleExtra[c.id] ?: 0),
                reason = if (!spoke) "本轮未开口" else d.reason.ifBlank { Prompt.FALLBACK_REASON },
                scene = after.scene,
                thought = if (spoke) after.thought else "",
                frame = if (spoke) d.frame.orEmpty() else "",
                vars = after.vars,
                dvars = if (spoke) d.vars else emptyMap(),
                ownerId = c.id,
                ownerName = c.name
            )
            c.id to card
        }
        val rosterCards = members.mapNotNull { cardsByMember[it.id] }
        val byName = members.associateBy { it.name }
        val segs = segments.map { seg -> byName[seg.speaker] to seg.text.trim() }
            .filter { it.second.isNotBlank() }
        val newMessages = mutableListOf<ChatMessage>()
        segs.forEachIndexed { idx, (speaker, body) ->
            val lastMsg = idx == segs.lastIndex
            val ownCard = speaker?.let { cardsByMember[it.id] } ?: rosterCards.firstOrNull()
            newMessages += ChatMessage(
                id = newId("m_"), role = "ai", text = body,
                speakerId = speaker?.id, speakerName = speaker?.name ?: "旁白",
                card = if (lastMsg) ownCard else null,
                cards = if (lastMsg) rosterCards else emptyList(),
                ts = now + idx, partial = partial, day = day
            )
        }
        if (newMessages.isEmpty()) {
            appendSysNote(chat.id, "模型这轮没有可显示的回复，点这条重试。")
            return false
        }
        val updated = chat.copy(messages = chat.messages + newMessages, updatedAt = now)
        store.upsertChat(updated)

        if (!partial && chat.id == activeChatId && store.ttsConfig.value.auto) {
            newMessages.lastOrNull { it.text.isNotBlank() && it.speakerId != null }
                ?.let { speakMessage(it) }
        }
        maybeRemember(updated, userText, replyText, primary)
        return true
    }

    private fun maybeRemember(chat: ChatSession, userText: String, reply: String, state: CharState) {
        val every = store.config.value.memoryRounds.coerceIn(2, 20)
        // 按「玩家说了几句」计数，不按 ai 消息数：群聊一条回复会拆成多条气泡，
        // 用 ai 计数会让记忆间隔忽长忽短。隐藏的轮次不算 —— 它们已经不在上下文里了。
        val rounds = chat.messages.count { it.role == "user" && !it.hidden }
        if (rounds <= 0 || rounds % every != 0) return

        // 这一轮已经抽过记忆就跳过：重试、回溯后重新生成都会再走一遍 commit，
        // 不拦的话记忆里会出现两条一模一样的「第 N 轮」。
        val lastUser = chat.messages.lastOrNull { it.role == "user" && !it.hidden }
        if (lastUser != null && store.data.value.memories.any { lastUser.id in it.sourceIds }) return

        // 旁白里的暗中举动不能进记忆：一旦写进【记忆】，它就成了「你知道的事」，
        // 下一轮再怎么在 prompt 里标「她无从得知」都压不住。
        val perceived = Prompt.perceivedUserText(userText)
        val said = perceived.take(48).ifBlank { "（你没有开口）" }
        val summary = buildString {
            append("第 $rounds 轮：")
            append("你说「$said」；")
            append("她回应「${reply.replace("\n", " ").take(56)}」。")
            append("（[m]${state.m} [d]${state.d} [de]${state.de} [shame]${state.shame}）")
        }
        // 记下来源消息：用户回溯或隐藏这几轮时，要能把这条记忆精确摘掉
        val replyIds = chat.messages.takeLastWhile { it.role == "ai" }.map { it.id }
        store.addMemory(
            MemoryNode(
                id = newId("mem_"), ownerId = chat.ownerId, chatId = chat.id, saveId = chat.saveId,
                text = summary, day = store.save(chat.saveId)?.day ?: 0,
                ts = System.currentTimeMillis(),
                sourceIds = listOfNotNull(lastUser?.id) + replyIds
            )
        )
        maybeSummarize(chat.saveId)
    }

    // ---------------- 记忆摘要 ----------------

    /** 同一份存档同时只跑一个摘要任务，避免连续几轮重复烧 token。 */
    private val summaryJobs = mutableMapOf<String, Job>()

    fun summaryConfig(): SummaryConfig = store.summaryConfig.value

    fun saveSummaryConfig(cfg: SummaryConfig) = store.saveSummaryConfig(cfg)

    /**
     * 攒够 [SummaryConfig.everyMemories] 条新记忆就压一次。
     *
     * 放在独立协程里跑：摘要可能要十几秒，绝不能卡住这一轮回复。
     * 失败静默——summarizedCount 不推进，下一轮会重试，用户无感。
     */
    private fun maybeSummarize(saveId: String?) {
        if (saveId == null) return
        val cfg = store.summaryConfig.value
        if (!cfg.enabled) return
        if (summaryJobs[saveId]?.isActive == true) return
        val save = store.save(saveId) ?: return
        // 钉住的记忆不进摘要：摘要一定会丢细节，而钉住的恰恰是「不能丢」的那几条。
        // 这里摘掉它们，summarizedCount 的下标才和摘要实际吃到的序列对齐。
        val all = store.data.value.memories
            .filter { it.saveId == saveId && !it.pinned }
            .sortedBy { it.ts }
        // 进度逐条落在记忆上（summarized 标记），不再用「压到第几条」的下标：
        // 钉住一条已压过的记忆后，下标会错位，把后面没压过的记忆永久跳掉。
        val summarized = all.count { it.summarized }
        if (!Summary.needsSummary(all.size, summarized, cfg.everyMemories)) return
        // 一次最多折 40 条：积压太多时先折最早的一批，剩下的下一轮补。
        // 全塞进去会把摘要模型的输入撑爆，结果是一条记忆都没记住。
        val pending = all.filterNot { it.summarized }.take(MAX_PENDING)
        if (pending.isEmpty()) return

        summaryJobs[saveId] = viewModelScope.launch {
            runCatching { summarize(saveId, pending, cfg) }
            summaryJobs.remove(saveId)
        }
    }

    private suspend fun summarize(saveId: String, pending: List<MemoryNode>, cfg: SummaryConfig): Boolean {
        val chat = store.config.value
        val targetModel = cfg.modelOr(chat.model)
        val ctx = ModelCatalog.lookup(targetModel).contextTokens ?: 8192
        // 输出最多吃上下文的 60%，剩下的留给旧核心记忆和新记忆。
        // 不这么算的话，8K 模型收到「写 8000 字」的请求会直接失败，
        // 表现是核心记忆永远不更新，而不是写短一点。
        val outTokens = (cfg.maxChars * 1.7f).toInt()
            .coerceAtMost((ctx * 0.60f).toInt())
            .coerceIn(600, MAX_SUMMARY_TOKENS)
        // 复用对话 API 时只换模型名与采样参数：温度压低，摘要要稳不要花
        val api = if (cfg.reuseChatApi || cfg.base.isBlank() || cfg.key.isBlank()) {
            chat.copy(
                model = targetModel,
                temperature = 0.3f,
                maxTokens = outTokens,
                reasoningEffort = "auto"
            )
        } else {
            ApiConfig(
                base = cfg.base,
                key = cfg.key,
                model = targetModel,
                format = chat.format,
                temperature = 0.3f,
                maxTokens = outTokens,
                reasoningEffort = "auto"
            )
        }
        if (api.base.isBlank() || api.key.isBlank() || api.model.isBlank()) return false

        // 旧核心记忆也按输入预算裁一次：8000 字的旧记忆 + 8000 字的新输出，
        // 8K 模型的请求会被直接拒掉。
        val inputChars = ((ctx - outTokens) / 1.5f).toInt()
        val coreRoom = (inputChars - pending.size * 60 - 400).coerceAtLeast(300)
        // 事件簿也塞进输入：不给它看旧的，重写时会把「答应过什么」重新概括一遍，
        // 事件簿就永远停在最早那几条
        val oldSave = store.save(saveId)
        val oldEvents = oldSave?.keyEvents.orEmpty()
        val old = Summary.fit(oldSave?.summary.orEmpty(), coreRoom)
        // 目标字数按模型能力收窄。设置里填 8000 是「最多 8000」，不是「必须写满」。
        val effectiveChars = minOf(cfg.maxChars, (outTokens / 1.7f).toInt())
        val sys = Summary.system(effectiveChars)
        val usr = Summary.user(old, pending, oldEvents)

        suspend fun once(mt: Int): String {
            val sb = StringBuilder()
            // 没有超时的话，一次卡住的请求会永久占住「同一存档只跑一个」的名额
            withTimeoutOrNull(summaryTimeout(effectiveChars)) {
                llm.stream(api.copy(maxTokens = mt), sys, emptyList(), usr) { sb.append(it) }
            }
            return sb.toString()
        }

        // 大 max_tokens 会被部分网关直接 400 拒掉。降到 4096 再试一次：
        // 宁可这次写得短一点，也不要整个重写失败、核心记忆停在旧版本。
        val raw = runCatching { once(outTokens) }.getOrElse {
            if (outTokens > 4096) runCatching { once(4096) }.getOrDefault("") else ""
        }
        val text = Summary.clean(raw, cfg.maxChars)
        if (text.isBlank()) return false
        // 模型把事件节混在正文里输出，这里拆开：正文进 summary，事件进事件簿。
        // 不拆的话，事件节会被核心记忆的 4 节预算当成「多余的文本」裁掉。
        val (body, freshEvents) = Summary.splitEvents(text)
        if (body.isBlank()) return false
        val events = Summary.mergeEvents(
            oldEvents, freshEvents, System.currentTimeMillis(),
            day = store.save(saveId)?.day ?: oldSave?.day ?: 0
        )
        // 压缩期间用户可能点了「清空记忆」：这条摘要已经过期，写回去等于清空失败
        val alive = store.data.value.memories.count { m -> pending.any { it.id == m.id } }
        if (alive == 0) return false
        // 记「哪些记忆已经压过」也按 id 逐条标记，不再用「压到第几条」的下标：
        // 压缩期间可能又新增了记忆，钉住/删除也会改变顺序，下标很容易指错。
        store.updateSaveSummary(saveId, body, 0, events, summarizedIds = pending.map { it.id })
        return true
    }

    private fun worldsOf(character: Character?, group: GroupChat?, save: SaveSlot? = null): List<World> {
        val ids = buildSet {
            character?.worldRefs?.let { addAll(it) }
            group?.memberIds?.forEach { mid ->
                (save?.character(mid) ?: store.character(mid))?.worldRefs?.let { addAll(it) }
            }
        }
        return ids.mapNotNull { store.world(it) }
    }

    /** 拼历史。internal 是为了让测试能直接验「隐藏的消息不进 prompt」。 */
    internal fun buildHistory(
        messages: List<ChatMessage>,
        calendarStart: Int? = null,
        prefixSpeaker: Boolean = false
    ): List<Pair<String, String>> {
        // 先滤掉「对模型不存在」的消息，再取最近 24 条。
        // 顺序不能反：隐藏的消息如果也占窗口名额，用户藏掉几轮之后，
        // 真正在发生的剧情反而会被挤出上下文。
        val out = mutableListOf<Pair<String, String>>()
        var lastDay = -1
        for (m in messages.filterNot { it.image != null || it.hidden }.takeLast(24)) {
            // 旧版本存下来的乱码要在这里洗一遍，否则模型会照着乱码往下写
            var body = TextRepair.fixLines(m.text).trim()
            // 老消息里可能还留着网关的 <<<AT_END>>> / 半截状态 JSON。喂回模型前必须先洗：
            // 历史里带着这些标记，模型就会当成「自己的写法」继续照抄，越演越脏。
            if (m.role != "user") body = Prompt.stripResidue(body).trim()
            // 洗完还是拉丁乱码，说明这一轮丢字节太多、救不回来了。
            // 这种文本喂回去，模型会把它当成「自己上一条写的话」接着往下抄，越滚越脏。
            if (TextRepair.looksBroken(body)) body = "（这一轮回复当时编码损坏，内容已无法读取）"
            if (body.isEmpty() || m.failed) continue
            // 历史里的旁白同样要打标：前面那轮她「不该知道」的事，不能到下一轮又想起来
            // 群聊每条 ai 气泡前面补上说话人：不然模型看到一串没署名的 assistant 消息，
            // 根本分不清上一句是谁说的，下一轮更容易串台。
            val speakerPrefix = if (prefixSpeaker && m.role != "user") {
                m.speakerName?.trim()?.takeIf { it.isNotEmpty() }?.let { "$it：" }.orEmpty()
            } else ""
            val text = if (m.role == "user") Prompt.annotateUser(body) else speakerPrefix + body
            // 跨日处插入日期戳：模型能看出这段对话跨了几天，而不是把 24 条当成同一天。
            // 同一段连续日期只在第一条前标一次；旧消息没有 day（0）就不标，避免干扰老数据。
            var stamped = text
            if (m.day > 0 && m.day != lastDay) {
                lastDay = m.day
                val stamp = StoryCalendar.stamp(m.day, calendarStart)
                if (stamp.isNotBlank()) stamped = "〔$stamp〕\n$text"
            }
            out += (if (m.role == "user") "user" else "assistant") to stamped
        }
        return out
    }

    private fun visiblePart(raw: String): String {
        // 乱码、状态块、网关的 <<<AT_BEG>>> 防断续标记，全在这一处剥。
        // 流式过程中就洗，避免先看到一屏尖括号再突然消失——那种闪烁比慢一点更让人不安。
        // 最后那步压住「还没写完的标记尾巴」：chunk 只到 <<<AT_BE 时先不显示。
        return Prompt.hidePartialTail(TextRepair.fixLines(Prompt.stripResidue(raw)))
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
     * 按指定配置拉一次模型列表，不碰对话模型的缓存。
     *
     * 核心记忆可以单独配地址与密钥，那份列表和对话模型不是一回事；
     * 共用 modelCache 会让设置页两处显示串台，也会把「对话模型有几个」
     * 的统计冲掉。
     */
    fun listModelsFor(cfg: ApiConfig, onDone: (Result<List<ModelOption>>) -> Unit) {
        viewModelScope.launch {
            runCatching { llm.listModels(cfg) }
                .onSuccess { raw ->
                    val list = raw.map { toOption(it) }
                        .distinctBy { it.id }
                        .sortedBy { if (isChatModel(it.id)) 0 else 1 }
                    onDone(Result.success(list))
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

    /** 这次保存要写到哪。 */
    enum class SaveScope {
        /** 只改模板。正在玩的存档保持它开始时的设定，互不干扰。 */
        TEMPLATE_ONLY,
        /** 模板和这个角色的全部存档一起改。 */
        TEMPLATE_AND_SAVES,
        /** 只改存档，模板保持原样 —— 只想改这一局又不想动模板时用。 */
        SAVES_ONLY
    }

    /**
     * 按 [scope] 保存一份角色设定。
     *
     * 存档里的快照是「这一局开始时的设定」，所以改模板默认不该动它；
     * 但用户明确要「一起改」时，就把设定同步进所有存档 —— 进度和对话不动。
     *
     * @return 实际改动了多少份存档
     */
    fun saveCharacterScoped(c: Character, scope: SaveScope): Int {
        if (scope != SaveScope.SAVES_ONLY) store.upsertCharacter(c)
        if (scope == SaveScope.TEMPLATE_ONLY) return 0

        var n = 0
        val now = System.currentTimeMillis()
        store.update { d ->
            d.copy(saves = d.saves.map { s ->
                // 只同步同名的那个角色快照；群聊存档里其他成员不动
                if (s.characters.none { it.id == c.id }) s
                else {
                    n++
                    s.copy(
                        characters = s.characters.map { if (it.id == c.id) c else it },
                        updatedAt = now
                    )
                }
            })
        }
        return n
    }

    /** 把模板的最新设定灌进某一份存档（进度不动）。 */
    fun syncTemplateIntoSave(saveId: String): Boolean {
        val d = store.data.value
        val s = d.saves.find { it.id == saveId } ?: return false
        val fresh = s.characters.map { snap -> d.characters.find { it.id == snap.id } ?: snap }
        store.upsertSave(s.copy(characters = fresh, updatedAt = System.currentTimeMillis()))
        return true
    }

    fun deleteCharacter(id: String) {
        store.deleteCharacter(id)
        if (activeChatId != null && store.chat(activeChatId)?.ownerId == id) activeChatId = null
    }

    fun saveWorld(w: World) = store.upsertWorld(w)
    fun deleteWorld(id: String) = store.deleteWorld(id)
    // ---------- 角色生活：日程与设置 ----------

    fun saveLifeConfig(cfg: LifeConfig) = store.saveLifeConfig(cfg)

    /** 单聊/多人共用的「角色生活主角」：单聊本人，多人取当前在场第一位。 */
    private fun lifeCharacterFor(save: SaveSlot?, character: Character?, group: GroupChat?): Character? {
        if (group == null) return character
        val voice = groupVoice(save, group)
        return voice.activeMembers.firstOrNull() ?: character
    }

    /**
     * 保证存档里有从 [day] 起两周的角色日程。
     * 只在内容变化时写回；未启用日程开关时不动存档（仍保留用户手动加的条目）。
     */
    private fun ensureAgendaForSave(
        save: SaveSlot,
        character: Character?,
        group: GroupChat?,
        day: Int
    ): SaveSlot {
        if (!store.lifeConfig.value.agendaEnabled) return save
        val lifeChar = lifeCharacterFor(save, character, group) ?: return save
        val seed = save.id + ":" + lifeChar.id
        val text = listOf(
            lifeChar.name, lifeChar.tagline, lifeChar.desc, lifeChar.persona,
            lifeChar.scenario, lifeChar.supplement
        ).joinToString("\n")
        val theme = AgendaBook.themeOf(text)
        val ens = AgendaBook.ensure(
            save.agenda, save.agendaFrom, save.agendaThrough,
            seed, theme, day, save.calendarStart,
            save.dateEntries, store.lifeConfig.value.dateBookEnabled
        )
        if (ens.items == save.agenda && ens.from == save.agendaFrom && ens.through == save.agendaThrough) {
            return save
        }
        val next = save.copy(agenda = ens.items, agendaFrom = ens.from, agendaThrough = ens.through)
        store.upsertSave(next)
        return next
    }

    /** 打开剧情日历前调用：还没铺过日程时顺手铺好，日历里立刻能看到。 */
    fun ensureAgenda(chatId: String) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val ownerIsGroup = save.isGroup || store.group(chat.ownerId) != null
        val character = save.character(chat.ownerId) ?: store.character(chat.ownerId)
        val group = save.group ?: if (ownerIsGroup) store.group(chat.ownerId) else null
        ensureAgendaForSave(save, character, group, save.day)
    }

    /** 手动给她加一件事（剧情日历里用）。空文本忽略，最长 40 字。 */
    fun addAgendaItem(chatId: String, day: Int, period: String, text: String) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val t = text.trim().take(40)
        if (t.isEmpty()) return
        val p = period.trim().takeIf { it in AgendaBook.PERIODS } ?: AgendaBook.PERIOD_ALL
        val item = AgendaItem(
            id = newId("agm_"),
            text = t,
            day = day.coerceIn(1, 99999),
            period = p,
            manual = true,
            createdAt = System.currentTimeMillis()
        )
        store.upsertSave(save.copy(agenda = AgendaBook.addManual(save.agenda, item)))
    }

    /** 删掉她的某件日程（自动生成和手动加的都能删）。 */
    fun deleteAgendaItem(chatId: String, itemId: String) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val next = AgendaBook.remove(save.agenda, itemId)
        if (next.size == save.agenda.size) return
        store.upsertSave(save.copy(agenda = next))
    }

    /** 手动加一个日子（生日 / 纪念日 / 节日等）。不合法输入忽略。 */
    fun addDateEntry(
        chatId: String,
        text: String,
        kind: String,
        repeat: String,
        month: Int,
        dayOfMonth: Int,
        epochDay: Int?,
        gameDay: Int
    ) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val entry = DateBook.sanitize(
            id = newId("dte_"),
            text = text,
            kind = kind,
            repeat = repeat,
            month = month,
            dayOfMonth = dayOfMonth,
            epochDay = epochDay,
            gameDay = gameDay,
            createdAt = System.currentTimeMillis()
        ) ?: return
        upsertDateEntries(chatId, save, save.dateEntries + entry)
    }

    /** 删掉一个日子（内置节日与节气不落盘，不能删；可在设置里整体关闭）。 */
    fun deleteDateEntry(chatId: String, entryId: String) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        if (save.dateEntries.none { it.id == entryId }) return
        upsertDateEntries(chatId, save, save.dateEntries.filterNot { it.id == entryId })
    }

    /**
     * 写回日期条目并让今天的自动日程重新铺一遍：
     * 已经生成的生日/节日日程不会因为新增条目自动更新，所以清掉今天起的自动项（保留手动项），
     * 再走一次 [ensureAgenda] 用新条目重算；已经是过去的自动日程保持原样。
     */
    private fun upsertDateEntries(chatId: String, save: SaveSlot, entries: List<DateEntry>) {
        val d = save.day.coerceAtLeast(1)
        val next = save.copy(
            dateEntries = entries,
            agenda = save.agenda.filter { it.manual || it.day < d },
            agendaFrom = 0,
            agendaThrough = 0
        )
        store.upsertSave(next)
        ensureAgenda(chatId)
    }

    fun saveGroup(g: GroupChat) = store.upsertGroup(g)
    fun deleteGroup(id: String) = store.deleteGroup(id)

    fun memoriesFor(ownerId: String, saveId: String? = null): List<MemoryNode> =
        store.data.value.memories
            .filter { if (saveId != null) it.saveId == saveId else it.ownerId == ownerId }
            .sortedBy { it.ts }

    /** 当前角色所在的存档。记忆页要拿核心记忆，而核心记忆挂在存档上。 */
    fun saveForOwner(ownerId: String): SaveSlot? {
        // 只认同一个角色的对话：从角色卡直接进记忆页时，activeChatId 可能还停在别人身上
        val fromChat = activeChatId
            ?.let { store.chat(it) }
            ?.takeIf { it.ownerId == ownerId }
            ?.saveId
        return store.save(fromChat) ?: store.data.value.saves.firstOrNull { it.ownerId == ownerId }
    }

    /** 核心记忆本轮实际会注入多少字。8000 字在 8K 模型上只进得去一千多字。 */
    fun coreInjectedChars(ownerId: String): Int {
        val cfg = store.summaryConfig.value
        if (!cfg.enabled) return 0
        val save = saveForOwner(ownerId) ?: return 0
        // 含事件簿：记忆页显示的是「这一轮到底进去多少字」，漏算事件簿会少报
        return coreTextFor(save).length
    }

    fun deleteMemory(id: String) = store.deleteMemory(id)
    fun clearMemories(ownerId: String) = store.clearMemories(ownerId)

    /** 手动往事件簿加一条。加的时候就是 manual，摘要重写不会冲掉。 */
    fun addKeyEvent(ownerId: String, text: String) {
        val save = saveForOwner(ownerId) ?: return
        store.addKeyEvent(save.id, text)
    }

    fun deleteKeyEvent(ownerId: String, eventId: String) {
        val save = saveForOwner(ownerId) ?: return
        store.deleteKeyEvent(save.id, eventId)
    }

    /** 清空这一局的核心记忆 + 全部对话记忆，让下一轮从头重建。 */
    fun clearMemoryFor(ownerId: String) {
        val save = saveForOwner(ownerId) ?: return
        store.clearMemoryFor(save.id)
    }

    /** 手动改核心记忆正文。改完不推进 summarizedCount，下一轮仍会按增量重写。 */
    fun saveCoreText(ownerId: String, text: String) {
        val save = saveForOwner(ownerId) ?: return
        store.updateCoreText(save.id, text.trim())
    }

    /**
     * 立刻重写一次核心记忆，不等攒够条数。
     *
     * 只吃「还没并进去」的那部分；已经并过的不会重复烧 token。
     * 单次最多 [MAX_PENDING] 条，积压更多就分几次补——比一次塞 80 条把上下文撑爆安全。
     */
    fun rebuildCoreNow(ownerId: String, onDone: (Boolean, String) -> Unit = { _, _ -> }) {
        val save = saveForOwner(ownerId) ?: return onDone(false, "还没开始对话")
        val cfg = store.summaryConfig.value
        if (!cfg.enabled) return onDone(false, "核心记忆已关闭，先在设置里打开")
        val all = store.data.value.memories
            .filter { it.saveId == save.id && !it.pinned }
            .sortedBy { it.ts }
        val pending = all.filterNot { it.summarized }.take(MAX_PENDING)
        if (pending.isEmpty()) return onDone(false, "没有新的对话记忆")

        viewModelScope.launch {
            val ok = runCatching { summarize(save.id, pending, cfg) }.getOrDefault(false)
            onDone(ok, if (ok) "核心记忆已更新" else "重写失败，检查摘要模型配置")
        }
    }

    /** 把一份存档的进度拨回初始档。模板的初始状态本来就没被改过，不用动。 */
    fun resetSaveState(saveId: String) {
        val s = store.save(saveId) ?: return
        store.updateSaveState(saveId, s.state.copy(m = 50, d = 20, de = 10, shame = 40))
    }

    /**
     * 顶栏那一行状态。
     *
     * 自定义数值只带前两个：它在顶栏是「顺带看一眼」的信息，不是主界面。
     * 一行超过四段在 320dp 的机器上必然被裁，宁可少显示也不要显示半个词。
     */
    fun stateSummary(state: CharState, stats: List<StatDef> = emptyList()): String {
        val built = "[m] ${state.m} · [d] ${state.d} · [de] ${state.de} · [shame] ${state.shame}"
        if (stats.isEmpty()) return built
        val extra = stats.take(2).joinToString(" · ") { "${it.name} ${it.valueOf(state.vars)}" }
        return "$extra · $built"
    }

    /**
     * 手动掰一格自定义数值。
     *
     * 平时是模型在改，这里只给「它这轮读错了、我懒得再聊一轮」的场景兜底。
     * 同样受 pace 与 min/max 约束，避免手滑把值点到范围外。
     */
    fun adjustVar(chatId: String, key: String, step: Int) {
        val chat = store.chat(chatId) ?: return
        val save = store.save(chat.saveId) ?: return
        val character = save.character(chat.ownerId) ?: store.character(chat.ownerId) ?: return
        val def = character.stats.find { it.key == key } ?: return
        val cur = def.valueOf(save.state.vars)
        val next = def.clamp(cur + step.coerceIn(-def.pace, def.pace))
        if (next == cur) return
        store.updateSaveProgress(
            save.id,
            save.state.copy(vars = save.state.vars + (key to next)),
            save.day,
            save.plans,
            save.minuteOfDay
        )
    }

    fun moodLabel(v: Int) = StateText.moodLabel(v)

    fun timeLabel(ts: Long): String {
        if (ts <= 0) return ""
        val fmt = SimpleDateFormat("MM.dd HH:mm", Locale.CHINA)
        return fmt.format(Date(ts))
    }

    fun chatsFor(ownerId: String, saveId: String? = null): List<ChatSession> =
        store.data.value.chats
            .filter { if (saveId != null) it.saveId == saveId else it.ownerId == ownerId }
            .sortedByDescending { it.updatedAt }

    private companion object {
        /** 摘要单次最多等这么久。超时就放弃，下一轮会再试。 */
        const val SUMMARY_TIMEOUT = 90_000L

        /** 单次重写最多吃这么多条对话记忆，积压更多就分几次补。 */
        const val MAX_PENDING = 40

        /** 摘要接口的 max_tokens 硬上限。再高多数网关直接 400。 */
        const val MAX_SUMMARY_TOKENS = 16_000

        /**
         * 重写核心记忆的超时。按目标字数算：模型输出速度约 20-40 token/秒，
         * 8000 字要 12000 token，固定 90 秒必然中途掐断，白白浪费一次请求。
         */
        fun summaryTimeout(maxChars: Int): Long =
            (60_000L + maxChars * 40L).coerceIn(90_000L, 420_000L)
    }

    override fun onCleared() {
        tts.shutdown()
        super.onCleared()
    }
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

