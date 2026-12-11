package com.airoleplay.app.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.airoleplay.app.data.Character
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.Portrait
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.StateBars
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun CharacterScreen(
    vm: AppViewModel,
    id: String,
    onBack: () -> Unit,
    onChat: (String) -> Unit,
    onEdit: () -> Unit,
    onMemory: () -> Unit,
    onHistory: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val character = data.characters.find { it.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val saves = remember(data.saves, id) { data.saves.filter { it.ownerId == id }.sortedByDescending { it.updatedAt } }
    val chats = remember(data.chats, id) { data.chats.filter { it.ownerId == id }.sortedByDescending { it.updatedAt } }
    val memories = remember(data.memories, id) { data.memories.filter { it.ownerId == id } }

    if (character == null) {
        Backdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
                Text("角色不存在", style = TextStyle(fontFamily = Display, fontSize = 24.sp, color = Ink.Text))
                Spacer(Modifier.height(12.dp))
                GhostButton("返回", Modifier.width(120.dp)) { onBack() }
            }
        }
        return
    }

    Backdrop {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 44.dp)
        ) {
            item { Hero(character, onBack) }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            "开始对话",
                            Modifier.weight(1f)
                        ) {
                            if (saves.isEmpty()) {
                                val chatId = vm.startChat(character.id, character.name, null)
                                if (chatId.isNotBlank()) onChat(chatId)
                            } else {
                                picking = true
                            }
                        }
                        Box(Modifier.width(96.dp)) {
                            GhostButton("编辑") { onEdit() }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallAction("记忆 ${memories.size}") { onMemory() }
                        SmallAction("对话 ${chats.size}") { onHistory() }
                        Spacer(Modifier.weight(1f))
                        SmallAction("删除", danger = true) { confirmDelete = true }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }

            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label("模板初始状态", Ink.Gold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "新开存档时从这里开始",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            StateBars(character.state)
                        }
                    }
                    Spacer(Modifier.height(24.dp))

                    if (saves.isNotEmpty()) {
                        Label("存档 ${saves.size}", Ink.GoldDeep)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "你和她的进度存在这里。改模板不会动它们，除非保存时选「一起改」。",
                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                        )
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            saves.forEach { sv ->
                                val n = data.chats.count { it.saveId == sv.id }
                                GlassCard(
                                    Modifier.fillMaxWidth(),
                                    corner = Ink.radiusField,
                                    borderColor = Ink.LineSoft,
                                    onClick = {
                                        val chatId = vm.startChat(character.id, character.name, sv.id)
                                        if (chatId.isNotBlank()) onChat(chatId)
                                    }
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                sv.title,
                                                style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "m ${sv.state.m} · d ${sv.state.d} · de ${sv.state.de} · shame ${sv.state.shame} · $n 段对话",
                                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (sv.state.scene.isNotBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    sv.state.scene,
                                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Ink.Rose.copy(alpha = 0.10f))
                                                .clickable { vm.deleteSave(sv.id) }
                                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                "删除",
                                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose, fontWeight = FontWeight.Medium)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            if (character.desc.isNotBlank()) {
                item { TextBlock("角色描述", character.desc) }
            }
            if (character.persona.isNotBlank()) {
                item { TextBlock("性格", character.persona) }
            }
            if (character.scenario.isNotBlank()) {
                item { TextBlock("场景", character.scenario) }
            }
            if (character.greeting.isNotBlank()) {
                item { TextBlock("开场白", character.greeting, quote = true) }
            }
            if (character.example.isNotBlank()) {
                item { TextBlock("对话示例", character.example) }
            }
            if (character.supplement.isNotBlank()) {
                item { TextBlock("补充设定", character.supplement) }
            }

            item {
                val worlds = character.worldRefs.mapNotNull { ref -> data.worlds.find { it.id == ref } }
                if (worlds.isNotEmpty()) {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Spacer(Modifier.height(6.dp))
                        Label("世界书引用")
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            worlds.take(3).forEach { w ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Ink.Surface)
                                        .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        "${w.emoji} ${w.name}",
                                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, fontWeight = FontWeight.Medium)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            if (character.quickReplies.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Label("快捷回复")
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            character.quickReplies.forEach { q ->
                                GlassCard(
                                    Modifier.fillMaxWidth(),
                                    corner = Ink.radiusField,
                                    borderColor = Ink.LineSoft,
                                    onClick = {
                                        val chatId = vm.startChat(character.id, character.name, saves.firstOrNull()?.id)
                                        if (chatId.isNotBlank()) {
                                            vm.queueInput(q)
                                            onChat(chatId)
                                        }
                                    }
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(q, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim), modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        Text("→", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            if (chats.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("最近的对话")
                            Spacer(Modifier.weight(1f))
                            Text(
                                "全部 →",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold, fontWeight = FontWeight.Medium),
                                modifier = Modifier.clickable { onHistory() }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                chats.take(3).forEachIndexed { idx, c ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { onChat(c.id) }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                c.title,
                                                style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                c.messages.lastOrNull()?.text?.replace("\n", " ") ?: "空白",
                                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            vm.timeLabel(c.updatedAt),
                                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                        )
                                    }
                                    if (idx < chats.take(3).lastIndex) {
                                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (picking) {
        SavePickerDialog(
            vm = vm,
            ownerId = character.id,
            ownerName = character.name,
            saves = saves,
            onPick = { sid ->
                picking = false
                val chatId = vm.startChat(character.id, character.name, sid)
                if (chatId.isNotBlank()) onChat(chatId)
            },
            onDismiss = { picking = false }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Ink.SurfaceHi,
            titleContentColor = Ink.Text,
            textContentColor = Ink.TextDim,
            title = { Text("删除这个角色？", fontFamily = Display) },
            text = { Text("角色、她的对话和记忆都会被移除，无法恢复。", fontFamily = Body, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteCharacter(character.id)
                    onBack()
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消", color = Ink.TextDim) }
            }
        )
    }
}

@Composable
private fun Hero(c: Character, onBack: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(386.dp)
    ) {
        Portrait(c.emoji, c.avatar, c.accent, Modifier.fillMaxSize(), corner = 0, emojiSize = 92)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x5C000000),
                        0.42f to Color(0x2B000000),
                        0.76f to Color(0xE807070A),
                        1f to Ink.Bg
                    )
                )
        )
        val backPress = remember { MutableInteractionSource() }
        Box(
            Modifier
                .statusBarsPadding()
                .padding(start = 16.dp, top = 8.dp)
                .size(40.dp)
                .pressScale(backPress, pressedScale = 0.92f)
                .clip(CircleShape)
                .background(Color(0x66000000))
                .border(1.dp, Color(0x40FFFFFF), CircleShape)
                .clickable(interactionSource = backPress, indication = null) { onBack() },
            contentAlignment = Alignment.Center
        ) {
            Text("‹", style = TextStyle(fontSize = 24.sp, color = Color.White, fontFamily = Display))
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Text(
                c.name,
                style = TextStyle(fontFamily = Display, fontSize = 36.sp, fontWeight = FontWeight.Medium, color = Color.White, letterSpacing = 1.sp)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                c.tagline,
                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Color(0xD9FFFFFF))
            )
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StatChip("m", c.state.m, Ink.GoldBright)
                StatChip("d", c.state.d, Color(0xFFD6AE87))
                StatChip("de", c.state.de, Color(0xFFC9A8CF))
                StatChip("shame", c.state.shame, Color(0xFFA9C2DF))
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "模板初始状态",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Color(0x99FFFFFF))
            )
        }
    }
}

@Composable
private fun StatChip(code: String, value: Int, dot: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x45000000))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(4.5.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(5.dp))
        Text(code, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = dot, letterSpacing = 0.4.sp))
        Spacer(Modifier.width(4.dp))
        Text(value.toString(), style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun SmallAction(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(press, pressedScale = 0.94f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (danger) Ink.Rose.copy(alpha = 0.10f) else Ink.Surface)
            .border(
                1.dp,
                if (danger) Ink.Rose.copy(alpha = 0.35f) else Ink.Line,
                RoundedCornerShape(999.dp)
            )
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.5.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (danger) Ink.Rose else Ink.TextDim
            )
        )
    }
}

@Composable
private fun TextBlock(title: String, body: String, quote: Boolean = false) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Label(title)
        Spacer(Modifier.height(8.dp))
        if (quote) {
            GlassCard(Modifier.fillMaxWidth(), color = Ink.SurfaceHi, borderColor = Ink.Gold.copy(alpha = 0.28f)) {
                Row(Modifier.padding(14.dp)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(Ink.Gold)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        body,
                        style = TextStyle(
                            fontFamily = Display,
                            fontSize = 14.5.sp,
                            lineHeight = 24.sp,
                            color = Ink.Text
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            GlassCard(Modifier.fillMaxWidth(), color = Ink.Surface.copy(alpha = 0.78f), borderColor = Ink.LineSoft) {
                Text(
                    body,
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 13.sp,
                        lineHeight = 22.sp,
                        color = Ink.TextDim
                    ),
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
