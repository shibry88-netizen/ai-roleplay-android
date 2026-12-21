package com.airoleplay.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.BuildConfig
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.Backup
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.data.ModelCatalog
import com.airoleplay.app.data.ModelOption
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.data.ProactiveConfig
import com.airoleplay.app.data.Store
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.domain.ImagePrompt
import com.airoleplay.app.domain.PreDoc
import com.airoleplay.app.domain.Summary
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.ExpandableSection
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.HLine
import com.airoleplay.app.ui.components.JingGroupCard
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.Pill
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onOpenAuth: () -> Unit = {},
    onOpenTheme: () -> Unit = {},
    initialTab: Int = 0,
    /** 管理员新建模板：跳到「单人 / 双人 / 玩法」选项页。 */
    onCreateTemplate: () -> Unit = {}
) {
    // 设置改成「主页 + 子页」：0 主页，1 我的形象，2 对话与生成，
    // 3 云端，4 备份与迁移，5 记忆与上下文，6 出图与画面，7 朗读。
    // 之前是三个 Tab，模型、出图和生成参数混在一页里，找一样东西要翻三屏。
    // initialTab 保留老语义（1=API、2=云端），额外的 5/6 给深链和测试直达用。
    var page by remember {
        mutableStateOf(
            when (initialTab) {
                2 -> 3
                1 -> 2
                5 -> 5
                6 -> 6
                else -> 0
            }
        )
    }
    var cfg by remember { mutableStateOf(vm.store.config.value) }
    var imageCfg by remember { mutableStateOf(vm.store.imageConfig.value) }
    var models by remember { mutableStateOf(vm.modelCache) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var modelsExpanded by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }

    var imageModels by remember { mutableStateOf(vm.imageModelCache) }
    var imageLoading by remember { mutableStateOf(false) }
    var imageError by remember { mutableStateOf<String?>(null) }
    var testingLocal by remember { mutableStateOf(false) }
    var localTestMsg by remember { mutableStateOf<String?>(null) }
    var localModelOpen by remember { mutableStateOf(false) }
    var localModelMsg by remember { mutableStateOf<String?>(null) }
    var localTestOk by remember { mutableStateOf(false) }
    var imagePickerOpen by remember { mutableStateOf(false) }

    var profile by remember { mutableStateOf(vm.profile()) }

    var summaryCfg by remember { mutableStateOf(vm.summaryConfig()) }
    var ttsCfg by remember { mutableStateOf(vm.ttsConfig()) }
    var proactiveCfg by remember { mutableStateOf(vm.proactiveConfig()) }
    var lifeCfg by remember { mutableStateOf(vm.store.lifeConfig.value) }
    // 核心记忆的模型列表：以前只能手敲模型名，网关一换名就写错。现在和对话模型一样能拉。
    var summaryModels by remember { mutableStateOf<List<ModelOption>>(emptyList()) }
    var summaryLoading by remember { mutableStateOf(false) }
    var summaryOpen by remember { mutableStateOf(false) }
    var summaryMsg by remember { mutableStateOf<String?>(null) }
    // 本地出图的翻译模型也走云端，一样给个列表，别让人手敲
    var translateModels by remember { mutableStateOf<List<ModelOption>>(emptyList()) }
    var translateLoading by remember { mutableStateOf(false) }
    var translateOpen by remember { mutableStateOf(false) }
    var translateMsg by remember { mutableStateOf<String?>(null) }
    var preDocName by remember { mutableStateOf(vm.store.preDocName.value) }
    var preDocChars by remember { mutableStateOf(vm.store.preDocText().length) }
    var preDocMsg by remember { mutableStateOf<String?>(null) }

    // 备份与迁移
    var backupWithSecrets by remember { mutableStateOf(false) }
    var backupMsg by remember { mutableStateOf<String?>(null) }
    var backupOk by remember { mutableStateOf(false) }
    // 选完文件先别急着导：覆盖式导入没有回头路，要让用户看一眼里面有什么
    var pendingImport by remember { mutableStateOf<Pair<String, String>?>(null) }

    val context = LocalContext.current

    val backupSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = vm.exportBackup(backupWithSecrets)
        val wrote = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }.getOrNull()
        if (wrote == null) {
            backupOk = false
            backupMsg = "写不进去，换个位置再试"
        } else {
            backupOk = true
            backupMsg = "已导出 ${(text.length / 1024).coerceAtLeast(1)} KB" +
                if (backupWithSecrets) " · 含密钥，别随手转发" else " · 不含密钥，可以放心存"
        }
    }

    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            backupOk = false
            backupMsg = "这个文件读不出来"
            return@rememberLauncherForActivityResult
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "备份.json"
        pendingImport = name to text
    }

    // 只读前 1MB：够放下三万字的文档，又不会被选错的大文件拖死
    val preDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val head = ByteArray(1 shl 20)
        val read = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: -1
        }.getOrDefault(-1)
        if (read <= 0) {
            preDocMsg = "这个文件读不出来"
            return@rememberLauncherForActivityResult
        }
        val text = PreDoc.import(head.copyOf(read), Store.PRE_DOC_MAX)
        if (text.isBlank()) {
            preDocMsg = "这个文件不像纯文本（可能是图片或压缩包）"
            return@rememberLauncherForActivityResult
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "前置文档.txt"
        val wrote = vm.store.savePreDoc(name, text)
        preDocChars = wrote
        preDocName = name
        preDocMsg = if (text.length > wrote) "超出上限，只保留前 $wrote 字" else "已载入 $wrote 字，排在所有 prompt 最前面"
    }

    val notifyPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.say("通知权限没开：主动消息仍会写进对话，但不会弹通知")
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val shown = remember(models, modelQuery) {
        val q = modelQuery.trim()
        if (q.isEmpty()) models else models.filter { it.id.contains(q, ignoreCase = true) }
    }

    fun update(new: ApiConfig) {
        cfg = new
        vm.saveConfig(new)
    }

    fun updateImage(new: ImageConfig) {
        // 换了后端或地址，上一次「连接正常」就不再代表当前配置，先清掉
        if (new.backend != imageCfg.backend || new.localBase != imageCfg.localBase) {
            localTestMsg = null
        }
        imageCfg = new
        vm.saveImageConfig(new)
    }

    fun updateProfile(new: PlayerProfile) {
        profile = new
        vm.saveProfile(new)
    }

    fun updateSummary(new: SummaryConfig) {
        summaryCfg = new
        vm.saveSummaryConfig(new)
    }

    fun pullImageModels(openWhenReady: Boolean = false) {
        imageLoading = true
        imageError = null
        vm.fetchImageModels { result ->
            imageLoading = false
            result.onSuccess { list ->
                imageModels = list
                if (list.isEmpty()) imageError = "上游返回的模型列表是空的"
                else if (openWhenReady) imagePickerOpen = true
            }
            result.onFailure { imageError = it.message ?: "拉取失败" }
        }
    }

    /** 探一下 LocalDream 在不在。本机连接，失败几乎都是「后台被杀了」。 */
    fun testLocal() {
        testingLocal = true
        localTestMsg = null
        vm.testLocalImage(imageCfg) { ok, msg ->
            testingLocal = false
            localTestOk = ok
            localTestMsg = msg
        }
    }

    /** 核心记忆那条链路要用的配置：留空的字段沿用对话模型。 */
    fun summaryApi(): ApiConfig = ApiConfig(
        base = summaryCfg.base.ifBlank { cfg.base },
        key = summaryCfg.key.ifBlank { cfg.key },
        model = summaryCfg.model,
        format = cfg.format
    )

    fun pullSummaryModels() {
        // 复用对话模型时，列表就是对话那份，没必要再请求一次
        if (summaryCfg.reuseChatApi) {
            summaryModels = models
            if (models.isEmpty()) summaryMsg = "先到 API 设置里拉一次对话模型"
            else summaryOpen = true
            return
        }
        summaryLoading = true
        summaryMsg = null
        vm.listModelsFor(summaryApi()) { result ->
            summaryLoading = false
            result.onSuccess { list ->
                summaryModels = list
                if (list.isEmpty()) summaryMsg = "上游返回的模型列表是空的"
                else summaryOpen = true
            }
            result.onFailure { summaryMsg = it.message ?: "拉取失败" }
        }
    }

    /** 翻译模型那份配置：留空的地址/密钥沿用对话模型。 */
    fun translateApi(): ApiConfig = ApiConfig(
        base = imageCfg.localTranslateBase.ifBlank { cfg.base },
        key = imageCfg.localTranslateKey.ifBlank { cfg.key },
        model = imageCfg.localTranslateModel,
        format = cfg.format
    )

    fun pullTranslateModels() {
        translateLoading = true
        translateMsg = null
        vm.listModelsFor(translateApi()) { result ->
            translateLoading = false
            result.onSuccess { list ->
                translateModels = list
                if (list.isEmpty()) translateMsg = "上游返回的模型列表是空的"
                else translateOpen = true
            }
            result.onFailure { translateMsg = it.message ?: "拉取失败" }
        }
    }

    fun go(next: Int) {
        page = next
        scope.launch { listState.scrollToItem(0) }
    }

    // 子页里的返回先回主页。以前在「出图与画面」按返回会直接退出设置，
    // 连着两次就把 App 关了，手势滑起来特别容易误触。
    BackHandler(enabled = page != 0) { go(0) }

    // 进设置就自动拉一次对话模型：模型名又长又容易敲错，能选就别让人手填。
    // 已经有缓存就不重复请求，避免每次进设置都打一次上游。
    LaunchedEffect(Unit) {
        if (models.isEmpty() && cfg.key.isNotBlank()) {
            loading = true
            vm.fetchModels { result ->
                loading = false
                result.onSuccess { models = it }
                result.onFailure { error = it.message ?: "拉取失败" }
            }
        }
    }

    // 进 API 设置页时自动拉生图模型。本地出图走 LocalDream 的 8808，不需要这份列表。
    LaunchedEffect(page) {
        if (page == 6 && imageModels.isEmpty() && !imageLoading &&
            imageCfg.backend != "local" && (imageCfg.key.isNotBlank() || cfg.key.isNotBlank())
        ) {
            pullImageModels()
        }
    }

    // 复用对话模型时，对话模型列表一到位就同步给核心记忆那份，省一次点击
    LaunchedEffect(models, summaryCfg.reuseChatApi) {
        if (summaryCfg.reuseChatApi && summaryModels.isEmpty() && models.isNotEmpty()) {
            summaryModels = models
        }
    }

    // 本地出图 + 翻译单独走一个模型时，进 API 页顺手把翻译模型列表拉好
    LaunchedEffect(page) {
        if (page == 6 && imageCfg.backend == "local" && !imageCfg.localTranslateReuse &&
            translateModels.isEmpty() && !translateLoading &&
            (imageCfg.localTranslateKey.isNotBlank() || cfg.key.isNotBlank())
        ) {
            pullTranslateModels()
        }
    }

    // 核心记忆单独填了地址/密钥时，进主页就把它那份模型列表也拉好
    LaunchedEffect(page, summaryCfg.enabled, summaryCfg.reuseChatApi, summaryCfg.base, summaryCfg.key) {
        if (page == 5 && summaryCfg.enabled && !summaryCfg.reuseChatApi &&
            summaryModels.isEmpty() && !summaryLoading &&
            (summaryCfg.key.isNotBlank() || cfg.key.isNotBlank())
        ) {
            summaryLoading = true
            vm.listModelsFor(summaryApi()) { result ->
                summaryLoading = false
                result.onSuccess { summaryModels = it }
                result.onFailure { summaryMsg = it.message }
            }
        }
    }

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            item {
                if (page == 0) {
                    Text("设置", style = TextStyle(fontFamily = Display, fontSize = 38.sp, color = Ink.Text))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "模型、记忆、外观与数据",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                    )
                    Spacer(Modifier.height(20.dp))
                    // 账号放在最上面：登录入口不该藏起来
                    GlassCard(
                        Modifier.fillMaxWidth(),
                        color = if (vm.cloud.loggedIn) Ink.SurfaceHi else Ink.Surface,
                        corner = Ink.radiusCard.coerceAtMost(20),
                        borderColor = if (vm.cloud.loggedIn) Ink.Gold.copy(alpha = 0.48f) else Ink.Line,
                        onClick = {
                            if (vm.cloud.loggedIn) go(3) else onOpenAuth()
                        }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 15.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (vm.cloud.loggedIn) Ink.Gold.copy(alpha = 0.16f) else Ink.SurfaceHi
                                    )
                                    .border(
                                        1.dp,
                                        if (vm.cloud.loggedIn) Ink.Gold.copy(alpha = 0.45f) else Ink.Line,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (vm.cloud.loggedIn) "☁" else "◎",
                                    style = TextStyle(fontSize = 16.sp, color = if (vm.cloud.loggedIn) Ink.Gold else Ink.TextDim)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (vm.cloud.loggedIn) (vm.cloud.me?.email ?: "已登录") else "登录 / 注册",
                                        style = TextStyle(fontFamily = Body, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink.Text),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (vm.cloud.loggedIn) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(Ink.Sage))
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (vm.cloud.loggedIn) "云端已连接 · 点这里看额度和同步" else "登录后角色与对话换设备不丢",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (vm.cloud.loggedIn) Ink.SurfaceMax else Ink.Gold.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    if (vm.cloud.loggedIn) "›" else "去登录 ›",
                                    style = TextStyle(
                                        fontFamily = Body,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (vm.cloud.loggedIn) Ink.TextDim else Ink.Gold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    JingGroupCard("模型与角色", "对话内核、人设与长期记忆") {
                        SettingsGroupRow(
                            "对话与生成",
                            "API 地址与密钥 · 模型 · 温度、回复长度、记忆间隔",
                            glyph = "✦",
                            onClick = { go(2) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "我的形象",
                            if (profile.isBlank) "她怎么叫你、你长什么样、什么性子"
                            else "${profile.name.ifBlank { "已填写" }} · 每轮对话都会带上",
                            glyph = "◎",
                            onClick = { go(1) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "记忆与上下文",
                            if (summaryCfg.enabled) "前置文档 · 核心记忆每 ${summaryCfg.everyMemories} 条折叠一次 · 状态引擎"
                            else "前置文档 · 核心记忆（未启用）· 状态引擎",
                            glyph = "◈",
                            onClick = { go(5) }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    JingGroupCard("体验与画面", "生图、主题视觉与语音朗读") {
                        SettingsGroupRow(
                            "出图与画面",
                            if (imageCfg.backend == "local") "本地 LocalDream · ${imageCfg.localSize}px · ${imageCfg.localSteps} 步"
                            else "云端接口 · ${imageCfg.model.ifBlank { "还没选模型" }} · 画面风格与提示词顺序",
                            glyph = "◩",
                            onClick = { go(6) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "外观",
                            "当前：${com.airoleplay.app.ui.theme.Ink.current().style.label} · " +
                                com.airoleplay.app.ui.theme.Ink.current().name + " · 五种风格可切换",
                            glyph = "◐",
                            onClick = { onOpenTheme() }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "朗读",
                            if (ttsCfg.auto) "自动朗读新回复 · 语速 ${ttsCfg.rate}×"
                            else "用系统中文语音读她的回复 · 自动朗读已关",
                            glyph = "♪",
                            onClick = { go(7) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "主动消息",
                            if (proactiveCfg.enabled) "每 ${proactiveCfg.everyHours} 小时没聊主动来一条 · 每日最多 ${proactiveCfg.dailyCap} 条"
                            else "默认关闭 · 隔一阵没聊时她主动发消息并通知",
                            glyph = "✉",
                            onClick = { go(8) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "角色生活",
                            if (lifeCfg.incidentsEnabled || lifeCfg.agendaEnabled) {
                                listOfNotNull(
                                    "突发事件".takeIf { lifeCfg.incidentsEnabled },
                                    "她自己的日程".takeIf { lifeCfg.agendaEnabled }
                                ).joinToString(" · ") + " · 按亲密程度与剧情日期运转"
                            } else "已关闭 · 她只在和你说话时出现",
                            glyph = "◷",
                            onClick = { go(9) }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    JingGroupCard("数据与同步", "本地备份与云端账号") {
                        SettingsGroupRow(
                            "备份与迁移",
                            "把角色、存档、对话、记忆打成一个文件 · 换手机时导回来",
                            glyph = "⇩",
                            onClick = { go(4) }
                        )
                        HLine(Modifier.padding(horizontal = 14.dp))
                        SettingsGroupRow(
                            "云端",
                            if (vm.cloud.loggedIn) "额度、同步与账号" else "登录后可用：跨设备同步角色与对话",
                            glyph = "☁",
                            onClick = { if (vm.cloud.loggedIn) go(3) else onOpenAuth() }
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                } else {
                    BackHeader(
                        title = when (page) {
                            1 -> "我的形象"
                            2 -> "对话与生成"
                            4 -> "备份与迁移"
                            5 -> "记忆与上下文"
                            6 -> "出图与画面"
                            7 -> "朗读"
                            8 -> "主动消息"
                            else -> "云端"
                        },
                        desc = when (page) {
                            1 -> "每轮对话都会带上，她按这个认识你"
                            2 -> "模型、密钥与生成参数"
                            4 -> "导出成一个文件，随时导回来"
                            5 -> "前置文档、核心记忆与状态引擎"
                            6 -> "生图模型、提示词顺序与出图入口"
                            7 -> "系统语音、自动朗读与语速"
                            8 -> "隔一阵没聊时，由她主动来找你"
                            else -> "额度、同步与账号"
                        },
                        onBack = { go(0) }
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }

            if (page == 3) {
                item {
                    CloudPanel(vm = vm, onLogin = onOpenAuth, onCreateTemplate = onCreateTemplate)
                }
            }

            if (page == 4) {
                item {
                    SectionTitle("导出", "一个文件装下这台手机上的全部数据")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "包含：角色、世界书、存档、对话、记忆（含钉住的）、设置、前置文档、技能和头像。\n" +
                                    "不包含：生成的画面 —— 几十张图塞进一个文件就不再是「随手能存」的东西了，" +
                                    "画面消息会留下一行文字说明。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 19.sp)
                            )
                            Spacer(Modifier.height(14.dp))
                            ToggleRow(
                                "连 API 密钥一起导出",
                                "默认不带。备份文件常被丢进网盘或聊天窗口，带上密钥等于替自己泄漏",
                                backupWithSecrets
                            ) { backupWithSecrets = it }
                            Spacer(Modifier.height(14.dp))
                            PrimaryButton("导出备份") {
                                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA)
                                    .format(java.util.Date())
                                backupSaver.launch("jing-backup-$stamp.json")
                            }
                            Spacer(Modifier.height(22.dp))
                            Text("恢复", style = TextStyle(fontFamily = Display, fontSize = 15.sp, color = Ink.Text))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "备份里的内容会覆盖这台手机上的全部数据，撤不回来。" +
                                    "备份不含密钥时，本机现有的密钥会保留，不用重填。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                            )
                            Spacer(Modifier.height(12.dp))
                            GhostButton("从备份恢复") {
                                backupPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                            if (backupMsg != null) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    backupMsg.orEmpty(),
                                    style = TextStyle(
                                        fontFamily = Body,
                                        fontSize = 11.5.sp,
                                        color = if (backupOk) Ink.Gold else Ink.Rose,
                                        lineHeight = 18.sp
                                    )
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 1) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            JingField(
                                "她怎么称呼你",
                                profile.name,
                                { updateProfile(profile.copy(name = it)) },
                                placeholder = "留空就让她自己决定",
                                singleLine = true
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "外貌",
                                profile.appearance,
                                { updateProfile(profile.copy(appearance = it)) },
                                placeholder = "黑发，细框眼镜，常穿深色卫衣",
                                minHeight = 76
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "性格与身份",
                                profile.persona,
                                { updateProfile(profile.copy(persona = it)) },
                                placeholder = "慢热，说话简短，不太会拒绝别人",
                                minHeight = 76
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "补充",
                                profile.note,
                                { updateProfile(profile.copy(note = it)) },
                                placeholder = "其他想让她知道的事，例如「我刚下夜班」",
                                minHeight = 76
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "全空则不注入 prompt。写了的她会当真：没写明的部分她不会替你编造。\n" +
                                    "画像只存在这台手机上，不会随角色模板上传到云端。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 5) {
                item {
                    SectionTitle("前置文档", "排在所有 prompt 最前面，每轮都带上")
                    Spacer(Modifier.height(12.dp))
                    // 说明、文件名、上传、删除，平时只用看一行摘要；要用再展开
                    ExpandableSection(
                        title = "设定与规则",
                        subtitle = if (preDocName.isBlank()) {
                            "还没有文档 · 可放设定、规则或口吻说明"
                        } else {
                            "$preDocName · $preDocChars 字 · 每轮都会带上"
                        }
                    ) {
                        Text(
                            if (preDocName.isBlank()) {
                                "可以放一份设定、规则或口吻说明，它会压在角色设定之前，冲突时优先按它来。"
                            } else {
                                "它会压在角色设定之前，冲突时优先按它来。"
                            },
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 18.sp)
                        )
                        if (preDocName.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                                    .clickable {
                                        vm.store.deletePreDoc()
                                        preDocName = ""
                                        preDocChars = 0
                                        preDocMsg = "已删除"
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text("删除", style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Rose))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Ink.SurfaceHi)
                                    .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                    .clickable { preDocPicker.launch(arrayOf("*/*")) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    if (preDocName.isBlank()) "选择文件" else "重新上传",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "txt / md，最多 ${Store.PRE_DOC_MAX / 10000} 万字",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                            )
                        }
                        preDocMsg?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                it,
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.GoldDeep, lineHeight = 16.sp)
                            )
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 2) {
                item {
                    SectionTitle("对话模型", "密钥只存在这台手机的应用私有目录")
                    Spacer(Modifier.height(12.dp))
                }

                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill("OpenAI 格式", cfg.format == "openai", { update(cfg.copy(format = "openai")) })
                                Pill("Claude 格式", cfg.format == "claude", { update(cfg.copy(format = "claude")) })
                            }
                            Spacer(Modifier.height(16.dp))
                            JingField(
                                "API 地址",
                                cfg.base,
                                { update(cfg.copy(base = it)) },
                                placeholder = if (cfg.format == "claude") "https://api.anthropic.com" else "https://api.openai.com/v1",
                                singleLine = true,
                                keyboardType = KeyboardType.Uri
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "API Key",
                                cfg.key,
                                { update(cfg.copy(key = it.trim())) },
                                placeholder = "sk-...",
                                singleLine = true,
                                keyboardType = KeyboardType.Password
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "模型",
                                cfg.model,
                                { update(cfg.copy(model = it.trim())) },
                                placeholder = "gpt-4o-mini / claude-sonnet-4-5",
                                singleLine = true
                            )
                            Spacer(Modifier.height(10.dp))
                            ModelProbe(vm.modelMetaFor(cfg.model))
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (loading) Ink.SurfaceMax else Ink.SurfaceHi)
                                        .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                        .clickable(enabled = !loading) {
                                            loading = true
                                            error = null
                                            vm.fetchModels { result ->
                                                loading = false
                                                result.onSuccess {
                                                    models = it
                                                    modelQuery = ""
                                                    modelsExpanded = true
                                                }
                                                result.onFailure { error = it.message ?: "拉取失败" }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        if (loading) "拉取中…" else "拉取可用模型",
                                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (vm.modelProbeStat.isNotBlank()) vm.modelProbeStat else "读取接口的能力字段",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            error?.let {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    it,
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose, lineHeight = 17.sp)
                                )
                            }
                            if (models.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { modelsExpanded = !modelsExpanded }
                                        .padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "模型库",
                                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        "${models.size}",
                                        style = TextStyle(fontFamily = Display, fontSize = 14.sp, color = Ink.Gold)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        "个",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        if (modelsExpanded) "收起" else "展开全部",
                                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Chevron(up = modelsExpanded)
                                }
                            }
                        }
                    }
                }

                if (modelsExpanded && models.isNotEmpty()) {
                    item(key = "model-search") {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink.SurfaceHi)
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "／",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.width(9.dp))
                                Box(Modifier.weight(1f)) {
                                    if (modelQuery.isEmpty()) {
                                        Text(
                                            "搜索模型名，如 claude / 4o / deepseek",
                                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint)
                                        )
                                    }
                                    BasicTextField(
                                        value = modelQuery,
                                        onValueChange = { modelQuery = it },
                                        textStyle = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text),
                                        cursorBrush = SolidColor(Ink.Gold),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (modelQuery.isNotEmpty()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "清除",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { modelQuery = "" }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (modelQuery.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "匹配 ${shown.size} / ${models.size}",
                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "长度来自接口字段或公开模型库；带 ≈ 的是按名字推测，仅供参考",
                            style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint, lineHeight = 14.sp)
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    if (shown.isEmpty()) {
                        item(key = "model-empty") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Ink.Surface)
                                    .padding(vertical = 22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "没有匹配的模型，换个关键词或直接手填",
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(shown, key = { _, m -> m.id }) { index, m ->
                            ModelRow(
                                model = m,
                                selected = m.id == cfg.model,
                                first = index == 0,
                                last = index == shown.lastIndex,
                                onClick = {
                                    update(cfg.copy(model = m.id))
                                    modelsExpanded = false
                                    modelQuery = ""
                                    scope.launch { listState.scrollToItem(1) }
                                }
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(26.dp)) }

                item {
                    SectionTitle("生成", "留白越多，她越自由")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("温度", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
                                    Text(
                                        "越高越发散，角色扮演建议 0.7 – 1.0",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                    )
                                }
                                Text(
                                    String.format("%.2f", cfg.temperature),
                                    style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Gold)
                                )
                            }
                            Slider(
                                value = cfg.temperature,
                                onValueChange = { update(cfg.copy(temperature = (it * 100).toInt() / 100f)) },
                                valueRange = 0f..1.5f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Ink.Gold,
                                    activeTrackColor = Ink.Gold,
                                    inactiveTrackColor = Ink.SurfaceMax
                                )
                            )
                            Spacer(Modifier.height(10.dp))
                            EffortSelector(cfg, vm.modelMetaFor(cfg.model)) { update(cfg.copy(reasoningEffort = it)) }
                            Spacer(Modifier.height(14.dp))
                            StepperRow(
                                "单次回复上限",
                                "${cfg.maxTokens} tokens",
                                onMinus = { update(cfg.copy(maxTokens = (cfg.maxTokens - 100).coerceIn(300, 2400))) },
                                onPlus = { update(cfg.copy(maxTokens = (cfg.maxTokens + 100).coerceIn(300, 2400))) }
                            )
                            Spacer(Modifier.height(14.dp))
                            StepperRow(
                                "对话记忆间隔",
                                "每 ${cfg.memoryRounds} 轮一条",
                                onMinus = { update(cfg.copy(memoryRounds = (cfg.memoryRounds - 1).coerceIn(2, 20))) },
                                onPlus = { update(cfg.copy(memoryRounds = (cfg.memoryRounds + 1).coerceIn(2, 20))) }
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "每隔这么多轮，把这一段对话压成一条对话记忆。它是碎片，会被淘汰、按相关度召回；攒够几条再折叠成核心记忆。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 5) {
                item {
                    SectionTitle("核心记忆", "聊得再久也不忘主线")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            ToggleRow(
                                "启用核心记忆",
                                "把多条对话记忆折叠成一条主线，永不淘汰；关掉就只靠对话记忆",
                                summaryCfg.enabled
                            ) { updateSummary(summaryCfg.copy(enabled = it)) }
                            if (summaryCfg.enabled) {
                                Spacer(Modifier.height(14.dp))
                                ToggleRow(
                                    "复用对话模型",
                                    "关掉可单独填一个小模型：省钱，也不占用对话模型的额度",
                                    summaryCfg.reuseChatApi
                                ) { updateSummary(summaryCfg.copy(reuseChatApi = it)) }
                                if (!summaryCfg.reuseChatApi) {
                                    Spacer(Modifier.height(12.dp))
                                    JingField(
                                        "API 地址",
                                        summaryCfg.base,
                                        { updateSummary(summaryCfg.copy(base = it)) },
                                        placeholder = "留空沿用对话地址",
                                        singleLine = true,
                                        keyboardType = KeyboardType.Uri
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    JingField(
                                        "API Key",
                                        summaryCfg.key,
                                        { updateSummary(summaryCfg.copy(key = it.trim())) },
                                        placeholder = "留空沿用对话密钥",
                                        singleLine = true,
                                        keyboardType = KeyboardType.Password
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                JingField(
                                    "重写模型",
                                    summaryCfg.model,
                                    { updateSummary(summaryCfg.copy(model = it.trim())) },
                                    placeholder = "留空就用对话模型",
                                    singleLine = true
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (summaryLoading) Ink.SurfaceMax else Ink.SurfaceHi)
                                            .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                            .clickable(enabled = !summaryLoading) { pullSummaryModels() }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            if (summaryLoading) "拉取中…" else "拉取可用模型",
                                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        summaryMsg ?: if (summaryModels.isEmpty()) "从上游读取，不用手敲模型名"
                                        else "已拉到 ${summaryModels.size} 个，点左边挑一个",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                StepperRow(
                                    "重写间隔",
                                    "每 ${summaryCfg.everyMemories} 条对话记忆",
                                    onMinus = { updateSummary(summaryCfg.copy(everyMemories = (summaryCfg.everyMemories - 1).coerceIn(2, 30))) },
                                    onPlus = { updateSummary(summaryCfg.copy(everyMemories = (summaryCfg.everyMemories + 1).coerceIn(2, 30))) }
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "攒够这么多条新的对话记忆，就在后台把「旧核心记忆 + 新记忆」整体重写成一条。已经并进去的不重复压，不会卡住回复。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                                )
                                Spacer(Modifier.height(14.dp))
                                StepperRow(
                                    "核心记忆长度",
                                    "${summaryCfg.maxChars} 字 · ≈${(summaryCfg.maxChars * 1.5f).toInt() / 1000}K token",
                                    onMinus = { updateSummary(summaryCfg.copy(maxChars = (summaryCfg.maxChars - 500).coerceIn(500, Summary.MAX_CHARS_LIMIT))) },
                                    onPlus = { updateSummary(summaryCfg.copy(maxChars = (summaryCfg.maxChars + 500).coerceIn(500, Summary.MAX_CHARS_LIMIT))) }
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "只有一条，每轮整段注入。超过模型上下文三成会按节裁剪，优先丢最早的事；模型写不了这么长时，会自动降到它能写的长度。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                                )
                                Spacer(Modifier.height(10.dp))
                                ToggleRow(
                                    "按上下文自动裁剪",
                                    "关掉就按上面的字数原样注入；上下文小的模型会直接报错",
                                    summaryCfg.autoFit
                                ) { updateSummary(summaryCfg.copy(autoFit = it)) }
                            }
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }

                item {
                    SectionTitle("状态引擎", "她为什么会变")
                    Spacer(Modifier.height(12.dp))
                    // 这段是在讲原理，不是要调的东西，收起来
                    ExpandableSection(
                        title = "状态是怎么算的",
                        subtitle = "每次回复先输出一个状态块 · 四项增量"
                    ) {
                        Text(
                            "每次回复，模型先输出一个状态块：",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Ink.Bg)
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                "<state>{\"m\":4,\"d\":3,\"de\":1,\"shame\":1,\"reason\":\"你表达了关心\"}</state>",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.GoldDeep, lineHeight = 17.sp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "[m] 心情 · [d] 依赖度 · [de] 开发度 · [shame] 羞耻度。四项是本轮增量（-8 ~ 8），应用后写回角色；下一轮 prompt 会带上新值，并要求表演匹配。模型没给状态块时，用语义规则兜底。",
                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                        )
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 6) {
                item {
                    SectionTitle("接口与模型", "用她的外貌和当下这段剧情出画面")
                    Spacer(Modifier.height(12.dp))
                }

                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            // 后端二选一放最上面：它决定下面哪些字段还有意义。
                            // 放中间的话，用户会先填完一堆云端参数才发现能用本地。
                            Text("出图方式", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                            Spacer(Modifier.height(7.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniChip("云端接口", imageCfg.backend != "local") {
                                    updateImage(imageCfg.copy(backend = "cloud"))
                                }
                                MiniChip("本地 LocalDream", imageCfg.backend == "local") {
                                    updateImage(imageCfg.copy(backend = "local"))
                                }
                            }
                            Spacer(Modifier.height(16.dp))

                            if (imageCfg.backend == "local") {
                                JingField(
                                    "本地服务地址",
                                    imageCfg.localBase,
                                    { updateImage(imageCfg.copy(localBase = it.trim())) },
                                    placeholder = "http://127.0.0.1:8081",
                                    singleLine = true,
                                    keyboardType = KeyboardType.Uri,
                                    hint = "LocalDream 的生成端口，不是控制端口 8808"
                                )
                                Spacer(Modifier.height(14.dp))
                                StepperRow(
                                    "采样步数",
                                    "${imageCfg.localSteps} 步",
                                    onMinus = { updateImage(imageCfg.copy(localSteps = (imageCfg.localSteps - 2).coerceIn(4, 30))) },
                                    onPlus = { updateImage(imageCfg.copy(localSteps = (imageCfg.localSteps + 2).coerceIn(4, 30))) }
                                )
                                Spacer(Modifier.height(10.dp))
                                StepperRow(
                                    "出图尺寸",
                                    "${imageCfg.localSize}px",
                                    onMinus = { updateImage(imageCfg.copy(localSize = (imageCfg.localSize - 256).coerceIn(256, 1280))) },
                                    onPlus = { updateImage(imageCfg.copy(localSize = (imageCfg.localSize + 256).coerceIn(256, 1280))) }
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "SD1.5 建议 512；DiT 模型（Klein / Qwen / Z-Image）可以用它自带的尺寸，调小一档会明显更快。尺寸和步数都是「每张图都从零算」，觉得等太久就先降尺寸。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (testingLocal) Ink.SurfaceMax else Ink.SurfaceHi)
                                            .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                            .clickable(enabled = !testingLocal) { testLocal() }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            if (testingLocal) "测试中…" else "测试连接",
                                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "出图前先在 LocalDream 加载模型，再按 Home 回桌面切过来——按返回键会把它关掉。",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                localTestMsg?.let {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        it,
                                        style = TextStyle(
                                            fontFamily = Body,
                                            fontSize = 11.sp,
                                            color = if (localTestOk) Ink.Gold else Ink.Rose,
                                            lineHeight = 17.sp
                                        )
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                JingField(
                                    "控制端口",
                                    imageCfg.localCtl,
                                    { updateImage(imageCfg.copy(localCtl = it.trim())) },
                                    placeholder = "http://127.0.0.1:8808",
                                    singleLine = true,
                                    keyboardType = KeyboardType.Uri,
                                    hint = "设备互联的 8808：列模型、切模型、查状态；生成端口仍是上面的 8081"
                                )

                                Spacer(Modifier.height(16.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("本地模型", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        if (localModelOpen) "收起" else "更换",
                                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold),
                                        modifier = Modifier
                                            .clickable {
                                                localModelOpen = !localModelOpen
                                                if (localModelOpen && vm.localModels.isEmpty()) {
                                                    vm.loadLocalModels(imageCfg) { _, msg -> localModelMsg = msg }
                                                }
                                            }
                                            .padding(6.dp)
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (imageCfg.localModel.isBlank()) "跟随 LocalDream 当前加载的模型"
                                    else "${imageCfg.localModelName.ifBlank { imageCfg.localModel }} · ${imageCfg.localSize}px",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                )
                                if (localModelOpen) {
                                    Spacer(Modifier.height(8.dp))
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Ink.SurfaceHi)
                                            .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                                            .clickable(enabled = !vm.localModelsLoading) {
                                                vm.loadLocalModels(imageCfg) { _, msg -> localModelMsg = msg }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            if (vm.localModelsLoading) "读取中…" else "读取本机模型",
                                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                                        )
                                    }
                                    vm.localModels.forEach { m ->
                                        val on = m.id == imageCfg.localModel
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (on) Ink.SurfaceMax else Color.Transparent)
                                                .clickable {
                                                    localModelMsg = "正在加载 ${m.name}…"
                                                    vm.pickLocalModel(imageCfg, m) { _, msg ->
                                                        localModelMsg = msg
                                                        // pickLocalModel 是异步保存的，这里把 store 里的新配置
                                                        // 同步回本地副本。否则列表标记不变（看起来「切换不了」），
                                                        // 下一次改任何设置还会用旧值把它覆盖回去。
                                                        imageCfg = vm.store.imageConfig.value
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    m.name,
                                                    style = TextStyle(
                                                        fontFamily = Body, fontSize = 12.5.sp,
                                                        color = if (on) Ink.Gold else Ink.Text
                                                    ),
                                                    maxLines = 1
                                                )
                                                Text(
                                                    "${kindLabel(m.kind)} · ${m.generationSize}px",
                                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                                )
                                            }
                                            if (on) {
                                                Text("使用中", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                                            }
                                        }
                                    }
                                }
                                localModelMsg?.let {
                                    Spacer(Modifier.height(8.dp))
                                    Text(it, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp))
                                }

                                Spacer(Modifier.height(16.dp))
                                Text("提示词形态", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                Spacer(Modifier.height(7.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiniChip("自动", imageCfg.localPrompt == "auto") {
                                        updateImage(imageCfg.copy(localPrompt = "auto"))
                                    }
                                    MiniChip("标签", imageCfg.localPrompt == "tags") {
                                        updateImage(imageCfg.copy(localPrompt = "tags"))
                                    }
                                    MiniChip("长段落", imageCfg.localPrompt == "prose") {
                                        updateImage(imageCfg.copy(localPrompt = "prose"))
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "自动：FLUX.2 Klein / Qwen-Image 2.1 / Z-Image 写完整段落（不受 77 token 限制），SD1.5 / SDXL / Anima 仍用 tag。两条链路都是纯英文，中文动作先经翻译模型转 tag。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                                )

                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "翻译模型（所有本地模型出图前都会先翻译）",
                                    style = TextStyle(fontFamily = Display, fontSize = 12.sp, color = Ink.TextDim)
                                )
                                Spacer(Modifier.height(8.dp))
                                ToggleRow(
                                    label = "复用对话模型",
                                    desc = if (imageCfg.localTranslateReuse) {
                                        "用聊天这套地址与密钥，不用再填"
                                    } else {
                                        "翻译单独走一个更便宜、更快的模型"
                                    },
                                    checked = imageCfg.localTranslateReuse
                                ) { updateImage(imageCfg.copy(localTranslateReuse = it)) }
                                if (!imageCfg.localTranslateReuse) {
                                    Spacer(Modifier.height(10.dp))
                                    JingField(
                                        "翻译模型",
                                        imageCfg.localTranslateModel,
                                        { updateImage(imageCfg.copy(localTranslateModel = it.trim())) },
                                        placeholder = "gpt-4o-mini",
                                        singleLine = true,
                                        hint = "留空则沿用对话模型"
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (translateLoading) Ink.SurfaceMax else Ink.SurfaceHi)
                                                .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                                .clickable(enabled = !translateLoading) { pullTranslateModels() }
                                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                        ) {
                                            Text(
                                                if (translateLoading) "拉取中…" else "拉取可用模型",
                                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            translateMsg ?: if (translateModels.isEmpty()) "从上游读取，不用手敲"
                                            else "已拉到 ${translateModels.size} 个，点左边挑一个",
                                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    JingField(
                                        "翻译地址",
                                        imageCfg.localTranslateBase,
                                        { updateImage(imageCfg.copy(localTranslateBase = it.trim())) },
                                        placeholder = "留空沿用对话模型",
                                        singleLine = true,
                                        keyboardType = KeyboardType.Uri
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    JingField(
                                        "翻译密钥",
                                        imageCfg.localTranslateKey,
                                        { updateImage(imageCfg.copy(localTranslateKey = it.trim())) },
                                        placeholder = "留空沿用对话模型",
                                        singleLine = true
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "取对话框最后一条消息，把动作、神态、姿势和这一身穿着翻成英文 tag；外貌与场景仍用本地词典，保证每张图是同一个人。翻译失败会自动回退到英文兜底，不会卡住出图。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                                )
                            } else {
                                ToggleRow(
                                    label = "沿用对话模型的地址与密钥",
                                    desc = if (imageCfg.reuseChatApi) "同一个网关同时提供对话与出图，最省事" else "分别填：常见于对话走官方、出图走中转",
                                    checked = imageCfg.reuseChatApi
                                ) { updateImage(imageCfg.copy(reuseChatApi = it)) }

                                if (!imageCfg.reuseChatApi) {
                                    Spacer(Modifier.height(16.dp))
                                    JingField(
                                        "生图 API 地址",
                                        imageCfg.base,
                                        { updateImage(imageCfg.copy(base = it)) },
                                        placeholder = "https://api.openai.com/v1",
                                        singleLine = true,
                                        keyboardType = KeyboardType.Uri
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    JingField(
                                        "生图 API Key",
                                        imageCfg.key,
                                        { updateImage(imageCfg.copy(key = it.trim())) },
                                        placeholder = "留空则沿用对话模型的密钥",
                                        singleLine = true,
                                        keyboardType = KeyboardType.Password
                                    )
                                }

                                Spacer(Modifier.height(16.dp))
                                JingField(
                                    "生图模型",
                                    imageCfg.model,
                                    { updateImage(imageCfg.copy(model = it.trim())) },
                                    placeholder = "gpt-image-1 / dall-e-3 / flux-1.1-pro",
                                    singleLine = true
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (imageLoading) Ink.SurfaceMax else Ink.SurfaceHi)
                                            .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                            .clickable(enabled = !imageLoading) {
                                                if (imageModels.isNotEmpty()) {
                                                    imagePickerOpen = true
                                                } else {
                                                    pullImageModels(openWhenReady = true)
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            if (imageLoading) "拉取中…" else "拉取可用模型",
                                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        vm.imageModelStat.ifBlank { "从上游接口读取，不用手敲模型名" },
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                imageError?.let {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        it,
                                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose, lineHeight = 17.sp)
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                // 模型名较长，分两行摆，比横向滚动更省事，也不会出现半个芯片被切掉
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    IMAGE_MODELS.chunked(3).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            row.forEach { m ->
                                                MiniChip(m, imageCfg.model == m) { updateImage(imageCfg.copy(model = m)) }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))

                                Text("画幅", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                Spacer(Modifier.height(7.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(SIZES) { (value, label) ->
                                        MiniChip(label, imageCfg.size == value) { updateImage(imageCfg.copy(size = value)) }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))

                                Text("精细度", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                Spacer(Modifier.height(7.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(QUALITIES) { (value, label) ->
                                        MiniChip(label, imageCfg.quality == value) { updateImage(imageCfg.copy(quality = value)) }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                            }

                            // 风格两边都认：本地只分 anime / realistic，云端影响质感描述
                            Text("画面风格", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                            Spacer(Modifier.height(7.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(ImagePrompt.styles) { s ->
                                    MiniChip(s.label, imageCfg.style == s.key) { updateImage(imageCfg.copy(style = s.key)) }
                                }
                            }

                            // 补充要求是拼在云端提示词末尾的中文，本地走 tag 拼装用不上
                            if (imageCfg.backend != "local") {
                                Spacer(Modifier.height(16.dp))
                                JingField(
                                    "补充要求",
                                    imageCfg.suffix,
                                    { updateImage(imageCfg.copy(suffix = it)) },
                                    placeholder = "每次出图都会带上，例如「同一张脸、同一套衣服，不要换发型」",
                                    minHeight = 70,
                                    hint = "可选，拼在提示词末尾"
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }

                item {
                    SectionTitle("提示词怎么拼", "外貌在最前面，因为它最容易被画错")
                    Spacer(Modifier.height(12.dp))
                    // 六步说明 + 上一次的原文，两块都收起来，省下大半屏
                    ExpandableSection(
                        title = "六步拼装顺序",
                        subtitle = "风格 → 外貌 → 场景 → 表情 → 这一幕 → 构图"
                    ) {
                        PromptStep("01", "风格", "电影感 / 写实 / 动画 / 水墨 / 胶片")
                        PromptStep("02", "外貌特征", "角色编辑里的「外貌特征」原样带入；没填就用角色描述")
                        PromptStep("03", "场景", "状态卡里的当前场景，换场时必须更新，没变才沿用上一轮")
                        PromptStep("04", "表情与距离", "由 [m] [d] [de] [shame] 翻译成表情、姿势、站得多近")
                        PromptStep("05", "这一幕", "最近两轮对话里正在发生的事，作为画面主体")
                        PromptStep("06", "构图", "默认单人半身；出现牵手、拥抱、并肩时自动切双人")
                        val lookSubject = vm.chatOf(vm.activeChatId)?.let { vm.speakerOf(it) }
                        if (lookSubject != null && lookSubject.appearance.isBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "「${lookSubject.name}」还没单独填外貌，出图只能拿角色描述凑，" +
                                    "脸会每张都不一样。去角色编辑的「外貌特征」补一句（发型、眼睛、常穿什么）会稳很多。",
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 10.sp,
                                    color = Ink.Gold, lineHeight = 15.sp
                                )
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "末尾固定加 no text / no watermark，避免模型在画面里写字。",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    ExpandableSection(
                        title = "上一次实际发出的提示词",
                        subtitle = "调试用 · 点开看原文"
                    ) {
                        Text(
                            vm.lastImagePrompt.ifBlank { "还没有出过图。到聊天页点输入框左侧的 ◈ 试一张。" },
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                        )
                    }
                    Spacer(Modifier.height(26.dp))
                }

                item {
                    SectionTitle("出图入口")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "在聊天页，点输入框左边的 ◈ 按钮。\n它不会打断对话，出好的画面直接落进消息流，点开可以全屏看。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 19.sp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "画面不会写进对话历史——模型下一轮不需要「看」它，否则会开始描写图片。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 7) {
                item {
                    SectionTitle("朗读", "只用手机自带的语音，不联网、不花钱")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            ToggleRow(
                                "自动朗读新回复",
                                "只读当前打开的这段对话；切到别的页面不会突然出声",
                                ttsCfg.auto
                            ) {
                                ttsCfg = ttsCfg.copy(auto = it)
                                vm.saveTtsConfig(ttsCfg)
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("语速", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
                                Spacer(Modifier.weight(1f))
                                Text(
                                    String.format("%.1f×", ttsCfg.rate),
                                    style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.Gold)
                                )
                            }
                            Slider(
                                value = ttsCfg.rate,
                                onValueChange = {
                                    ttsCfg = ttsCfg.copy(rate = (it * 10).toInt() / 10f)
                                },
                                // 拖的过程中只改内存，松手才落盘：滑杆一秒能发几十次事件，
                                // 每次都写一遍 SharedPreferences 没必要
                                onValueChangeFinished = { vm.saveTtsConfig(ttsCfg) },
                                valueRange = 0.7f..1.5f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Ink.Gold,
                                    activeTrackColor = Ink.Gold,
                                    inactiveTrackColor = Ink.SurfaceMax
                                )
                            )
                            Text(
                                "1.0 是系统默认。听长段可以调慢，听对话可以稍快。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Ink.Surface)
                                    .border(1.dp, Ink.Gold.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                                    .clickable { vm.speakPreview() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("试听一句", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "朗读用的是系统 TTS。没有声音时，先去系统设置里下载中文语音包；" +
                            "在聊天页长按任意一条回复也能单独朗读。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                    )
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 8) {
                item {
                    SectionTitle("主动消息", "默认关闭，隔一阵没聊才来一条")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            ToggleRow(
                                "开启主动消息",
                                "每隔设定时长没人说话，她会主动发来 1–2 句并弹出本地通知；生成失败用预设句兜底",
                                proactiveCfg.enabled
                            ) { on ->
                                proactiveCfg = proactiveCfg.copy(enabled = on)
                                vm.saveProactiveConfig(proactiveCfg)
                                if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text("间隔多久没聊才主动联系", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 4, 8, 24).forEach { h ->
                                    val sel = proactiveCfg.everyHours == h
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) Ink.Gold.copy(alpha = 0.18f) else Ink.Surface)
                                            .border(1.dp, if (sel) Ink.Gold else Ink.LineSoft, RoundedCornerShape(999.dp))
                                            .clickable {
                                                proactiveCfg = proactiveCfg.copy(everyHours = h)
                                                vm.saveProactiveConfig(proactiveCfg)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            if (h >= 24) "1 天" else "$h 小时",
                                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = if (sel) Ink.Gold else Ink.TextDim)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("免打扰时段", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                Spacer(Modifier.weight(1f))
                                Text(
                                    String.format("%02d:00 – %02d:00", proactiveCfg.quietStart, proactiveCfg.quietEnd),
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                )
                            }
                            Text(
                                "开始（${proactiveCfg.quietStart}:00）",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                            )
                            Slider(
                                value = proactiveCfg.quietStart.toFloat(),
                                onValueChange = { v ->
                                    proactiveCfg = proactiveCfg.copy(quietStart = v.toInt().coerceIn(0, 23))
                                },
                                onValueChangeFinished = { vm.saveProactiveConfig(proactiveCfg) },
                                valueRange = 0f..23f,
                                steps = 22,
                                colors = SliderDefaults.colors(
                                    thumbColor = Ink.Gold,
                                    activeTrackColor = Ink.Gold,
                                    inactiveTrackColor = Ink.SurfaceMax
                                )
                            )
                            Text(
                                "结束（${proactiveCfg.quietEnd}:00）",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                            )
                            Slider(
                                value = proactiveCfg.quietEnd.toFloat(),
                                onValueChange = { v ->
                                    proactiveCfg = proactiveCfg.copy(quietEnd = v.toInt().coerceIn(0, 23))
                                },
                                onValueChangeFinished = { vm.saveProactiveConfig(proactiveCfg) },
                                valueRange = 0f..23f,
                                steps = 22,
                                colors = SliderDefaults.colors(
                                    thumbColor = Ink.Gold,
                                    activeTrackColor = Ink.Gold,
                                    inactiveTrackColor = Ink.SurfaceMax
                                )
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("每天最多几条", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 2, 3, 4).forEach { n ->
                                    val sel = proactiveCfg.dailyCap == n
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) Ink.Gold.copy(alpha = 0.18f) else Ink.Surface)
                                            .border(1.dp, if (sel) Ink.Gold else Ink.LineSoft, RoundedCornerShape(999.dp))
                                            .clickable {
                                                proactiveCfg = proactiveCfg.copy(dailyCap = n)
                                                vm.saveProactiveConfig(proactiveCfg)
                                            }
                                            .padding(horizontal = 13.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "$n 条",
                                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = if (sel) Ink.Gold else Ink.TextDim)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "后台每小时检查一次：距上一条消息超过设定间隔、不在免打扰时段、且没超过每日上限，才会调用当前对话模型生成一条短消息。" +
                            "生成结果先落通知，打开 App 后补进最近一段对话；关掉开关或模型未配置时不会发送。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                    )
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 9) {
                item {
                    SectionTitle("角色生活", "她有自己的事，也会按亲密程度遇到突发")
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            ToggleRow(
                                "亲密突发事件",
                                "按你和她的亲密阶段触发小插曲：越亲近越容易出现、尺度也越贴合当前关系；每 6 轮最多一次、同一天最多两次、近期事件不重复。只注入提示词，不额外调用模型",
                                lifeCfg.incidentsEnabled
                            ) { on ->
                                lifeCfg = lifeCfg.copy(incidentsEnabled = on)
                                vm.saveLifeConfig(lifeCfg)
                            }
                            Spacer(Modifier.height(16.dp))
                            ToggleRow(
                                "她自己的日程",
                                "按角色设定（学生 / 职场 / 古风奇幻 / 创作者 / 医护教师 / 日常）与剧情日期生成她自己的安排；当天第一轮她会主动提起一件，剧情日历里可查看和手动增删",
                                lifeCfg.agendaEnabled
                            ) { on ->
                                lifeCfg = lifeCfg.copy(agendaEnabled = on)
                                vm.saveLifeConfig(lifeCfg)
                            }
                            Spacer(Modifier.height(16.dp))
                            ToggleRow(
                                "节日与节气",
                                "内置公历节日、农历节日（春节 / 端午 / 中秋 / 除夕等）与二十四节气；在剧情日历用粉点标出、提前 7 天提示她，生日与主要节日当天会替换她的普通日程。关掉后只保留你手动添加的日子",
                                lifeCfg.dateBookEnabled
                            ) { on ->
                                lifeCfg = lifeCfg.copy(dateBookEnabled = on)
                                vm.saveLifeConfig(lifeCfg)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "亲密程度由状态值自动推导：默认看「依赖度 d」与「开发度 de」的加权（依赖 60% + 开发 40%）；" +
                            "如果角色卡自定义了「亲密度 / 好感度」数值，则优先用它。阶段分为疏离 0–19、初识 20–39、熟稔 40–59、亲密 60–79、挚爱 80–100。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "日程、节日与突发事件都跟随剧情时间（第 N 天 / 剧情日历），不看现实时钟，也不会额外消耗模型额度。" +
                            "你可以在聊天页点顶栏时间打开剧情日历，在任意一天给她添加或删除她自己的事、生日、纪念日；" +
                            "农历与节气支持 1900–2100 年，超出范围时自动只显示公历与手动添加的日子。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                    )
                    Spacer(Modifier.height(26.dp))
                }
            }

            if (page == 0) {
                item {
                    // 关于不是天天看的东西，收起来，主页留一个折叠头就够了
                    ExpandableSection(
                        title = "关于与诊断",
                        subtitle = "版本 ${BuildConfig.VERSION_NAME} · 数据存在哪 · 拉不到模型怎么办"
                    ) {
                        // 版本号从构建产物读：之前这里写死 3.9.0，发了十几个版本都没变
                        AboutRow("版本", "境 ${BuildConfig.VERSION_NAME} · 原生 Kotlin")
                        AboutRow("对话数据", if (vm.cloud.loggedIn) "本机 + 云端（已登录）" else "仅保存在本机")
                        AboutRow("密钥", if (vm.cloud.syncSecrets) "已开启随云端备份" else "仅本机，不上云")
                        AboutRow("生成的画面", "保存在应用目录，随聊天记录一起删除")
                        AboutRow("离线", "无网络时可浏览角色，不能生成")
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "修改会自动保存。\n如果拉取模型失败，多半是地址缺少 /v1，或密钥没有模型列表权限；仍可直接手填模型名。",
                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                        )
                    }
                    Spacer(Modifier.height(34.dp))
                }
            }
        }

        if (imagePickerOpen) {
            ImageModelPicker(
                models = imageModels,
                current = imageCfg.model,
                isImage = { vm.isImageModel(it) },
                onPick = {
                    updateImage(imageCfg.copy(model = it))
                    imagePickerOpen = false
                },
                onReload = { pullImageModels() },
                onDismiss = { imagePickerOpen = false }
            )
        }

        if (summaryOpen) {
            ModelPickerDialog(
                title = "重写模型",
                models = summaryModels,
                current = summaryCfg.model,
                onPick = {
                    updateSummary(summaryCfg.copy(model = it))
                    summaryOpen = false
                },
                onReload = { pullSummaryModels() },
                onDismiss = { summaryOpen = false }
            )
        }

        if (translateOpen) {
            ModelPickerDialog(
                title = "翻译模型",
                models = translateModels,
                current = imageCfg.localTranslateModel,
                onPick = {
                    updateImage(imageCfg.copy(localTranslateModel = it))
                    translateOpen = false
                },
                onReload = { pullTranslateModels() },
                onDismiss = { translateOpen = false }
            )
        }

        pendingImport?.let { (name, text) ->
            JingDialog(onDismiss = { pendingImport = null }) { close ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Ink.SurfaceHi)
                        .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                        .padding(18.dp)
                ) {
                    Text("从备份恢复？", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "「$name」会覆盖这台手机上的全部数据：角色、存档、对话、记忆和设置。覆盖后撤不回来。\n" +
                            "想先留一份本机现状，可以先导出一次。",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "取消",
                            style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { close() }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "覆盖并恢复",
                            style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Rose),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    // 备份里没带密钥就沿用本机的：不然导完还得回去重填一遍
                                    val hasSecrets = Backup.parse(text)?.withSecrets == true
                                    vm.importBackup(text, keepSecrets = !hasSecrets)
                                        .onSuccess { report ->
                                            // 页面上的这些控件拿的是导入前的快照，要跟着换掉
                                            cfg = vm.store.config.value
                                            imageCfg = vm.store.imageConfig.value
                                            summaryCfg = vm.summaryConfig()
                                            profile = vm.profile()
                                            preDocName = vm.store.preDocName.value
                                            preDocChars = vm.store.preDocText().length
                                            backupOk = true
                                            backupMsg = "已恢复：" + report.describe()
                                        }
                                        .onFailure {
                                            backupOk = false
                                            backupMsg = it.message ?: "导入失败"
                                        }
                                    close()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 通用模型选择弹窗。
 *
 * 核心记忆的重写模型原来只有一个输入框，模型名一长就得去别处抄。
 * 这里按对话模型的同一套信息展示（上下文长度、能力标签），能搜、能重拉。
 */
@Composable
private fun ModelPickerDialog(
    title: String,
    models: List<ModelOption>,
    current: String,
    onPick: (String) -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val shown = remember(models, q) {
        val key = q.trim()
        if (key.isEmpty()) models else models.filter { it.id.contains(key, ignoreCase = true) }
    }
    JingDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, RoundedCornerShape(20.dp))
                .clickable(enabled = false) {}
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (models.size > 30) "显示前 30 个" else "${models.size} 个",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (q.isEmpty()) {
                    Text(
                        "搜索模型名",
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint)
                    )
                }
                BasicTextField(
                    value = q,
                    onValueChange = { q = it },
                    textStyle = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text),
                    cursorBrush = SolidColor(Ink.Gold),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                items(shown.take(30), key = { it.id }) { m ->
                    val on = m.id == current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (on) Ink.SurfaceMax else Color.Transparent)
                            .clickable { onPick(m.id) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                m.id,
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 12.5.sp,
                                    color = if (on) Ink.Gold else Ink.Text
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (m.contextTokens != null) {
                                Text(
                                    "≈${m.contextTokens / 1000}K 上下文",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                        if (on) {
                            Text("使用中", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                        .clickable { onReload() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("重新拉取", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("关闭", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim))
                }
            }
        }
    }
}

/**
 * 出图模型选择器。
 *
 * 上游的 /models 往往把 chat、embedding、rerank 和生图混在一张表里，几十上百条。
 * 所以默认只显示「名字像生图模型」的那些，另一个页签留给全部，
 * 免得网关给模型起了个认不出来的名字时，用户反而没法选。
 */
@Composable
private fun ImageModelPicker(
    models: List<String>,
    current: String,
    isImage: (String) -> Boolean,
    onPick: (String) -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit
) {
    JingDialog(onDismiss = onDismiss) {
        ImageModelCard(
            models = models,
            current = current,
            isImage = isImage,
            onPick = onPick,
            onReload = onReload,
            onDismiss = onDismiss
        )
    }
}

/** 弹窗里的卡片本体，单独抽出来是为了能脱离 Dialog 直接截图。 */
@Composable
internal fun ImageModelCard(
    models: List<String>,
    current: String,
    isImage: (String) -> Boolean,
    onPick: (String) -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val visual = remember(models) { models.filter { isImage(it) } }
    var onlyImage by remember(models) { mutableStateOf(visual.isNotEmpty()) }

    val pool = if (onlyImage) visual else models
    val shown = remember(pool, q) {
        val k = q.trim()
        if (k.isEmpty()) pool else pool.filter { it.contains(k, ignoreCase = true) }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .clip(RoundedCornerShape(22.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
            .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "选择出图模型",
                style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text)
            )
            Spacer(Modifier.weight(1f))
            Text(
                "关闭",
                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "图像模型优先，共 ${models.size} 个",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
        )
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip("图像 ${visual.size}", onlyImage) { onlyImage = true }
            MiniChip("全部 ${models.size}", !onlyImage) { onlyImage = false }
        }
        if (visual.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "没识别出图像模型，已列出全部；也可以关掉弹窗直接手填。",
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, lineHeight = 14.sp)
            )
        }
        Spacer(Modifier.height(12.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("／", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) {
                        Text(
                            "搜索模型名，如 image / flux / sd",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint)
                        )
                    }
                    BasicTextField(
                        value = q,
                        onValueChange = { q = it },
                        textStyle = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text),
                        cursorBrush = SolidColor(Ink.Gold),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (q.isNotEmpty()) {
                    Text(
                        "清除",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextDim),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { q = "" }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (shown.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (onlyImage && visual.isEmpty()) "上游没标出图像模型，切到「全部」找找" else "没有匹配的模型",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it }) { id ->
                    val selected = id == current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Ink.SurfaceHi else Color.Transparent)
                            .clickable { onPick(id) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            id,
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 12.5.sp,
                                color = if (selected) Ink.Gold else Ink.Text
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isImage(id)) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "图像",
                                style = TextStyle(fontFamily = Body, fontSize = 8.5.sp, color = Ink.Gold.copy(alpha = 0.75f))
                            )
                        }
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "✓",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "列表来自上游 /models，没列出来的可手填。",
                style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint, lineHeight = 14.sp),
                modifier = Modifier.weight(1f)
            )
            Text(
                "重新拉取",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Gold),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onReload)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

private val IMAGE_MODELS = listOf("gpt-image-1", "dall-e-3", "flux-1.1-pro", "seedream-3.0", "kolors-2.0")

private val SIZES = listOf(
    "1024x1536" to "竖 1024×1536",
    "1024x1024" to "方 1024×1024",
    "1536x1024" to "横 1536×1024"
)

private val QUALITIES = listOf(
    "auto" to "自动",
    "medium" to "标准",
    "high" to "精细"
)

/**
 * 设置主页的一行入口。
 *
 * 和「外观」那一行同一套样式：标题 + 一句说明 + 右箭头。
 * 单独抽出来，是为了让「我的形象」「API 设置」和外观看起来是一类东西。
 */
@Composable
private fun SettingsGroupRow(title: String, desc: String, glyph: String = "◈", onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(press, pressedScale = 0.985f)
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(glyph, style = TextStyle(fontSize = 15.sp, color = Ink.Gold))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                desc,
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Ink.SurfaceHi.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center
        ) {
            Text("›", style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.TextDim))
        }
    }
}

@Composable
private fun SettingsEntry(title: String, desc: String, glyph: String = "◈", onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Ink.radiusCard.coerceAtMost(18).dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(press)
            .clip(shape)
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, shape)
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(glyph, style = TextStyle(fontSize = 15.sp, color = Ink.Gold))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                desc,
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Ink.SurfaceHi.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center
        ) {
            Text("›", style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.TextDim))
        }
    }
}

/** 子页的返回头：左上角回主页，下面是这一页的标题与一句说明。 */
@Composable
private fun BackHeader(title: String, desc: String, onBack: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .pressScale(press, pressedScale = 0.94f)
                .clip(RoundedCornerShape(999.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                .clickable(interactionSource = press, indication = null) { onBack() }
                .padding(horizontal = 12.dp, vertical = 6.5.dp)
        ) {
            Text(
                "‹ 返回",
                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Ink.Gold)
            )
        }
        Spacer(Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    Text(title, style = TextStyle(fontFamily = Display, fontSize = 30.sp, color = Ink.Text))
    Spacer(Modifier.height(4.dp))
    Text(desc, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint))
}

@Composable
private fun MiniChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold.copy(alpha = 0.14f) else Ink.SurfaceHi)
            .border(
                1.dp,
                if (selected) Ink.Gold.copy(alpha = 0.5f) else Ink.LineSoft,
                RoundedCornerShape(999.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 11.sp,
                color = if (selected) Ink.Gold else Ink.TextDim
            )
        )
    }
}

@Composable
private fun ToggleRow(label: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
            Spacer(Modifier.height(2.dp))
            Text(desc, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, lineHeight = 14.sp))
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .width(42.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (checked) Ink.Gold.copy(alpha = 0.75f) else Ink.SurfaceMax)
                .border(1.dp, if (checked) Ink.Gold else Ink.Line, RoundedCornerShape(999.dp)),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(if (checked) Ink.OnGold else Ink.TextFaint)
            )
        }
    }
}

@Composable
private fun PromptStep(no: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            no,
            style = TextStyle(fontFamily = Display, fontSize = 11.sp, color = Ink.GoldDeep),
            modifier = Modifier.width(28.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text))
            Text(body, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, lineHeight = 14.sp))
        }
    }
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Text(value, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
        }
        StepButton("−", onMinus)
        Spacer(Modifier.width(8.dp))
        StepButton("＋", onPlus)
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Ink.SurfaceHi)
            .border(1.dp, Ink.Line, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.TextDim))
    }
}

@Composable
private fun ModelProbe(m: ModelOption) {
    val valueColor = when (m.ctxSource) {
        CtxSource.API -> Ink.Text
        CtxSource.CATALOG, CtxSource.BUILTIN -> Ink.TextDim
        CtxSource.GUESS, CtxSource.NONE -> Ink.TextFaint
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("上下文", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint))
        Spacer(Modifier.width(6.dp))
        Text(
            if (m.contextTokens == null) "—" else m.context,
            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = valueColor)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            ModelCatalog.sourceLabel(m.ctxSource),
            style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint)
        )
        Spacer(Modifier.weight(1f))
        Text(
            when {
                m.reasoning && m.supportsEffort -> "思考模型 · 可调档"
                m.reasoning -> "思考模型"
                else -> "非思考模型"
            },
            style = TextStyle(
                fontFamily = Body,
                fontSize = 9.sp,
                color = if (m.reasoning) Ink.Blue else Ink.TextFaint
            )
        )
    }
}

@Composable
private fun EffortSelector(cfg: ApiConfig, meta: ModelOption, onChange: (String) -> Unit) {
    val efforts = remember(meta.id, meta.efforts) {
        val set = meta.efforts.toSet()
        val ordered = listOf("minimal", "low", "medium", "high", "xhigh").filter { it in set }
        if (ordered.isEmpty()) emptyList() else listOf("auto") + ordered
    }
    val enabled = meta.supportsEffort && efforts.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("思考强度", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Spacer(Modifier.weight(1f))
            if (!enabled) {
                Text(
                    if (meta.reasoning) "该模型不开放档位" else "当前模型不思考",
                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            if (enabled) "越高越慢，也越会推演；角色扮演建议「低」或「中」"
            else "只有 o 系 / gpt-5 / Claude 4 这类模型会真的思考，其余模型直接生成",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
        )
        if (enabled) {
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                efforts.forEach { e ->
                    val selected = cfg.reasoningEffort == e || (e == "auto" && cfg.reasoningEffort !in efforts)
                    EffortChip(ModelCatalog.effortLabel(e), selected) { onChange(e) }
                }
            }
        }
    }
}

@Composable
private fun EffortChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Ink.Gold.copy(alpha = 0.13f) else Ink.SurfaceHi)
            .border(
                1.dp,
                if (selected) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 11.sp,
                color = if (selected) Ink.Gold else Ink.TextDim
            )
        )
    }
}

@Composable
private fun Chevron(up: Boolean) {
    Canvas(Modifier.size(11.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * (if (up) 0.66f else 0.34f))
            lineTo(w * 0.5f, h * (if (up) 0.32f else 0.68f))
            lineTo(w * 0.88f, h * (if (up) 0.66f else 0.34f))
        }
        drawPath(
            path,
            color = Ink.Gold,
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun ModelRow(
    model: ModelOption,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(
        topStart = if (first) 14.dp else 0.dp,
        topEnd = if (first) 14.dp else 0.dp,
        bottomStart = if (last) 14.dp else 0.dp,
        bottomEnd = if (last) 14.dp else 0.dp
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Ink.SurfaceHi else Ink.Surface)
            .clickable { onClick() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(13.dp)
                    .background(if (selected) Ink.Gold else Color.Transparent)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                model.id,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = Body,
                    fontSize = 12.sp,
                    color = if (selected) Ink.Gold else Ink.TextDim
                ),
                modifier = Modifier.weight(1f)
            )
            if (model.context != "—") {
                Spacer(Modifier.width(8.dp))
                Text(model.context, style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint))
            }
            if (model.reasoning) {
                Spacer(Modifier.width(6.dp))
                Text("推理", style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.Blue))
            }
            if (selected) {
                Spacer(Modifier.width(7.dp))
                Text("✓", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
            }
        }
        if (!last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 26.dp)
                    .height(1.dp)
                    .background(Ink.LineSoft)
            )
        }
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            label,
            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint),
            modifier = Modifier.weight(0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(10.dp))
        Text(
            value,
            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
            modifier = Modifier.weight(1.4f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 本地模型类型 → 设置页上的中文标签。 */
private fun kindLabel(kind: String): String = when (kind) {
    "klein" -> "FLUX.2 Klein"
    "qwen21" -> "Qwen-Image 2.1"
    "zimage" -> "Z-Image"
    "sdxl" -> "SDXL"
    "anima" -> "Anima"
    else -> "SD1.5"
}
