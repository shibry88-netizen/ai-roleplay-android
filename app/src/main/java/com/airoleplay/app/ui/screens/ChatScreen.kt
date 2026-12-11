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
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.SkillZip
import com.airoleplay.app.domain.StoryClock
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.ui.theme.Ink
import android.provider.OpenableColumns
import java.io.File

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
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
            ChatHeader(
                character = character,
                group = group,
                ownerName = character?.name ?: group?.name ?: chat.ownerName,
                timeLine = StoryClock.short(
                    save?.day ?: 1,
                    save?.minuteOfDay ?: StoryClock.UNKNOWN
                ),
                stateLine = vm.stateSummary(
                    save?.state ?: character?.state ?: group?.state ?: com.airoleplay.app.data.CharState(),
                    character?.stats.orEmpty()
                ),
                stats = character?.stats.orEmpty(),
                state = save?.state ?: character?.state ?: group?.state ?: com.airoleplay.app.data.CharState(),
                onStats = { statsOpen = true },
                onTrend = { trendOpen = true },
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
private fun ChatHeader(
    character: Character?,
    group: GroupChat?,
    ownerName: String,
    timeLine: String,
    stateLine: String,
    noteActive: Boolean,
    report: com.airoleplay.app.domain.ContextReport?,
    stats: List<StatDef>,
    state: CharState,
    onBack: () -> Unit,
    onNote: () -> Unit,
    onMemory: () -> Unit,
    onContext: () -> Unit,
    onStats: () -> Unit,
    onTrend: () -> Unit
) {
    BoxWithConstraints {
        // 三个胶囊加返回、头像，一眼看是够的——但把系统字号调到 1.35 倍以后，
        // 胶囊里的字会跟着长，标题就被挤成一个「莉」字。这里按可用宽度和字号
        // 分两档收：先缩内边距与文案，再窄才去掉头像。
        val fs = LocalDensity.current.fontScale
        val compact = maxWidth < 380.dp || fs > 1.1f
        val tiny = maxWidth < 310.dp || fs > 1.55f
        val pad = if (compact) 10.dp else 14.dp
        Column(Modifier.fillMaxWidth().background(Ink.Bar)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = pad, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backPress = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(if (compact) 34.dp else 36.dp)
                        .pressScale(backPress, pressedScale = 0.92f)
                        .clip(CircleShape)
                        .background(Ink.Surface.copy(alpha = 0.85f))
                        .border(1.dp, Ink.Line, CircleShape)
                        .clickable(interactionSource = backPress, indication = null) { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("‹", style = TextStyle(fontSize = 22.sp, color = Ink.Text, fontFamily = Display))
                }
                Spacer(Modifier.width(if (compact) 8.dp else 11.dp))
                if (!tiny) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .border(1.dp, Ink.Gold.copy(alpha = 0.35f), CircleShape)
                            .padding(1.5.dp)
                    ) {
                        Avatar(
                            emoji = character?.emoji ?: "✦",
                            avatar = character?.avatar,
                            accent = character?.accent ?: 1,
                            size = if (compact) 32 else 36
                        )
                    }
                    Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                }
                Column(
                    Modifier
                        .weight(1f)
                        // 有自定义数值时整块标题都能点：顶栏已经没有位置再放一个胶囊了，
                        // 而「这一行的数字能不能改」是用户真的会问的问题。
                        .then(if (stats.isEmpty()) Modifier else Modifier.clickable { onStats() })
                ) {
                    Text(
                        ownerName,
                        style = TextStyle(fontFamily = Display, fontSize = if (compact) 17.sp else 18.sp, color = Ink.Text),
                        maxLines = 1,
                        // 没有 ellipsis 时超长会直接被裁成一个字，看起来像 bug
                        overflow = TextOverflow.Ellipsis
                    )
                    // 时间在前、数值在后：时间决定她怎么说话（清晨还是深夜），
                    // 数值只是顺带看一眼。窄屏优先保住时间，数值可以省略。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            timeLine,
                            style = TextStyle(
                                fontFamily = Body, fontSize = 9.5.sp,
                                color = Ink.Gold.copy(alpha = 0.9f), letterSpacing = 0.3.sp
                            ),
                            maxLines = 1
                        )
                        Text(
                            " · ",
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                        )
                        Text(
                            stateLine,
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, letterSpacing = 0.3.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                HeaderChip(
                    text = "注",
                    active = noteActive,
                    dense = compact,
                    onClick = onNote
                )
                Spacer(Modifier.width(if (compact) 5.dp else 6.dp))
                HeaderChip(
                    text = if (compact) "忆" else "记忆",
                    active = false,
                    dense = compact,
                    onClick = onMemory
                )
                Spacer(Modifier.width(if (compact) 5.dp else 6.dp))
                HeaderChip(
                    text = if (compact) "势" else "趋势",
                    active = false,
                    dense = compact,
                    onClick = onTrend
                )
                Spacer(Modifier.width(if (compact) 5.dp else 6.dp))
                // 百分比本身就是信息：不用点开就知道这一轮花了多少上下文
                ContextChip(report, dense = compact) { onContext() }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
        }
    }
}

/**
 * 顶栏胶囊。
 *
 * 收窄档只改内边距与字号，不改可点区域的高度——手指点不准比排版难看更烦。
 */
@Composable
private fun HeaderChip(text: String, active: Boolean, dense: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(press, pressedScale = 0.93f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Ink.Gold.copy(alpha = 0.14f) else Ink.Surface.copy(alpha = 0.75f))
            .border(
                1.dp,
                if (active) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                RoundedCornerShape(999.dp)
            )
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = if (dense) 8.dp else 10.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = if (dense) 10.sp else 10.5.sp,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                color = if (active) Ink.Gold else Ink.TextDim
            )
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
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
                    if (m.card != null) {
                        Spacer(Modifier.height(9.dp))
                        // 自定义数值的名字只在角色卡上，状态卡自己不知道 key 叫什么。
                        // 群聊里说话的人可能不是会话主角，优先按这条消息的说话人取。
                        val speaker = m.speakerId?.let { vm.store.character(it) } ?: character
                        StateCardView(m.card, speaker?.stats.orEmpty())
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
private fun StateCardView(card: StateCard, stats: List<StatDef> = emptyList()) {
    GlassCard(Modifier.fillMaxWidth(), color = Ink.Card, corner = 18, borderColor = Ink.LineSoft) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold))
                Spacer(Modifier.width(6.dp))
                Label("状态变化", Ink.Gold)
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
                        "她没说出口：${card.thought}",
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
                    vm.streamingText.ifBlank { "…" } + "▍",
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

/**
 * 技能面板。
 *
 * 只做三件事：勾选（写进当前会话）、上传 zip、删自己传的。技能正文在这里不显示全文，
 * 只显示字数和描述——用户要确认的是「带了哪几个」，不是逐字校对。
 */
@Composable
private fun SkillSheet(
    vm: AppViewModel,
    chatId: String,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chat = data.chats.find { it.id == chatId }
    val enabled = chat?.enabledSkills.orEmpty().toSet()
    var deleting by remember { mutableStateOf<SkillItem?>(null) }
    var detail by remember { mutableStateOf<SkillItem?>(null) }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(Ink.Bar)
                    .clickable { }
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .width(34.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Ink.Line)
                        .align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("技能", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Text))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "只对当前会话生效",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "完成",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold),
                        modifier = Modifier.clickable { onDismiss() }.padding(6.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "勾选的技能会原文放在系统提示最前面，一个字都不改。字越多越挤占上下文，长技能建议单独开一个会话。",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 17.sp)
                )
                Spacer(Modifier.height(10.dp))

                if (!vm.cloud.loggedIn) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            "先登录云账号，才能下载你上传的技能",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                        )
                    }
                } else if (vm.skillsLoading && vm.skills.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("加载中…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
                    }
                } else if (vm.skills.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("还没有技能", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "把 Claude 的 skill 打包成 zip 传上来",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                        }
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        items(vm.skills, key = { it.id }) { s ->
                            val on = s.id in enabled
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { vm.toggleSkill(chatId, s.id) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (on) Ink.Gold else Color.Transparent)
                                        .border(1.dp, if (on) Ink.Gold else Ink.Line, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (on) {
                                        Text(
                                            "✓",
                                            style = TextStyle(fontSize = 11.sp, color = Ink.OnGold, fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        s.name,
                                        style = TextStyle(
                                            fontFamily = Body,
                                            fontSize = 14.sp,
                                            color = if (on) Ink.Text else Ink.TextDim
                                        ),
                                        maxLines = 1
                                    )
                                    if (s.summary.isNotBlank()) {
                                        Text(
                                            s.summary,
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                            maxLines = 1
                                        )
                                    }
                                }
                                val total = if (s.size > 0) s.size else s.body.length.toLong()
                                Text(
                                    buildString {
                                        append(total)
                                        append(" 字")
                                        val n = s.files.count { it.kind != "manual" && it.text.isNotBlank() }
                                        if (n > 0) append(" · $n 份")
                                        if (total > 20000) append(" · 偏长")
                                    },
                                    style = TextStyle(
                                        fontFamily = Body, fontSize = 10.sp,
                                        color = if (total > 20000) Ink.Rose.copy(alpha = 0.85f) else Ink.TextFaint
                                    )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "详情",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Gold.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .clickable { detail = s }
                                        .padding(horizontal = 3.dp, vertical = 6.dp)
                                )
                                if (s.mine) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "删",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose.copy(alpha = 0.8f)),
                                        modifier = Modifier
                                            .clickable { deleting = s }
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft.copy(alpha = 0.5f)))
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink.SurfaceHi)
                            .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                            .clickable(enabled = vm.cloud.loggedIn && !busy) { onPickFile() }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "＋ 上传 skill（zip）",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = if (vm.cloud.loggedIn) Ink.Gold else Ink.TextFaint)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "刷新",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                        modifier = Modifier
                            .clickable(enabled = !vm.skillsLoading) {
                                busy = true
                                vm.refreshSkills(quiet = false)
                                busy = false
                            }
                            .padding(8.dp)
                    )
                }
            }
        }
    }

    detail?.let { item ->
        SkillDetailDialog(item) { detail = null }
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Ink.SurfaceHi,
            title = { Text("删掉「${target.name}」？", fontFamily = Display, color = Ink.Text) },
            text = {
                Text(
                    "云端和本地都会删掉，正在启用它的会话下次也不再生效。",
                    fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.deleteSkill(target.id) { _, _ -> }
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消", color = Ink.TextDim) }
            }
        )
    }
}

/** 上传前的确认：名称、描述、字数、正文开头。正文本身不会被改写。 */
@Composable
private fun UploadSkillDialog(
    parsed: SkillZip.Parsed,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Ink.SurfaceHi)
                    .padding(18.dp)
            ) {
                Text("上传技能", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(10.dp))
                Text(parsed.name, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Gold))
                if (parsed.summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        parsed.summary,
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    buildString {
                        append(parsed.chars)
                        append(" 字 · 正文原样保存")
                        if (parsed.files.isNotEmpty()) append("，另带 ${parsed.files.size} 份附件")
                        if (parsed.chars > 20000) append("。整包会全部拼进提示词，这个长度多数模型装不下")
                    },
                    style = TextStyle(
                        fontFamily = Body, fontSize = 10.5.sp,
                        color = if (parsed.chars > 20000) Ink.Rose.copy(alpha = 0.85f) else Ink.TextFaint,
                        lineHeight = 16.sp
                    )
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Ink.Surface)
                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        parsed.body.take(1200) + if (parsed.body.length > 1200) "\n…" else "",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 17.sp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消", color = Ink.TextDim) }
                    TextButton(onClick = onConfirm) { Text("上传", color = Ink.Gold) }
                }
            }
        }
    }
}

/**
 * 技能详情：正文之外的东西都在这里——附件清单和安装说明。
 *
 * 安装说明只给人看，不进提示词；附件则相反，是会被整份拼进去的，所以这里把
 * 每份的字数标出来，用户能提前知道勾上它要付多少上下文。
 */
@Composable
private fun SkillDetailDialog(skill: SkillItem, onDismiss: () -> Unit) {
    val attachments = skill.files.filter { it.kind != "manual" && it.text.isNotBlank() }
    val manual = skill.files.firstOrNull { it.kind == "manual" && it.text.isNotBlank() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { onDismiss() }
                .padding(horizontal = 18.dp, vertical = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Ink.SurfaceHi)
                    .clickable { }
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(skill.name, style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                        if (skill.summary.isNotBlank()) {
                            Text(
                                skill.summary,
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim),
                                maxLines = 2
                            )
                        }
                    }
                    Text(
                        "关闭",
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold),
                        modifier = Modifier.clickable { onDismiss() }.padding(6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "正文 ${skill.body.length} 字 · ${attachments.size} 份附件共 ${attachments.sumOf { it.text.length }} 字 · 启用后全部拼进提示词",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                )
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                LazyColumn(Modifier.weight(1f).padding(top = 10.dp)) {
                    if (attachments.isEmpty()) {
                        item {
                            Text(
                                "这个技能没有附件，只有 SKILL.md 正文。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                        }
                    } else {
                        items(attachments, key = { it.path }) { f ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (f.kind == "script") "脚本" else "参考",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Ink.SurfaceMax)
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    f.path,
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${f.text.length} 字",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                    }
                    if (manual != null) {
                        item {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "安装说明",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text)
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink.Surface)
                                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                Text(
                                    manual.text,
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
