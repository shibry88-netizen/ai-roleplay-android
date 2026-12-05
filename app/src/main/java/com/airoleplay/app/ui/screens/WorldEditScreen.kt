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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.World
import com.airoleplay.app.data.newId
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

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

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(
                title = if (isNew) "新建世界" else "编辑世界",
                subtitle = if (isNew) "先给它一个名字和一条规则" else if (refs > 0) "被 $refs 个角色引用" else "尚未被引用",
                onBack = onBack,
                trailing = {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable {
                                if (draft.name.isBlank()) {
                                    vm.say("世界需要一个名字")
                                    return@clickable
                                }
                                vm.saveWorld(draft.copy(name = draft.name.trim(), custom = true))
                                vm.say(if (isNew) "世界已创建" else "已保存")
                                onBack()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "保存",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Color(0xFF171207), fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            )

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Brush.linearGradient(accentOf(draft.accent))),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(draft.emoji, style = TextStyle(fontSize = 30.sp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Label("标记与色调")
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("🌍", "🌃", "🌫️", "☁️", "📚", "🏮").forEach { e ->
                                    Box(
                                        Modifier
                                            .size(29.dp)
                                            .clip(CircleShape)
                                            .background(Ink.SurfaceHi)
                                            .border(1.dp, Ink.LineSoft, CircleShape)
                                            .clickable { draft = draft.copy(emoji = e) },
                                        contentAlignment = Alignment.Center
                                    ) { Text(e, style = TextStyle(fontSize = 13.sp)) }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                (0..4).forEach { i ->
                                    Box(
                                        Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(accentOf(i)))
                                            .border(if (draft.accent == i) 1.5.dp else 0.dp, Ink.GoldBright, CircleShape)
                                            .clickable { draft = draft.copy(accent = i) }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                item {
                    JingField("名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：雾港 1927", singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    JingField("一句话简介", draft.desc, { draft = draft.copy(desc = it) }, placeholder = "蒸汽、浓雾与失踪的船", singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "基础设定", draft.base, { draft = draft.copy(base = it) },
                        placeholder = "这个世界如何运转？权力结构、技术、日常生活的质感。",
                        minHeight = 140
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "时代", draft.era, { draft = draft.copy(era = it) },
                        placeholder = "1927 年，大萧条前夜。",
                        minHeight = 70
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "规则", draft.rule, { draft = draft.copy(rule = it) },
                        placeholder = "每条一行。硬约束：雾里有东西会模仿人声；入夜后码头禁止通行。",
                        minHeight = 140,
                        hint = "会被模型当作硬约束"
                    )
                    Spacer(Modifier.height(24.dp))
                }

                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Gold)
                            .clickable {
                                if (draft.name.isBlank()) {
                                    vm.say("世界需要一个名字")
                                    return@clickable
                                }
                                vm.saveWorld(draft.copy(name = draft.name.trim(), custom = true))
                                vm.say(if (isNew) "世界已创建" else "已保存")
                                onBack()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isNew) "创建世界" else "保存修改",
                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Color(0xFF171207), fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (!isNew) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(16.dp))
                                .clickable { confirmDelete = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("删除这个世界", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose))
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
