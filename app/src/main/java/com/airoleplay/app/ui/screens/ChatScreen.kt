package com.airoleplay.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.DeltaText
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import java.io.File

@Composable
fun ChatScreen(
    vm: AppViewModel,
    chatId: String,
    onBack: () -> Unit,
    onMemory: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chat = data.chats.find { it.id == chatId }
    // 对话里显示的人设和进度都取自存档快照，不是模板 —— 模板改了不该动这一局
    val save = chat?.saveId?.let { sid -> data.saves.find { it.id == sid } }
    val character = chat?.let { c -> save?.character(c.ownerId) ?: data.characters.find { it.id == c.ownerId } }
    val group = chat?.let { c -> save?.group ?: data.groups.find { it.id == c.ownerId } }
    var input by remember(chatId) { mutableStateOf("") }
    var viewing by remember(chatId) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(chatId) {
        vm.openChat(chatId)
        vm.takePendingInput()?.let { input = it }
    }
    BackHandler {
        vm.stopGenerating()
        vm.stopImaging()
        onBack()
    }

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
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            ChatHeader(
                character = character,
                group = group,
                ownerName = character?.name ?: group?.name ?: chat.ownerName,
                stateLine = vm.stateSummary(save?.state ?: character?.state ?: group?.state ?: com.airoleplay.app.data.CharState()),
                onBack = onBack,
                onMemory = onMemory
            )

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                items(messages, key = { it.id }) { m ->
                    MessageRow(vm, m, character, group) { viewing = it }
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
                    item { DevelopingRow(character, group) }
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

            InputBar(
                value = input,
                onChange = { input = it },
                generating = vm.generating,
                imaging = vm.imaging,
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
    stateLine: String,
    onBack: () -> Unit,
    onMemory: () -> Unit
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(1.dp, Ink.Line, CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Text("‹", style = TextStyle(fontSize = 23.sp, color = Ink.Text, fontFamily = Display))
            }
            Spacer(Modifier.width(12.dp))
            Avatar(
                emoji = character?.emoji ?: "✦",
                avatar = character?.avatar,
                accent = character?.accent ?: 1,
                size = 36
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ownerName,
                    style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text),
                    maxLines = 1
                )
                Text(
                    stateLine,
                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint, letterSpacing = 0.3.sp),
                    maxLines = 1
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                    .clickable { onMemory() }
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text("记忆", style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
    }
}

@Composable
private fun MessageRow(
    vm: AppViewModel,
    m: ChatMessage,
    character: Character?,
    group: GroupChat?,
    onOpenImage: (String) -> Unit
) {
    val isUser = m.role == "user"
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        if (!isUser && m.image != null) {
            val speaker = m.speakerId?.let { vm.store.character(it) } ?: character
            ImageBubble(speaker, m.speakerName, m.image, onOpenImage)
        } else if (isUser) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier
                        .widthIn(max = 300.dp)
                        .clip(RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp))
                        .background(Ink.SurfaceHi)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        m.text,
                        style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, lineHeight = 22.sp)
                    )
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
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                            .then(if (failed) Modifier.clickable { vm.retryLast() } else Modifier)
                            .background(if (failed) Color(0x1ACE7C6C) else Ink.Bubble)
                            .border(
                                1.dp,
                                if (failed) Color(0x55CE7C6C) else Ink.LineSoft,
                                RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Column {
                            Text(
                                // 错误信息原样显示：走 formatMessage 会把 pattern 里的 *
                                // 当成斜体标记吃掉，用户看到的报错就失真了
                                if (failed) AnnotatedString(m.text) else formatMessage(m.text),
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
                    if (m.card != null) {
                        Spacer(Modifier.height(9.dp))
                        StateCardView(m.card)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageBubble(speaker: Character?, name: String?, path: String, onOpen: (String) -> Unit) {
    val shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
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
private fun DevelopingRow(character: Character?, group: GroupChat?) {
    val transition = rememberInfiniteTransition(label = "developing")
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "glow"
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 28, Modifier.padding(top = 3.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (group != null) "正在显影…" else "${character?.name ?: "她"}正在显影…",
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
                Text("◌", style = TextStyle(fontSize = 20.sp, color = Ink.Gold.copy(alpha = glow)))
            }
        }
    }
}

@Composable
private fun StateCardView(card: StateCard) {
    GlassCard(Modifier.fillMaxWidth(), color = Ink.Card, corner = 16) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("状态变化", Ink.GoldDeep)
                Spacer(Modifier.weight(1f))
                if (card.reason.isNotBlank()) {
                    Text(
                        card.reason,
                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(170.dp)
                    )
                }
            }
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth()) {
                CardStat("m", "心情", card.m, card.dm, Modifier.weight(1f))
                CardStat("d", "依赖", card.d, card.dd, Modifier.weight(1f))
                CardStat("de", "开发", card.de, card.dde, Modifier.weight(1f))
                CardStat("shame", "羞耻", card.shame, card.dshame, Modifier.weight(1f))
            }
            if (card.thought.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "她没说出口：${card.thought}",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                )
            }
        }
    }
}

@Composable
private fun CardStat(code: String, name: String, value: Int, delta: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(code, style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint, letterSpacing = 0.4.sp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value.toString(),
                style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.Text)
            )
            Spacer(Modifier.width(4.dp))
            DeltaText(delta)
        }
        Text(name, style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint))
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

@Composable
private fun InputBar(
    value: String,
    onChange: (String) -> Unit,
    generating: Boolean,
    imaging: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onImage: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Ink.Bar)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (imaging) Ink.SurfaceMax else Ink.SurfaceHi)
                    .border(1.dp, if (imaging) Ink.Gold.copy(alpha = 0.4f) else Ink.Line, CircleShape)
                    .clickable(enabled = !imaging && !generating) { onImage() },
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
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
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
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(9.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (generating) Ink.SurfaceMax else if (value.isBlank()) Ink.SurfaceHi else Ink.Gold)
                    .clickable { if (generating) onStop() else onSend() },
                contentAlignment = Alignment.Center
            ) {
                if (generating) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(Ink.Text))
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
