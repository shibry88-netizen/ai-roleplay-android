package com.airoleplay.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.World
import com.airoleplay.app.domain.GameplayFlow
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.DashedCard
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingSegmentedControl
import com.airoleplay.app.ui.components.NavGlyph
import com.airoleplay.app.ui.components.NavKind
import com.airoleplay.app.ui.components.Portrait
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.components.StaggerIn
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingSize
import com.airoleplay.app.ui.theme.JingSpace
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onOpenCharacter: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenWorlds: () -> Unit,
    onOpenSettings: () -> Unit,
    onNewCharacter: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenCloud: () -> Unit = {},
    /** 玩法/模板相关入口跳到模板页对应 tab。 */
    onOpenTemplates: (String) -> Unit = {}
) {
    val data by vm.data.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(TemplateKinds.SINGLE) }
    val activeTab = if (tab in TemplateKinds.ALL) tab else TemplateKinds.SINGLE
    val singleChars = data.characters.filter { it.gameplay == null }
    val gameplayChars = data.characters.filter { it.gameplay != null }
    val stagedPlayGroups = data.groups.filter { it.gameplay?.stages?.isNotEmpty() == true }
    val duoGroups = data.groups.filter { it.gameplay == null && it.memberIds.size == 2 }
    val groupChats = data.groups.filter { it.gameplay == null && it.memberIds.size >= 3 }
    val latestChat = remember(data.chats) { data.chats.maxByOrNull { it.updatedAt } }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 0..4 -> "深夜好"
        in 5..10 -> "早安"
        in 11..13 -> "午安"
        in 14..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }
    val dateText = SimpleDateFormat("M 月 d 日 · EEEE", Locale.CHINA).format(Date())

    Backdrop {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = JingSpace.xl, vertical = JingSpace.md)
        ) {
            // ── 1. 紧凑顶栏：品牌标识 + 问候日期合并在一屏上方，把首屏留给继续对话与角色 ──
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "境",
                                style = TextStyle(
                                    fontFamily = Display,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Ink.Text,
                                    letterSpacing = 2.sp
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                greeting,
                                style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = Ink.TextDim)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            dateText,
                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val loggedIn = vm.cloud.loggedIn
                        val cloudPress = remember { MutableInteractionSource() }
                        Row(
                            Modifier
                                .pressScale(cloudPress, pressedScale = 0.94f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (loggedIn) Ink.Gold.copy(alpha = 0.12f) else Ink.Surface.copy(alpha = 0.85f))
                                .border(
                                    1.dp,
                                    if (loggedIn) Ink.Gold.copy(alpha = 0.45f) else Ink.Line,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable(interactionSource = cloudPress, indication = null) { onOpenCloud() }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CloudGlyph(if (loggedIn) Ink.Gold else Ink.TextDim, Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (loggedIn) "云端" else "登录",
                                style = TextStyle(
                                    fontFamily = Body,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (loggedIn) Ink.Gold else Ink.TextDim
                                ),
                                maxLines = 1
                            )
                            if (loggedIn) {
                                Spacer(Modifier.width(5.dp))
                                Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Sage))
                            }
                        }
                        Spacer(Modifier.width(JingSpace.sm))
                        val settingsPress = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .size(JingSize.iconBtn)
                                .pressScale(settingsPress, pressedScale = 0.92f)
                                .clip(CircleShape)
                                .background(Ink.Surface.copy(alpha = 0.85f))
                                .border(1.dp, Ink.Line, CircleShape)
                                .clickable(interactionSource = settingsPress, indication = null) { onOpenSettings() },
                            contentAlignment = Alignment.Center
                        ) {
                            NavGlyph(NavKind.Settings, Ink.TextDim)
                        }
                    }
                }
                Spacer(Modifier.height(JingSpace.lg))
            }

            // ── 2. 置顶继续对话卡片 ──
            if (latestChat != null) {
                item {
                    ContinueCard(vm, latestChat, onClick = { onOpenChat(latestChat.id) })
                    Spacer(Modifier.height(JingSpace.xxl))
                }
            }

            // ── 3. 角色 / 多人分段控制器 + 新建操作 ──
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    JingSegmentedControl(
                        items = listOf(
                            "单人 ${singleChars.size}",
                            "双人 ${duoGroups.size}",
                            "玩法 ${gameplayChars.size + stagedPlayGroups.size}",
                            "群聊 ${groupChats.size}"
                        ),
                        selectedIndex = TemplateKinds.ALL.indexOf(activeTab).coerceAtLeast(0),
                        onSelect = { tab = TemplateKinds.ALL[it] },
                        dense = true
                    )
                    Spacer(Modifier.weight(1f))
                    val addPress = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .pressScale(addPress, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold.copy(alpha = 0.12f))
                            .border(1.dp, Ink.Gold.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                            .clickable(interactionSource = addPress, indication = null) {
                                when (activeTab) {
                                    TemplateKinds.SINGLE -> onNewCharacter()
                                    TemplateKinds.GAMEPLAY -> onOpenTemplates(TemplateKinds.GAMEPLAY)
                                    else -> onNewGroup()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            if (activeTab == TemplateKinds.GAMEPLAY) "找玩法" else "＋ 新建",
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Ink.Gold
                            )
                        )
                    }
                }
                Spacer(Modifier.height(JingSpace.md))
            }

            // ── 4. 按 单人 / 双人 / 玩法 / 群聊 分区列表，四种不混排 ──
            val showChars = when (activeTab) {
                TemplateKinds.SINGLE -> singleChars
                TemplateKinds.GAMEPLAY -> gameplayChars
                else -> emptyList()
            }
            val showGroups = when (activeTab) {
                TemplateKinds.DUO -> duoGroups
                TemplateKinds.GROUP -> groupChats
                else -> emptyList()
            }
            if (activeTab == TemplateKinds.SINGLE || activeTab == TemplateKinds.GAMEPLAY) {
                itemsIndexed(showChars, key = { _, c -> c.id }) { i, c ->
                    StaggerIn(i) {
                        val latest = data.saves.filter { it.ownerId == c.id }.maxByOrNull { it.updatedAt }
                        CharacterRow(c, latest?.state, onClick = { onOpenCharacter(c.id) })
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (activeTab == TemplateKinds.GAMEPLAY) {
                    itemsIndexed(stagedPlayGroups, key = { _, g -> g.id }) { i, g ->
                        StaggerIn(i + showChars.size) {
                            GroupRow(vm, g, onClick = { onOpenGroup(g.id) })
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                item {
                    Spacer(Modifier.height(2.dp))
                    if (activeTab == TemplateKinds.SINGLE) {
                        DashedAdd("新建角色", "从模板开始，或者从一张白纸") { onNewCharacter() }
                    } else {
                        DashedAdd("从玩法模板开始", "去模板页的「玩法」栏挑一个带任务的角色或渐进玩法") {
                            onOpenTemplates(TemplateKinds.GAMEPLAY)
                        }
                    }
                }
            } else {
                itemsIndexed(showGroups, key = { _, g -> g.id }) { i, g ->
                    StaggerIn(i) {
                        GroupRow(vm, g, onClick = { onOpenGroup(g.id) })
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item {
                    Spacer(Modifier.height(2.dp))
                    if (activeTab == TemplateKinds.DUO) {
                        DashedAdd("新建双人", "你 + 两个 AI 角色同场") { onNewGroup() }
                    } else {
                        DashedAdd("新建群聊", "把三个以上角色放进同一个房间") { onNewGroup() }
                    }
                }
            }

            // ── 5. 世界书横向画廊 ──
            item {
                Spacer(Modifier.height(JingSpace.section))
                SectionTitle(
                    "世界",
                    "他们生活的地方",
                    trailing = {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onOpenWorlds() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "全部 →",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold, fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                )
                Spacer(Modifier.height(JingSpace.md))
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(data.worlds, key = { it.id }) { w ->
                        WorldCard(w) { onOpenWorlds() }
                    }
                }
                Spacer(Modifier.height(JingSpace.section))
            }
        }
    }
}

@Composable
private fun CloudGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.26f, h * 0.78f)
            cubicTo(w * 0.05f, h * 0.78f, w * 0.04f, h * 0.48f, w * 0.24f, h * 0.48f)
            cubicTo(w * 0.28f, h * 0.20f, w * 0.62f, h * 0.14f, w * 0.68f, h * 0.42f)
            cubicTo(w * 0.90f, h * 0.36f, w * 1.00f, h * 0.62f, w * 0.86f, h * 0.78f)
            close()
        }
        drawPath(
            p,
            color,
            style = Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun ContinueCard(vm: AppViewModel, chat: ChatSession, onClick: () -> Unit) {
    val name = vm.store.character(chat.ownerId)?.name ?: vm.store.group(chat.ownerId)?.name ?: chat.ownerName
    val emoji = vm.store.character(chat.ownerId)?.emoji ?: "✦"
    val avatar = vm.store.character(chat.ownerId)?.avatar
    val accent = vm.store.character(chat.ownerId)?.accent ?: 1
    val last = chat.messages.lastOrNull()?.text?.replace("\n", " ") ?: "还没有开始"
    val time = vm.timeLabel(chat.updatedAt)
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Ink.radiusCard.coerceAtLeast(22).dp)

    Box(
        Modifier
            .fillMaxWidth()
            .height(156.dp)
            .pressScale(press)
            .clip(shape)
            .border(1.dp, Ink.Glass.copy(alpha = 0.28f), shape)
            .clickable(interactionSource = press, indication = null) { onClick() }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(accentOf(accent)))
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Ink.GoldBright.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = 650f
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x4D000000),
                        0.45f to Color(0x8807070A),
                        1f to Color(0xEB07070A)
                    )
                )
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x3DFFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.GoldBright))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "上次未完",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Color.White, letterSpacing = 1.sp, fontWeight = FontWeight.Medium)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(time, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Color(0xB3FFFFFF)))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .border(1.5.dp, Ink.GoldBright.copy(alpha = 0.55f), CircleShape)
                        .padding(2.dp)
                ) {
                    Avatar(emoji, avatar, accent, 48)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = TextStyle(fontFamily = Display, fontSize = 23.sp, color = Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        last,
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Color(0xCCFFFFFF)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ink.Gold.copy(alpha = 0.24f))
                        .border(1.dp, Ink.GoldBright.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        "继续 →",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.GoldBright, fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

@Composable
private fun CharacterRow(c: Character, played: CharState?, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(c.emoji, c.avatar, c.accent, Modifier.size(60.dp), corner = 16)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.name,
                        style = TextStyle(fontFamily = Display, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink.Text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (c.builtIn) {
                        Spacer(Modifier.width(6.dp))
                        Text("◈", style = TextStyle(fontSize = 9.5.sp, color = Ink.Gold))
                    }
                    if (c.gameplay != null) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.Gold.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "玩法",
                                style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.Gold)
                            )
                        }
                    }
                    if (played == null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.SurfaceHi)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "未开始",
                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    c.tagline,
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val st = played ?: c.state
                    MiniStat("m", st.m, Ink.Gold)
                    MiniStat("d", st.d, Color(0xFFB58C68))
                    MiniStat("de", st.de, Color(0xFFA282A8))
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(JingSize.chevronBadge)
                    .clip(CircleShape)
                    .background(Ink.SurfaceHi.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Text("›", style = TextStyle(fontSize = 17.sp, color = Ink.TextDim, fontFamily = Display))
            }
        }
    }
}

@Composable
private fun MiniStat(code: String, value: Int, color: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.11f))
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(4.5.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(
            "$code $value",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextDim, fontWeight = FontWeight.Medium)
        )
    }
}

@Composable
private fun GroupRow(vm: AppViewModel, g: GroupChat, onClick: () -> Unit) {
    val roster = g.memberIds.mapNotNull { vm.store.character(it) }
    val stages = g.gameplay?.stages.orEmpty()
    val visible = if (stages.isNotEmpty()) {
        val unlocked = GameplayFlow.active(g.gameplay, roster.map { it.name }, 0).activeNames.toSet()
        roster.filter { it.name in unlocked }
    } else roster
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.dp)) {
                visible.take(3).forEachIndexed { i, m ->
                    Box(Modifier.offset(x = (i * 13).dp, y = (i * 6).dp)) {
                        Avatar(m.emoji, m.avatar, m.accent, 40)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = TextStyle(fontFamily = Display, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink.Text))
                Spacer(Modifier.height(3.dp))
                Text(
                    buildString {
                        append(visible.joinToString("、") { it.name })
                        if (stages.isNotEmpty() && roster.size > visible.size) {
                            append(" · 还有 ${roster.size - visible.size} 位待登场")
                        }
                    },
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ink.Gold.copy(alpha = 0.11f))
                        .padding(horizontal = 8.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        if (stages.isNotEmpty()) "渐进玩法 · ${stages.size} 个阶段" else "${g.memberIds.size} 位角色 · 共享状态",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Gold)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(JingSize.chevronBadge)
                    .clip(CircleShape)
                    .background(Ink.SurfaceHi.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Text("›", style = TextStyle(fontSize = 17.sp, color = Ink.TextDim, fontFamily = Display))
            }
        }
    }
}

@Composable
private fun DashedAdd(title: String, subtitle: String, onClick: () -> Unit) {
    DashedCard(
        modifier = Modifier.fillMaxWidth(),
        corner = Ink.radiusCard.coerceAtMost(20),
        borderColor = Ink.Line,
        onClick = onClick
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Ink.Gold.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Text("＋", style = TextStyle(fontSize = 15.sp, color = Ink.Gold, fontWeight = FontWeight.Medium))
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text(title, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text))
                Spacer(Modifier.height(1.dp))
                Text(subtitle, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
            }
        }
    }
}

@Composable
private fun WorldCard(w: World, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .width(166.dp)
            .height(112.dp)
            .pressScale(press)
            .clip(shape)
            .background(Brush.linearGradient(accentOf(w.accent)))
            .border(1.dp, Ink.Glass.copy(alpha = 0.24f), shape)
            .clickable(interactionSource = press, indication = null) { onClick() }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x1A000000),
                        0.55f to Color(0x7307070A),
                        1f to Color(0xDB07070A)
                    )
                )
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(w.emoji, style = TextStyle(fontSize = 22.sp))
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.GoldBright.copy(alpha = 0.7f)))
            }
            Column {
                Text(
                    w.name,
                    style = TextStyle(fontFamily = Display, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    w.desc,
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Color(0xB3FFFFFF)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
