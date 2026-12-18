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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.GameplayFlow
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.HLine
import com.airoleplay.app.ui.components.JingGroupCard
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.StateBars
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun GroupScreen(
    vm: AppViewModel,
    id: String,
    onBack: () -> Unit,
    onChat: (String) -> Unit,
    onEdit: () -> Unit,
    onMemory: () -> Unit,
    onHistory: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val group = data.groups.find { it.id == id }
    val members = group?.memberIds?.mapNotNull { mid -> data.characters.find { it.id == mid } }.orEmpty()
    val chats = data.chats.filter { it.ownerId == id }
    val saves = data.saves.filter { it.ownerId == id }.sortedByDescending { it.updatedAt }
    val stages = group?.gameplay?.stages.orEmpty()
    val staged = stages.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    if (group == null) {
        Backdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
                Text("多人对话不存在", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text))
                Spacer(Modifier.height(12.dp))
                GhostButton("返回", Modifier.width(120.dp)) { onBack() }
            }
        }
        return
    }

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 40.dp)
        ) {
            item {
                ScreenHeader(
                    if (staged) "渐进玩法" else "多人对话",
                    if (staged) "${members.size} 位角色 · ${stages.size} 个阶段" else "${members.size} 位角色 · 共享状态",
                    onBack
                )
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Box(
                        Modifier
                            .height(70.dp)
                            .width((((members.size.coerceAtMost(4) - 1).coerceAtLeast(0)) * 44 + 70).dp)
                    ) {
                        members.take(4).forEachIndexed { i, m ->
                            Box(
                                Modifier
                                    .offset(x = (i * 44).dp)
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(Ink.Bg)
                                    .padding(2.dp)
                            ) {
                                Avatar(m.emoji, m.avatar, m.accent, 66)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        group.name,
                        style = TextStyle(fontFamily = Display, fontSize = 34.sp, color = Ink.Text)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        group.desc.ifBlank { if (staged) "按阶段陆续认识新角色" else "他们被同一件事牵在一起" },
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(if (staged) "开始玩法" else "进入群聊", Modifier.weight(1f)) {
                            if (saves.isEmpty()) {
                                val chatId = vm.startChat(group.id, group.name, null)
                                if (chatId.isNotBlank()) onChat(chatId)
                            } else {
                                picking = true
                            }
                        }
                        Box(Modifier.width(92.dp)) { GhostButton("编辑") { onEdit() } }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChip("记忆") { onMemory() }
                        SmallChip("对话 ${chats.size}") { onHistory() }
                        Spacer(Modifier.weight(1f))
                        SmallChip("删除", danger = true) { confirmDelete = true }
                    }
                    if (stages.isNotEmpty()) {
                        Spacer(Modifier.height(22.dp))
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Label("渐进阶段")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    GameplayFlow.progressLabel(group?.gameplay, 0).ifBlank { "${stages.size} 个阶段" },
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.height(10.dp))
                                stages.forEachIndexed { idx, st ->
                                    if (idx > 0) {
                                        HLine(Modifier.padding(vertical = 9.dp))
                                    }
                                    Text(
                                        "第 ${idx + 1} 阶段" + if (st.title.isNotBlank()) " · ${st.title}" else "",
                                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink.Gold)
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        st.goal,
                                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text, lineHeight = 17.sp)
                                    )
                                    if (st.cast.isNotEmpty()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            "本阶段新登场：${st.cast.joinToString("、")} · 最多 ${st.rounds} 轮",
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label("模板初始状态")
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "新开存档时从这里开始",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            StateBars(group.state)
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    JingGroupCard("成员", "${members.size} 位角色") {
                        members.forEachIndexed { idx, m ->
                            if (idx > 0) HLine(Modifier.padding(horizontal = 14.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(m.emoji, m.avatar, m.accent, 40)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        m.name,
                                        style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        m.tagline,
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Ink.SurfaceHi)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text("m ${m.state.m}", style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextDim))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }

    if (picking) {
        SavePickerDialog(
            vm = vm,
            ownerId = group.id,
            ownerName = group.name,
            saves = saves,
            onPick = { sid ->
                picking = false
                val chatId = vm.startChat(group.id, group.name, sid)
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
            title = { Text("删除这个多人对话？", fontFamily = Display) },
            text = { Text("群聊记录会被移除，角色本身不受影响。", fontFamily = Body, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteGroup(group.id)
                    onBack()
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}

@Composable
private fun SmallChip(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(press, pressedScale = 0.94f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (danger) Ink.Rose.copy(alpha = 0.12f) else Ink.Surface)
            .border(
                1.dp,
                if (danger) Ink.Rose.copy(alpha = 0.35f) else Ink.LineSoft,
                RoundedCornerShape(999.dp)
            )
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = if (danger) Ink.Rose else Ink.TextDim))
    }
}

@Composable
fun GroupEditScreen(vm: AppViewModel, id: String?, onBack: () -> Unit, onSaved: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val existing = id?.let { gid -> data.groups.find { it.id == gid } }
    val isNew = existing == null
    var name by remember(id) { mutableStateOf(existing?.name ?: "") }
    var desc by remember(id) { mutableStateOf(existing?.desc ?: "") }
    var selected by remember(id) { mutableStateOf(existing?.memberIds?.toSet() ?: emptySet()) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
            ScreenHeader(
                title = if (isNew) "新建多人" else "编辑多人",
                subtitle = "${selected.size} 位成员",
                onBack = onBack,
                trailing = {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable {
                                if (name.isBlank()) { vm.say("给它一个名字"); return@clickable }
                                if (selected.size < 2) { vm.say("至少选两位角色"); return@clickable }
                                val g = (existing ?: GroupChat(
                                    id = newId("g_"),
                                    name = name,
                                    createdAt = System.currentTimeMillis()
                                )).copy(
                                    name = name.trim(),
                                    desc = desc.trim(),
                                    memberIds = selected.toList()
                                )
                                vm.saveGroup(g)
                                vm.say(if (isNew) "多人对话已创建" else "已保存")
                                onSaved()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("保存", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold))
                    }
                }
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
            ) {
                item {
                    JingField("名称", name, { name = it }, placeholder = "夜航船", singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    JingField("一句话", desc, { desc = it }, placeholder = "三个不太熟的人，被同一场雨困在船上", singleLine = true)
                    Spacer(Modifier.height(24.dp))
                    Label("成员")
                    Spacer(Modifier.height(4.dp))
                    Text("他们会在同一个房间里，共用一套状态值。", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint))
                    Spacer(Modifier.height(12.dp))
                }
                items(data.characters.size) { index ->
                    val c = data.characters[index]
                    val checked = selected.contains(c.id)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (checked) Ink.SurfaceHi else Ink.Surface)
                            .border(1.dp, if (checked) Ink.GoldDeep else Ink.LineSoft, RoundedCornerShape(14.dp))
                            .clickable {
                                selected = if (checked) selected - c.id else selected + c.id
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(c.emoji, c.avatar, c.accent, 40)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                            Text(c.tagline, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint), maxLines = 1)
                        }
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (checked) Ink.Gold else Color.Transparent)
                                .border(1.dp, if (checked) Ink.Gold else Ink.Line, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (checked) Text("✓", style = TextStyle(fontSize = 12.sp, color = Ink.OnGold))
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Gold)
                            .clickable {
                                if (name.isBlank()) { vm.say("给它一个名字"); return@clickable }
                                if (selected.size < 2) { vm.say("至少选两位角色"); return@clickable }
                                val g = (existing ?: GroupChat(
                                    id = newId("g_"),
                                    name = name,
                                    createdAt = System.currentTimeMillis()
                                )).copy(name = name.trim(), desc = desc.trim(), memberIds = selected.toList())
                                vm.saveGroup(g)
                                vm.say(if (isNew) "多人对话已创建" else "已保存")
                                onSaved()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isNew) "创建" else "保存修改",
                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }
}
