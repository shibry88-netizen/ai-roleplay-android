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
import com.airoleplay.app.data.World
import com.airoleplay.app.data.newId
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.JingGroupCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingSpace
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding

@Composable
fun WorldEditScreen(vm: AppViewModel, id: String, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val existing = data.worlds.find { it.id == id }
    val isNew = existing == null
    var draft by remember(id) {
        mutableStateOf(
            existing ?: World(
                id = newId("w_"),
                name = "",
                accent = (0..4).random(),
                custom = true,
                createdAt = System.currentTimeMillis()
            )
        )
    }
    var confirmDelete by remember { mutableStateOf(false) }
    val refs = data.characters.count { it.worldRefs.contains(draft.id) }
    val ruleCount = draft.rule.lines().count { it.isNotBlank() }

    fun saveAndExit() {
        if (draft.name.isBlank()) {
            vm.say("世界需要一个名字")
            return
        }
        vm.saveWorld(draft.copy(name = draft.name.trim(), custom = true))
        vm.say(if (isNew) "世界已创建" else "已保存")
        onBack()
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
            ScreenHeader(
                title = if (isNew) "新建世界" else "编辑世界",
                subtitle = if (isNew) "先给它一个名字和一条规则" else if (refs > 0) "被 $refs 个角色引用" else "尚未被引用",
                onBack = onBack,
                trailing = {
                    val savePress = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .pressScale(savePress, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable(interactionSource = savePress, indication = null) { saveAndExit() }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "保存",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            )

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = JingSpace.xl, vertical = JingSpace.sm)
            ) {
                // ── 实时预览卡：边编辑边看到世界在列表里的真实样子 ──
                item {
                    val previewShape = RoundedCornerShape(20.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                            .clip(previewShape)
                            .background(Brush.linearGradient(accentOf(draft.accent)))
                            .border(1.dp, Ink.Glass.copy(alpha = 0.25f), previewShape)
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xD407070A), Color(0x7007070A), Color(0x1A07070A))
                                    )
                                )
                        )
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(draft.emoji, style = TextStyle(fontSize = 24.sp))
                                Spacer(Modifier.weight(1f))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x4D07070A))
                                        .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        if (ruleCount == 0) "尚未填写规则" else "$ruleCount 条规则",
                                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Color(0xCCFFFFFF))
                                    )
                                }
                            }
                            Column {
                                Text(
                                    draft.name.ifBlank { "未命名世界" },
                                    style = TextStyle(fontFamily = Display, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = Color.White),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    draft.desc.ifBlank { "一句话描绘它的氛围与气质" },
                                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Color(0xCCFFFFFF)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(JingSpace.lg))
                }

                // ── 分组一：外观与身份 ──
                item {
                    JingGroupCard(title = "外观与身份") {
                        Column(Modifier.padding(16.dp)) {
                            Label("标记与色调")
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("🌍", "🌃", "🌁", "☁️", "📚", "🏮").forEach { e ->
                                    val selected = draft.emoji == e
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) Ink.Gold.copy(alpha = 0.16f) else Ink.SurfaceHi)
                                            .border(
                                                1.dp,
                                                if (selected) Ink.Gold else Ink.LineSoft,
                                                CircleShape
                                            )
                                            .clickable { draft = draft.copy(emoji = e) },
                                        contentAlignment = Alignment.Center
                                    ) { Text(e, style = TextStyle(fontSize = 14.sp)) }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                (0..4).forEach { i ->
                                    Box(
                                        Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(accentOf(i)))
                                            .border(
                                                if (draft.accent == i) 2.dp else 1.dp,
                                                if (draft.accent == i) Ink.GoldBright else Ink.Glass.copy(alpha = 0.2f),
                                                CircleShape
                                            )
                                            .clickable { draft = draft.copy(accent = i) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            JingField("名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：雾港 1927", singleLine = true)
                            Spacer(Modifier.height(14.dp))
                            JingField("一句话简介", draft.desc, { draft = draft.copy(desc = it) }, placeholder = "蒸汽、浓雾与失踪的船", singleLine = true)
                        }
                    }
                    Spacer(Modifier.height(JingSpace.lg))
                }

                // ── 分组二：世界设定与硬规则 ──
                item {
                    JingGroupCard(title = "设定与规则", caption = "会拼入角色系统提示词") {
                        Column(Modifier.padding(16.dp)) {
                            JingField(
                                "基础设定", draft.base, { draft = draft.copy(base = it) },
                                placeholder = "这个世界如何运转？权力结构、技术、日常生活的质感。",
                                minHeight = 132
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "时代", draft.era, { draft = draft.copy(era = it) },
                                placeholder = "1927 年，大萧条前夜。",
                                minHeight = 68
                            )
                            Spacer(Modifier.height(14.dp))
                            JingField(
                                "规则", draft.rule, { draft = draft.copy(rule = it) },
                                placeholder = "每条一行。硬约束：雾里有东西会模仿人声；入夜后码头禁止通行。",
                                minHeight = 132,
                                hint = "会被模型当作硬约束"
                            )
                        }
                    }
                    Spacer(Modifier.height(JingSpace.xl))
                }

                item {
                    PrimaryButton(if (isNew) "创建世界" else "保存修改") { saveAndExit() }
                    Spacer(Modifier.height(12.dp))
                    if (!isNew) {
                        val delPress = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .pressScale(delPress, pressedScale = 0.97f)
                                .clip(RoundedCornerShape(Ink.radiusButton.dp))
                                .background(Ink.Rose.copy(alpha = 0.08f))
                                .border(1.dp, Ink.Rose.copy(alpha = 0.3f), RoundedCornerShape(Ink.radiusButton.dp))
                                .clickable(interactionSource = delPress, indication = null) { confirmDelete = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "删除这个世界",
                                style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink.Rose)
                            )
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Ink.SurfaceHi,
            titleContentColor = Ink.Text,
            textContentColor = Ink.TextDim,
            title = { Text("删除这个世界？", fontFamily = Display) },
            text = { Text("所有引用它的角色会失去这段设定，但对话记录保留。", fontFamily = Body, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteWorld(draft.id)
                    onBack()
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}
