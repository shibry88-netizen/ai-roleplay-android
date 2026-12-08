package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.StaggerIn
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.Pill
import com.airoleplay.app.ui.components.Portrait
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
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
    onOpenCloud: () -> Unit = {}
) {
    val data by vm.data.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("characters") }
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "境",
                            style = TextStyle(fontFamily = Display, fontSize = 46.sp, color = Ink.Text, letterSpacing = 4.sp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Label("JING · 角色扮演")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // 登录状态就摆在首页右上角：没登录时它自己就是入口
                        val loggedIn = vm.cloud.loggedIn
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (loggedIn) Ink.Gold.copy(alpha = 0.10f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (loggedIn) Ink.Gold.copy(alpha = 0.42f) else Ink.Line,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { onOpenCloud() }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CloudGlyph(if (loggedIn) Ink.Gold else Ink.TextDim, Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (loggedIn) "云端" else "登录",
                                style = TextStyle(
                                    fontFamily = Body,
                                    fontSize = 11.sp,
                                    color = if (loggedIn) Ink.Gold else Ink.TextDim
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .border(1.dp, Ink.Line, CircleShape)
                                .clickable { onOpenSettings() },
                            contentAlignment = Alignment.Center
                        ) {
                            com.airoleplay.app.ui.components.NavGlyph(
                                com.airoleplay.app.ui.components.NavKind.Settings,
                                Ink.TextDim
                            )
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    "$greeting，",
                    style = TextStyle(fontFamily = Display, fontSize = 26.sp, color = Ink.Text)
                )
                Text(
                    "今晚想和谁待一会儿？",
                    style = TextStyle(fontFamily = Display, fontSize = 26.sp, color = Ink.TextDim)
                )
                Spacer(Modifier.height(6.dp))
                Text(dateText, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint))
                Spacer(Modifier.height(20.dp))
            }

            if (latestChat != null) {
                item {
                    ContinueCard(vm, latestChat, onClick = { onOpenChat(latestChat.id) })
                    Spacer(Modifier.height(26.dp))
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        Pill("人物 ${data.characters.size}", tab == "characters", { tab = "characters" })
                        Pill("多人 ${data.groups.size}", tab == "groups", { tab = "groups" })
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                            .clickable { if (tab == "characters") onNewCharacter() else onNewGroup() }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "＋ 新建",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            if (tab == "characters") {
                itemsIndexed(data.characters, key = { _, c -> c.id }) { i, c ->
                    // 依次淡上来，像一叠卡片被摊开；只在前几项错开，后面的直接出现
                    StaggerIn(i) {
                        // 卡片上的数字是「玩到哪了」，取最近一份存档；没玩过就显示模板初始状态
                        val latest = data.saves.filter { it.ownerId == c.id }.maxByOrNull { it.updatedAt }
                        CharacterRow(c, latest?.state, onClick = { onOpenCharacter(c.id) })
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item {
                    Spacer(Modifier.height(2.dp))
                    DashedAdd("新建角色", "从模板开始，或者从一张白纸") { onNewCharacter() }
                }
            } else {
                items(data.groups, key = { it.id }) { g ->
                    GroupRow(vm, g, onClick = { onOpenGroup(g.id) })
                    Spacer(Modifier.height(10.dp))
                }
                item {
                    Spacer(Modifier.height(2.dp))
                    DashedAdd("新建多人", "把几个角色放进同一个房间") { onNewGroup() }
                }
            }

            item {
                Spacer(Modifier.height(30.dp))
                SectionTitle(
                    "世界",
                    "他们生活的地方",
                    trailing = {
                        Text(
                            "全部 →",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                            modifier = Modifier.clickable { onOpenWorlds() }
                        )
                    }
                )
                Spacer(Modifier.height(12.dp))
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(data.worlds, key = { it.id }) { w ->
                        WorldCard(w) { onOpenWorlds() }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CloudGlyph(color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.26f, h * 0.78f)
            cubicTo(w * 0.05f, h * 0.78f, w * 0.04f, h * 0.48f, w * 0.24f, h * 0.48f)
            cubicTo(w * 0.28f, h * 0.20f, w * 0.62f, h * 0.14f, w * 0.68f, h * 0.42f)
            cubicTo(w * 0.90f, h * 0.36f, w * 1.00f, h * 0.62f, w * 0.86f, h * 0.78f)
            close()
        }
        drawPath(
            p,
            color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 1.4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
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

    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable { onClick() }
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
                    Brush.verticalGradient(
                        listOf(Color(0x66000000), Color(0xE607070A))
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
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ink.Glass)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        "上次未完",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Color.White, letterSpacing = 1.sp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(time, style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Color(0x99FFFFFF)))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Avatar(emoji, avatar, accent, 48)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = TextStyle(fontFamily = Display, fontSize = 24.sp, color = Color.White)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        last,
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Color(0xB3FFFFFF)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("继续 →", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.GoldBright))
            }
        }
    }
}

@Composable
private fun CharacterRow(c: Character, played: CharState?, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(c.emoji, c.avatar, c.accent, Modifier.size(58.dp), corner = 16)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.name,
                        style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text)
                    )
                    if (c.builtIn) {
                        Spacer(Modifier.width(7.dp))
                        Text("◈", style = TextStyle(fontSize = 9.sp, color = Ink.GoldDeep))
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    c.tagline,
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val st = played ?: c.state
                    MiniStat("m", st.m, Ink.Gold)
                    Spacer(Modifier.width(10.dp))
                    MiniStat("d", st.d, Color(0xFFB08B6A))
                    Spacer(Modifier.width(10.dp))
                    MiniStat("de", st.de, Color(0xFF9A7E9E))
                    if (played == null) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "未开始",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Text("›", style = TextStyle(fontSize = 22.sp, color = Ink.TextFaint, fontFamily = Display))
        }
    }
}

@Composable
private fun MiniStat(code: String, value: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(
            "$code $value",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
        )
    }
}

@Composable
private fun GroupRow(vm: AppViewModel, g: GroupChat, onClick: () -> Unit) {
    val members = g.memberIds.mapNotNull { vm.store.character(it) }
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp)) {
                members.take(3).forEachIndexed { i, m ->
                    Box(
                        Modifier
                            .offset(x = (i * 14).dp, y = (i * 6).dp)
                    ) {
                        Avatar(m.emoji, m.avatar, m.accent, 40)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(3.dp))
                Text(
                    members.joinToString("、") { it.name },
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${g.memberIds.size} 位角色 · 共享状态",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                )
            }
            Text("›", style = TextStyle(fontSize = 22.sp, color = Ink.TextFaint, fontFamily = Display))
        }
    }
}

@Composable
private fun DashedAdd(title: String, subtitle: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("＋", style = TextStyle(fontSize = 18.sp, color = Ink.Gold))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
                Text(subtitle, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
            }
        }
    }
}

@Composable
private fun WorldCard(w: World, onClick: () -> Unit) {
    Box(
        Modifier
            .width(158.dp)
            .height(104.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(accentOf(w.accent)))
            .clickable { onClick() }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xCC07070A))))
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(13.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Text(w.emoji, style = TextStyle(fontSize = 22.sp))
            Spacer(Modifier.height(6.dp))
            Text(
                w.name,
                style = TextStyle(fontFamily = Display, fontSize = 15.sp, color = Color.White),
                maxLines = 1
            )
            Text(
                w.desc,
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Color(0x99FFFFFF)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
