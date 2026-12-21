@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.airoleplay.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.focus.onFocusChanged
import com.airoleplay.app.ui.components.pressScale
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.bubbleShape
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.DeltaText
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.data.SkillItem
import com.airoleplay.app.domain.GameplayFlow
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.SkillZip
import com.airoleplay.app.domain.Intimacy
import com.airoleplay.app.domain.StoryClock
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.ui.theme.Ink
import android.provider.OpenableColumns
import java.io.File
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding

@Composable
fun ChatScreen(
    vm: AppViewModel,
    chatId: String,
    onBack: () -> Unit,
    onMemory: () -> Unit,
    onSwitchChat: (String) -> Unit = {}
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chat = data.chats.find { it.id == chatId }
    // 对话里显示的人设和进度都取自存档快照，不是模板 —— 模板改了不该动这一局
    val save = chat?.saveId?.let { sid -> data.saves.find { it.id == sid } }
    val character = chat?.let { c -> save?.character(c.ownerId) ?: data.characters.find { it.id == c.ownerId } }
    val group = chat?.let { c -> save?.group ?: data.groups.find { it.id == c.ownerId } }
    // 角色生活的主角：单聊本人，多人取当前存档里的第一位成员（与日程/突发事件同口径）。
    val lifeCfg by vm.store.lifeConfig.collectAsStateWithLifecycle()
    val lifeChar = character
        ?: group?.memberIds?.firstOrNull()?.let { id -> save?.character(id) ?: data.characters.find { it.id == id } }
        ?: save?.characters?.firstOrNull()
    val intimacyValue = lifeChar?.let { c -> Intimacy.score(save?.stateOf(c.id) ?: c.state, c.stats) }
    val stageLine = group?.gameplay
        ?.takeIf { it.stages.isNotEmpty() }
        ?.let { GameplayFlow.progressLabel(it, save?.gameplayStage ?: 0) }
        .orEmpty()
    var input by remember(chatId) { mutableStateOf("") }
    var viewing by remember(chatId) { mutableStateOf<String?>(null) }
    var showSkills by remember(chatId) { mutableStateOf(false) }
    var pendingSkill by remember(chatId) { mutableStateOf<SkillZip.Parsed?>(null) }
    var skillMsg by remember { mutableStateOf<String?>(null) }
    // 长按一条消息弹出来的操作菜单，以及它带出来的两个二级弹窗
    var menuFor by remember(chatId) { mutableStateOf<ChatMessage?>(null) }
    var editing by remember(chatId) { mutableStateOf<ChatMessage?>(null) }
    var draft by remember(chatId) { mutableStateOf("") }
    var rewinding by remember(chatId) { mutableStateOf<ChatMessage?>(null) }
    // 作者注释：顶栏「注」打开的临时指令弹窗
    var noteOpen by remember(chatId) { mutableStateOf(false) }
    // 「这一轮发了什么」：顶栏那个百分比数字打开的预算面板
    var contextOpen by remember(chatId) { mutableStateOf(false) }
    // 顶栏那一行状态点开：自定义数值的手动加减
    var statsOpen by remember(chatId) { mutableStateOf(false) }
    // 长按顶栏时间：校正剧情时钟。解析器推错时这里是唯一出口。
    var clockOpen by remember(chatId) { mutableStateOf(false) }
    // 点顶栏日期：剧情日历（查看日期 / 设置第 1 天 / 跳到某天）
    var calendarOpen by remember(chatId) { mutableStateOf(false) }
    // 顶栏「趋势」：每条回复后的状态曲线
    var trendOpen by remember(chatId) { mutableStateOf(false) }
    var noteDraft by remember(chatId) { mutableStateOf("") }
    var noteEvery by remember(chatId) { mutableStateOf(0) }
    val listState = rememberLazyListState()
    val ctx = LocalContext.current

    // 选 zip → 在本地拆出 SKILL.md → 弹预览确认。解析放在客户端，上传前用户能看到
    // 到底读到了什么，不用等服务器返回才知道包选错了。
    val skillPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            skillMsg = "这个文件读不出来"
            return@rememberLauncherForActivityResult
        }
        val fileName = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "skill.zip"
        runCatching { SkillZip.parse(bytes, fileName) }
            .onSuccess { pendingSkill = it }
            .onFailure { skillMsg = it.message ?: "这个包解析不了" }
    }

    LaunchedEffect(chatId) {
        vm.openChat(chatId)
        vm.takePendingInput()?.let { input = it }
    }
    // 返回不再在这里拦：App 的 goBack 会先停生成再出栈，
    // 手势和顶栏按钮走同一条路，才都有跟手动画。

    val messages = chat?.messages.orEmpty()
    LaunchedEffect(messages.size, vm.streamingText, vm.imaging) {
        if (messages.isNotEmpty()) {
            val extra = if (vm.generating || vm.imaging) 1 else 0
            listState.scrollToItem((messages.size + extra - 1).coerceAtLeast(0))
        }
    }

    if (chat == null) {
        Backdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
                Text("会话不存在", style = TextStyle(fontFamily = Display, fontSize = 24.sp, color = Ink.Text))
                Spacer(Modifier.height(12.dp))
                Text("返回上一页重新开始", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim), modifier = Modifier.clickable { onBack() })
            }
        }
        return
    }

    Backdrop {
        // navigationBarsPadding 不能少：这是全 App 唯一一个底部常驻可点控件的页面，
        // 三个键在 edge-to-edge 下会压在手势条上，看着像被系统切掉一截。
        // 它和 imePadding 会各自消费自己的 inset，键盘弹出时不会叠成两倍。
        Column(Modifier.fillMaxSize()) {
            ChatHeader(
                character = character,
                group = group,
                ownerName = character?.name ?: group?.name ?: chat.ownerName,
                timeLine = StoryCalendar.short(
                    save?.day ?: 1,
                    save?.minuteOfDay ?: StoryClock.UNKNOWN,
                    save?.calendarStart
                ),
                stateLine = vm.stateSummary(
                    save?.state ?: character?.state ?: group?.state ?: com.airoleplay.app.data.CharState(),
                    character?.stats.orEmpty()
                ),
                stageLine = stageLine,
                stats = character?.stats.orEmpty(),
                state = save?.state ?: character?.state ?: group?.state ?: com.airoleplay.app.data.CharState(),
                onStats = { statsOpen = true },
                onTrend = { trendOpen = true },
                onEditClock = { clockOpen = true },
                onCalendar = {
                    vm.ensureAgenda(chatId)
                    calendarOpen = true
                },
                noteActive = vm.authorNoteActive(chat),
                onBack = onBack,
                onNote = {
                    noteDraft = chat.authorNote
                    noteEvery = chat.authorNoteEvery
                    noteOpen = true
                },
                onMemory = onMemory,
                report = vm.contextReports[chatId],
                onContext = { contextOpen = true }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                items(messages, key = { it.id }) { m ->
                    MessageRow(vm, m, character, group, { viewing = it }, { menuFor = it })
                }
                if (vm.generating) {
                    item {
                        if (vm.streamingText.isBlank()) {
                            TypingRow(character, group)
                        } else {
                            StreamingRow(vm, character, group)
                        }
                    }
                }
                if (vm.imaging) {
                    item { DevelopingRow(character, group, vm.imageHint, vm.imageStep, vm.imageTotal) }
                }
                item { Spacer(Modifier.height(6.dp)) }
            }

            val quick = character?.quickReplies.orEmpty().ifEmpty { listOf("继续", "你在想什么？", "换个话题吧") }
            if (input.isBlank() && !vm.generating) {
                LazyRow(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    item {
                        ImpersonateChip(vm.suggesting) {
                            vm.suggestPlayerLine(chatId) { line -> input = line }
                        }
                    }
                    items(quick) { q ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.Surface)
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(999.dp))
                                .clickable { input = q }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(q, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim))
                        }
                    }
                }
            }

            // 朗读中：给一个始终可见的停止入口。系统语音可能读很长一段，
            // 只能靠长按菜单再去停，等于没有停止。
            if (vm.tts.speakingId != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.Gold.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                            .clickable { vm.stopSpeaking() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpeakingBars()
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "正在朗读 · 点此停止",
                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Gold)
                        )
                    }
                }
            }

            InputBar(
                value = input,
                onChange = { input = it },
                generating = vm.generating,
                imaging = vm.imaging,
                enabledSkills = chat.enabledSkills.size,
                onSkills = { showSkills = true },
                onSend = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        vm.sendMessage(text)
                    }
                },
                onStop = { vm.stopGenerating() },
                onImage = { vm.generateImage() }
            )
        }
    }

    if (showSkills) {
        SkillSheet(
            vm = vm,
            chatId = chatId,
            onDismiss = { showSkills = false },
            onPickFile = {
                skillPicker.launch(
                    arrayOf(
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/octet-stream",
                        "text/markdown",
                        "text/plain"
                    )
                )
            }
        )
    }

    pendingSkill?.let { parsed ->
        UploadSkillDialog(
            parsed = parsed,
            onDismiss = { pendingSkill = null },
            onConfirm = {
                vm.uploadSkill(chatId, parsed) { ok, msg ->
                    skillMsg = msg
                    if (ok) pendingSkill = null
                }
            }
        )
    }

    skillMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { skillMsg = null },
            containerColor = Ink.SurfaceHi,
            title = { Text("技能", fontFamily = Display, color = Ink.Text) },
            text = { Text(msg, fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim) },
            confirmButton = {
                TextButton(onClick = { skillMsg = null }) { Text("知道了", color = Ink.Gold) }
            }
        )
    }

    // 长按一条消息：编辑 / 隐藏 / 分叉 / 回溯。
    // 删掉从来不是唯一选项 —— 删了上下文就断了，模型会突然跳戏。
    menuFor?.let { target ->
        JingDialog(onDismiss = { menuFor = null }) { close ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    if (target.role == "user") "你发的这一条" else "${target.speakerName ?: character?.name ?: "她"}说的这一条",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(4.dp))
                if (target.role != "user" && !target.failed && target.text.isNotBlank()) {
                    val speaking = vm.tts.speakingId == target.id
                    MessageAction(
                        if (speaking) "停止朗读" else "朗读这条",
                        if (speaking) "现在正在读的就是这一条" else "用手机自带的中文语音读出来，不花流量"
                    ) {
                        if (speaking) vm.stopSpeaking() else vm.speakMessage(target)
                        close()
                    }
                }
                MessageAction("编辑内容", "改完下一轮就按新文本走，AI 写错的也能改") {
                    draft = Prompt.stripResidue(TextRepair.fixLines(target.text))
                    editing = target
                    close()
                }
                MessageAction(
                    if (target.hidden) "取消隐藏" else "隐藏这一条",
                    if (target.hidden) "重新让模型看见它（记忆不会恢复）" else "你还能看到，模型看不到；那一轮留下的记忆和心里话也一起清掉"
                ) {
                    vm.toggleHidden(chatId, target.id)
                    close()
                }
                MessageAction("从这里分叉", "复制到一段新对话，另开一份存档，原对话原样保留") {
                    val id = vm.forkChat(chatId, target.id)
                    close()
                    if (id.isNotEmpty()) onSwitchChat(id)
                }
                if (target.id != messages.lastOrNull()?.id) {
                    MessageAction("回到这里", "丢弃这一条之后的对话，对话记忆一起删；状态与核心摘要退不回去") {
                        rewinding = target
                        close()
                    }
                }
            }
        }
    }

    editing?.let { target ->
        JingDialog(onDismiss = { editing = null }) { close ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("编辑这一条", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(12.dp))
                JingField(
                    "正文",
                    draft,
                    { draft = it },
                    minHeight = 170,
                    hint = "${draft.length} 字 · 改完下一轮生效"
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
                        "保存",
                        style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Gold),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                vm.editMessage(chatId, target.id, draft)
                                close()
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    rewinding?.let { target ->
        val fromUser = target.role == "user"
        JingDialog(onDismiss = { rewinding = null }) { close ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("回到这一条？", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(8.dp))
                Text(
                    if (fromUser) {
                        "这一条之后的对话会丢弃，然后让她重新回复你这句话。被丢弃那几轮的对话记忆" +
                            "会一起删掉，她不会记得；角色状态和核心摘要没有历史，退不回去。" +
                            "想留住原来的走向，请用「从这里分叉」。"
                    } else {
                        "这一条之后的消息会全部丢弃，这条保留。被丢弃那几轮的对话记忆会一起删掉，" +
                            "她不会记得；角色状态和核心摘要没有历史，退不回去。" +
                            "想留住原来的走向，请用「从这里分叉」。"
                    },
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
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (fromUser) "只丢弃" else "丢弃之后的消息",
                        style = TextStyle(
                            fontFamily = Body, fontSize = 13.sp,
                            color = if (fromUser) Ink.TextDim else Ink.Rose
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                vm.rewindTo(chatId, target.id)
                                close()
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                    if (fromUser) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "丢弃并重新回复",
                            style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Gold),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    // 回溯最常见的意图不是「把话停在半空」，而是「这句不算，重来」。
                                    // 只删不接，屏幕上就剩自己一句话没人应，看起来像把 AI 弄丢了。
                                    vm.rewindTo(chatId, target.id, regenerate = true)
                                    close()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (contextOpen) {
        ContextDialog(vm.contextReports[chatId]) { contextOpen = false }
    }

    if (statsOpen) {
        StatsDialog(
            stats = character?.stats.orEmpty(),
            state = save?.state ?: character?.state ?: group?.state ?: CharState(),
            onAdjust = { key, step -> vm.adjustVar(chatId, key, step) },
            onClose = { statsOpen = false }
        )
    }

    if (trendOpen) {
        TrendDialog(
            messages = messages,
            stats = character?.stats.orEmpty(),
            onClose = { trendOpen = false }
        )
    }

    // 长按顶栏时间打开。save 为空说明这局还没落存档，没有可改的对象。
    if (clockOpen && save != null) {
        ClockFixDialog(
            day = save.day,
            minuteOfDay = save.minuteOfDay,
            calendarStart = save.calendarStart,
            onEditCalendar = {
                clockOpen = false
                calendarOpen = true
            },
            onDismiss = { clockOpen = false },
            onConfirm = { d, m ->
                vm.setClock(chatId, d, m)
                clockOpen = false
            }
        )
    }

    if (calendarOpen && save != null) {
        StoryCalendarDialog(
            anchorEpochDay = save.calendarStart,
            day = save.day,
            minuteOfDay = save.minuteOfDay,
            plans = save.plans,
            agenda = save.agenda,
            intimacy = intimacyValue,
            dateEntries = save.dateEntries,
            dateBookEnabled = lifeCfg.dateBookEnabled,
            onDismiss = { calendarOpen = false },
            onSetStart = { epoch -> vm.setCalendarStart(chatId, epoch) },
            onJumpDay = { d ->
                vm.setClock(chatId, d, save.minuteOfDay)
                calendarOpen = false
            },
            onAddAgenda = { day, period, text -> vm.addAgendaItem(chatId, day, period, text) },
            onDeleteAgenda = { itemId -> vm.deleteAgendaItem(chatId, itemId) },
            onAddDateEntry = { text, kind, repeat, month, dayOfMonth, epochDay, gameDay ->
                vm.addDateEntry(chatId, text, kind, repeat, month, dayOfMonth, epochDay, gameDay)
            },
            onDeleteDateEntry = { itemId -> vm.deleteDateEntry(chatId, itemId) }
        )
    }

    // 朗读失败只提示一次：错误原因大多是「系统没装中文语音包」，说完就够
    vm.tts.error?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.clearTtsError() },
            containerColor = Ink.SurfaceHi,
            title = { Text("朗读", fontFamily = Display, color = Ink.Text) },
            text = { Text(msg, fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { vm.clearTtsError() }) { Text("知道了", color = Ink.Gold) }
            }
        )
    }

    // 离开会话就停：在别的页面继续读上一段，听起来像没关掉
    DisposableEffect(chatId) {
        onDispose { vm.stopSpeaking() }
    }

    if (noteOpen) {
        JingDialog(onDismiss = { noteOpen = false }) { close ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("作者注释", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(6.dp))
                Text(
                    "插在对话末尾的临时指令，只影响接下来这几轮的写法。它不进历史、不改人设，" +
                        "也不占记忆名额 —— 停用之后她就不知道有这回事。",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim, lineHeight = 19.sp)
                )
                Spacer(Modifier.height(14.dp))
                JingField(
                    label = "注释",
                    value = noteDraft,
                    onChange = { noteDraft = it.take(600) },
                    placeholder = "例如：这几轮不要推进剧情，只写她的反应和一个动作。",
                    minHeight = 96
                )
                Spacer(Modifier.height(14.dp))
                Label("生效频率")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "只下一次", 1 to "每轮", 2 to "每 2 轮", 3 to "每 3 轮", 5 to "每 5 轮").forEach { (v, name) ->
                        val on = noteEvery == v
                        Text(
                            name,
                            style = TextStyle(
                                fontFamily = Body, fontSize = 11.sp,
                                color = if (on) Ink.Gold else Ink.TextDim
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (on) Color(0x1FD8B26A) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (on) Ink.GoldDeep.copy(alpha = 0.7f) else Ink.Line,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { noteEvery = v }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (chat.authorNote.isNotBlank()) {
                        Text(
                            "清除",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    vm.setAuthorNote(chatId, "", 0)
                                    close()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "取消",
                        style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { close() }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "保存",
                        style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Gold),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                vm.setAuthorNote(chatId, noteDraft, noteEvery)
                                close()
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    val full = viewing
    if (full != null) {
        Dialog(
            onDismissRequest = { viewing = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xF2000000))
                    .clickable { viewing = null },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = File(full),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(10.dp)
                )
                Text(
                    "轻点关闭",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp)
                )
            }
        }
    }
}

@Composable
private fun MessageRow(
    vm: AppViewModel,
    m: ChatMessage,
    character: Character?,
    group: GroupChat?,
    onOpenImage: (String) -> Unit,
    onLongPress: (ChatMessage) -> Unit
) {
    val isUser = m.role == "user"
    // 隐藏的消息整条变淡：它还在，但已经不在「模型看到的世界」里了
    val fade = if (m.hidden) 0.42f else 1f
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        if (!isUser && m.image != null) {
            val speaker = m.speakerId?.let { vm.store.character(it) } ?: character
            ImageBubble(speaker, m.speakerName, m.image, onOpenImage)
        } else if (isUser) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Column(horizontalAlignment = Alignment.End) {
                    Box(
                        Modifier
                            .widthIn(max = 300.dp)
                            .clip(bubbleShape(true))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { onLongPress(m) }
                            )
                            .background(Ink.bubbleUser)
                            .alpha(fade)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            m.text,
                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.onBubbleUser, lineHeight = 22.sp)
                        )
                    }
                    MessageFlags(m)
                }
            }
        } else {
            val speaker = m.speakerId?.let { vm.store.character(it) } ?: character
            Row(Modifier.fillMaxWidth()) {
                Avatar(
                    emoji = speaker?.emoji ?: "✦",
                    avatar = speaker?.avatar,
                    accent = speaker?.accent ?: 1,
                    size = 28,
                    modifier = Modifier.padding(top = 3.dp)
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    if (group != null || m.speakerName != null) {
                        Text(
                            m.speakerName ?: speaker?.name ?: "",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.GoldDeep, letterSpacing = 0.5.sp)
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                    val failed = m.failed
                    val bubble = bubbleShape(false)
                    Box(
                        Modifier
                            .clip(bubble)
                            .combinedClickable(
                                onClick = { if (failed) vm.retryLast() },
                                onLongClick = { onLongPress(m) }
                            )
                            .background(if (failed) Color(0x1ACE7C6C) else Ink.bubbleAi)
                            .border(
                                1.dp,
                                if (failed) Color(0x55CE7C6C) else Ink.bubbleAiLine,
                                bubble
                            )
                            .alpha(fade)
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Column {
                            // 老版本存进库的消息里可能带着 <state> 和 <<<AT_BEG>>>，
                            // 已经落盘的回不了炉，显示时再洗一遍。remember 按文本缓存，
                            // 滚动重组不会重复跑正则。
                            val shown = remember(m.text) {
                                // 先剥残片再修乱码：老消息里两者可能同时存在，
                                // Store 启动时洗过一次，这里兜住「这一版才修好」的那批。
                                TextRepair.fixLines(Prompt.stripResidue(m.text))
                            }
                            Text(
                                // 错误信息原样显示：走 formatMessage 会把 pattern 里的 *
                                // 当成斜体标记吃掉，用户看到的报错就失真了
                                if (failed) AnnotatedString(shown) else formatMessage(shown),
                                style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = if (failed) Ink.Rose else Ink.Text, lineHeight = 23.sp)
                            )
                            if (failed) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "点一下重试",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                    }
                    MessageFlags(m)
                    if (m.cards.isNotEmpty() || m.card != null) {
                        // 多角色模式一轮会有多张卡（每人一张）；老消息只有单张 card。
                        // 自定义数值的名字只在角色卡上，按卡片的 ownerId 取，兜底用消息说话人。
                        val cards = if (m.cards.isNotEmpty()) m.cards else listOfNotNull(m.card)
                        val fallbackSpeaker = speaker
                        cards.forEachIndexed { i, c ->
                            Spacer(Modifier.height(if (i == 0) 9.dp else 6.dp))
                            val owner = c.ownerId.takeIf { it.isNotBlank() }
                                ?.let { vm.store.character(it) } ?: fallbackSpeaker
                            val ownerName = c.ownerName.ifBlank {
                                if (m.cards.isNotEmpty()) m.speakerName.orEmpty() else ""
                            }
                            StateCardView(c, owner?.stats.orEmpty(), ownerName)
                        }
                    }
                }
            }
        }
    }
}

/** 气泡下面的小标签：这条被改过、这条被藏起来了、这条只写了一半。没标记时什么都不画。 */
@Composable
private fun MessageFlags(m: ChatMessage) {
    if (!m.hidden && !m.edited && !m.partial) return
    Row(Modifier.padding(top = 4.dp, start = 4.dp)) {
        if (m.partial) {
            Text(
                "生成中断 · 只有半截",
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Rose)
            )
        }
        if (m.partial && (m.hidden || m.edited)) Spacer(Modifier.width(8.dp))
        if (m.hidden) {
            Text(
                "已隐藏 · 模型看不到",
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
            )
        }
        if (m.hidden && m.edited) Spacer(Modifier.width(8.dp))
        if (m.edited) {
            Text(
                "已改",
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.GoldDeep)
            )
        }
    }
}

/** 长按菜单里的一行：主文案 + 一句说明。 */
@Composable
private fun MessageAction(title: String, desc: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 11.dp)
    ) {
        Text(title, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text))
        Text(desc, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp))
    }
}

@Composable
private fun ImageBubble(speaker: Character?, name: String?, path: String, onOpen: (String) -> Unit) {
    val shape = bubbleShape(false)
    Row(Modifier.fillMaxWidth()) {
        Avatar(
            emoji = speaker?.emoji ?: "✦",
            avatar = speaker?.avatar,
            accent = speaker?.accent ?: 1,
            size = 28,
            modifier = Modifier.padding(top = 3.dp)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${name ?: speaker?.name ?: ""} · 画面",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.GoldDeep, letterSpacing = 0.5.sp)
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.88f)
                    .heightIn(min = 90.dp, max = 460.dp)
                    .clip(shape)
                    .background(Ink.Bubble)
                    .border(1.dp, Ink.Line, shape)
                    .clickable { onOpen(path) }
            ) {
                AsyncImage(
                    model = File(path),
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(9.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("点击看全图", style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextDim))
                }
            }
        }
    }
}

/** 出图没有 token 流，只能给一个会呼吸的占位，让等待有形状。 */
@Composable
internal fun DevelopingRow(
    character: Character?,
    group: GroupChat?,
    hint: String = "",
    step: Int = 0,
    total: Int = 0
) {
    val transition = rememberInfiniteTransition(label = "developing")
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "glow"
    )
    // 采样进度：LocalDream 每步推一条，这里平滑到新值，避免一格一格地跳。
    val target = if (total > 0) (step.toFloat() / total).coerceIn(0f, 1f) else 0f
    val fraction by animateFloatAsState(target, tween(400), label = "progress")
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 28, Modifier.padding(top = 3.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (hint.isNotBlank()) hint
                else if (group != null) "正在显影…" else "${character?.name ?: "她"}正在显影…",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.GoldDeep)
            )
            Spacer(Modifier.height(5.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.55f)
                    .height(120.dp)
                    .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Ink.SurfaceHi, Ink.SurfaceMax.copy(alpha = glow), Ink.SurfaceHi)
                        )
                    )
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (total > 0) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // 自绘细进度条：Material 的默认高度在这个尺寸下太重，也和纸感主题不搭。
                        Box(
                            Modifier
                                .width(120.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Ink.Line)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(Ink.Gold)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "$step / $total 步",
                            style = TextStyle(fontFamily = Display, fontSize = 11.sp, color = Ink.GoldDeep, letterSpacing = 0.5.sp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${(fraction * 100).toInt()}%",
                            style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint)
                        )
                    }
                } else {
                    Text("◌", style = TextStyle(fontSize = 20.sp, color = Ink.Gold.copy(alpha = glow)))
                }
            }
        }
    }
}

@Composable
private fun StateCardView(card: StateCard, stats: List<StatDef> = emptyList(), ownerName: String = "") {
    GlassCard(Modifier.fillMaxWidth(), color = Ink.Card, corner = 18, borderColor = Ink.LineSoft) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold))
                Spacer(Modifier.width(6.dp))
                Label(if (ownerName.isBlank()) "状态变化" else "$ownerName · 状态变化", Ink.Gold)
                Spacer(Modifier.weight(1f))
                if (card.reason.isNotBlank()) {
                    Text(
                        card.reason,
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CardStat("m", "心情", card.m, card.dm, Modifier.weight(1f))
                CardStat("d", "依赖", card.d, card.dd, Modifier.weight(1f))
                CardStat("de", "开发", card.de, card.dde, Modifier.weight(1f))
                CardStat("shame", "羞耻", card.shame, card.dshame, Modifier.weight(1f))
            }
            val extras = stats.filter { card.vars.containsKey(it.key) || card.dvars.containsKey(it.key) }
            if (extras.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    extras.take(4).forEach { def ->
                        CardStat(
                            def.key,
                            def.name,
                            def.valueOf(card.vars),
                            card.dvars[def.key] ?: 0,
                            Modifier.weight(1f)
                        )
                    }
                    repeat(4 - extras.take(4).size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (card.thought.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Ink.SurfaceHi.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        Modifier
                            .padding(top = 3.dp)
                            .width(2.dp)
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(Ink.Gold.copy(alpha = 0.7f))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${if (ownerName.isBlank()) "她" else ownerName}没说出口：${card.thought}",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CardStat(code: String, name: String, value: Int, delta: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(Ink.SurfaceHi.copy(alpha = 0.55f))
            .padding(horizontal = 7.dp, vertical = 7.dp)
    ) {
        Text(code, style = TextStyle(fontFamily = Body, fontSize = 8.5.sp, color = Ink.TextFaint, letterSpacing = 0.4.sp))
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value.toString(),
                style = TextStyle(fontFamily = Display, fontSize = 16.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
            )
            Spacer(Modifier.width(3.dp))
            DeltaText(delta)
        }
        Spacer(Modifier.height(1.dp))
        Text(name, style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TypingRow(character: Character?, group: GroupChat?) {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha"
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 28)
        Spacer(Modifier.width(9.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                .background(Ink.Bubble)
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Text(
                "· · ·",
                style = TextStyle(fontFamily = Body, fontSize = 15.sp, color = Ink.Gold, letterSpacing = 2.sp),
                modifier = Modifier.alpha(alpha)
            )
        }
    }
}

@Composable
private fun StreamingRow(vm: AppViewModel, character: Character?, group: GroupChat?) {
    val segs = if (group != null) vm.streamingSegments else emptyList()
    if (group != null && segs.isNotEmpty()) {
        // 生成过程中就按发言段展示：说话人标签和气泡与落库后一致，结束时不再突然重排。
        Column(Modifier.fillMaxWidth()) {
            segs.forEachIndexed { idx, seg ->
                val speaker = seg.speaker?.let { name ->
                    group.memberIds
                        .mapNotNull { vm.store.character(it) }
                        .firstOrNull { it.name == name }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Avatar(
                        speaker?.emoji ?: "✦",
                        speaker?.avatar,
                        speaker?.accent ?: 1,
                        28,
                        Modifier.padding(top = 3.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            seg.speaker ?: "旁白",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.GoldDeep, letterSpacing = 0.5.sp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                                .background(Ink.Bubble)
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Text(
                                seg.text + if (idx == segs.lastIndex) "▍" else "",
                                style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, lineHeight = 23.sp)
                            )
                        }
                    }
                }
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 28, Modifier.padding(top = 3.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            if (group != null) {
                Text(
                    "正在说话…",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.GoldDeep)
                )
                Spacer(Modifier.height(3.dp))
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                    .background(Ink.Bubble)
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Text(
                    // 群聊还没切出完整发言段时只显示省略号，避免半截 <turn> 标签闪出来
                    (if (group != null) "…" else vm.streamingText.ifBlank { "…" }) + "▍",
                    style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, lineHeight = 23.sp)
                )
            }
        }
    }
}

/**
 * 「替我说」：让模型用玩家的口吻写下一句，只填进输入框。
 *
 * 放在快捷回复行的第一个：输入框空着的时候，用户本来就在找「下一句说什么」。
 * 生成中显示「正在想…」，并禁用重复点击 —— 连点会发两次请求。
 */
@Composable
private fun ImpersonateChip(busy: Boolean, onClick: () -> Unit) {
    val alpha = if (busy) {
        val t = rememberInfiniteTransition(label = "think")
        val a by t.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(760), RepeatMode.Reverse),
            label = "thinkAlpha"
        )
        a
    } else 1f
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (busy) Ink.Gold.copy(alpha = 0.10f) else Ink.Surface)
            .border(1.dp, if (busy) Ink.Gold.copy(alpha = 0.35f) else Ink.Gold.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .clickable(enabled = !busy) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PenGlyph(Ink.Gold.copy(alpha = alpha))
        Spacer(Modifier.width(5.dp))
        Text(
            if (busy) "正在想…" else "替我说",
            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold.copy(alpha = alpha))
        )
    }
}

/** 手绘的笔尖：和相机、技能图标同一套线条语汇，比字体里的符号更贴主题。 */
@Composable
private fun PenGlyph(tint: Color, size: Int = 12) {
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(w * 0.80f, h * 0.18f), Offset(w * 0.34f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.64f), Offset(w * 0.18f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.18f, h * 0.84f), Offset(w * 0.40f, h * 0.78f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.40f, h * 0.78f), Offset(w * 0.34f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

/** 朗读中的三根小竖条，轻轻跳动。比静态喇叭更容易看出「正在出声」。 */
@Composable
private fun SpeakingBars() {
    val t = rememberInfiniteTransition(label = "speak")
    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "speakAlpha"
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(7, 11, 8).forEachIndexed { i, h ->
            Box(
                Modifier
                    .width(2.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Ink.Gold.copy(alpha = if (i == 1) a else 1f - a * 0.6f))
            )
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onChange: (String) -> Unit,
    generating: Boolean,
    imaging: Boolean,
    enabledSkills: Int,
    onSkills: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onImage: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fieldBorder by animateColorAsState(
        targetValue = if (focused) Ink.Gold.copy(alpha = 0.62f) else Ink.Line,
        animationSpec = tween(170),
        label = "composer-border"
    )
    val sendBg by animateColorAsState(
        targetValue = when {
            generating -> Ink.SurfaceMax
            value.isBlank() -> Ink.SurfaceHi
            else -> Ink.Gold
        },
        animationSpec = tween(180),
        label = "send-bg"
    )

    Column(
        Modifier
            .fillMaxWidth()
            .background(Ink.Bar)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            val skillPress = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(40.dp)
                    .pressScale(skillPress, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .background(if (enabledSkills > 0) Ink.Gold.copy(alpha = 0.14f) else Ink.SurfaceHi)
                    .border(
                        1.dp,
                        if (enabledSkills > 0) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                        CircleShape
                    )
                    .clickable(interactionSource = skillPress, indication = null) { onSkills() },
                contentAlignment = Alignment.Center
            ) {
                ToolGlyph(if (generating) Ink.TextFaint else if (enabledSkills > 0) Ink.Gold else Ink.TextDim)
                if (enabledSkills > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 3.dp, end = 3.dp)
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(Ink.Gold)
                    )
                }
            }
            Spacer(Modifier.width(7.dp))
            val camPress = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(40.dp)
                    .pressScale(camPress, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .background(if (imaging) Ink.Gold.copy(alpha = 0.14f) else Ink.SurfaceHi)
                    .border(1.dp, if (imaging) Ink.Gold.copy(alpha = 0.5f) else Ink.Line, CircleShape)
                    .clickable(enabled = !imaging && !generating, interactionSource = camPress, indication = null) { onImage() },
                contentAlignment = Alignment.Center
            ) {
                if (imaging) {
                    val t = rememberInfiniteTransition(label = "camera")
                    val a by t.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                        label = "cameraAlpha"
                    )
                    CameraGlyph(Ink.Gold.copy(alpha = a))
                } else {
                    CameraGlyph(if (generating) Ink.TextFaint else Ink.TextDim)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp, max = 132.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.SurfaceHi)
                    .border(1.dp, fieldBorder, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        "说点什么…",
                        style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.TextFaint)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    textStyle = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, lineHeight = 21.sp),
                    cursorBrush = SolidColor(Ink.Gold),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            Spacer(Modifier.width(8.dp))
            val sendPress = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(44.dp)
                    .pressScale(sendPress, pressedScale = 0.90f)
                    .clip(CircleShape)
                    .background(sendBg)
                    .border(
                        1.dp,
                        if (generating || value.isBlank()) Ink.Line else Ink.GoldBright.copy(alpha = 0.5f),
                        CircleShape
                    )
                    .clickable(interactionSource = sendPress, indication = null) { if (generating) onStop() else onSend() },
                contentAlignment = Alignment.Center
            ) {
                if (generating) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(Ink.Text))
                } else {
                    Text(
                        "↑",
                        style = TextStyle(fontSize = 19.sp, color = if (value.isBlank()) Ink.TextFaint else Ink.OnGold, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** 把 *动作* 变成斜体、把「台词」提亮。 */
private fun formatMessage(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        if (ch == '*') {
            val end = text.indexOf('*', i + 1)
            if (end > i) {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = Ink.TextDim))
                append(text.substring(i + 1, end))
                pop()
                i = end + 1
                continue
            }
        }
        if (ch == '「') {
            val end = text.indexOf('」', i + 1)
            if (end > i) {
                pushStyle(SpanStyle(color = Ink.GoldBright))
                append(text.substring(i, end + 1))
                pop()
                i = end + 1
                continue
            }
        }
        if (ch == '“' || ch == '‘') {
            val close = if (ch == '“') '”' else '’'
            val end = text.indexOf(close, i + 1)
            if (end > i) {
                pushStyle(SpanStyle(color = Ink.GoldBright))
                append(text.substring(i, end + 1))
                pop()
                i = end + 1
                continue
            }
        }
        append(ch)
        i++
    }
}

/** 手绘的「画面」图标：山与光点，比相机更像「出一张图」，也不依赖图标库。 */
@Composable
private fun CameraGlyph(tint: Color, size: Int = 17) {
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.06f, h * 0.10f),
            size = Size(w * 0.88f, h * 0.80f),
            cornerRadius = CornerRadius(w * 0.20f, w * 0.20f),
            style = stroke
        )
        drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.32f, h * 0.34f))
        val hill = Path().apply {
            moveTo(w * 0.14f, h * 0.76f)
            lineTo(w * 0.40f, h * 0.50f)
            lineTo(w * 0.60f, h * 0.70f)
            lineTo(w * 0.73f, h * 0.57f)
            lineTo(w * 0.86f, h * 0.74f)
        }
        drawPath(hill, color = tint, style = stroke)
    }
}

/** 手绘的「技能」图标：三条调节滑杆。比齿轮更像「调教风格」，也不用引图标库。 */
@Composable
private fun ToolGlyph(tint: Color, size: Int = 17) {
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        listOf(0.22f to 0.38f, 0.52f to 0.68f, 0.82f to 0.46f).forEach { (y, kx) ->
            drawLine(tint, Offset(w * 0.06f, h * y), Offset(w * 0.94f, h * y), stroke.width, StrokeCap.Round)
            drawCircle(tint, radius = w * 0.10f, center = Offset(w * kx, h * y))
        }
    }
}

