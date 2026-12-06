package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

@Composable
fun MemoryScreen(vm: AppViewModel, ownerId: String, ownerName: String, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val nodes = remember(data.memories, ownerId) {
        data.memories.filter { it.ownerId == ownerId }.sortedByDescending { it.ts }
    }
    var confirmClear by remember { mutableStateOf(false) }
    val rounds = vm.store.config.value.memoryRounds

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(
                ownerName,
                "记忆节点 · 每 $rounds 轮自动生成",
                onBack,
                trailing = {
                    if (nodes.isNotEmpty()) {
                        Text(
                            "清空",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { confirmClear = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
            ) {
                item {
                    Text(
                        "记忆不是聊天记录。每隔几轮，系统会把「你说了什么、她怎么回应」压成一条摘要；" +
                            "攒够几条再折叠成一段主线，整段注入之后的 prompt——所以聊得再久，早期的事她也不会忘。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 19.sp)
                    )
                    Spacer(Modifier.height(20.dp))
                }
                if (nodes.isEmpty()) {
                    item {
                        EmptyState(
                            "还没有记忆",
                            "再聊几轮，或者把「记忆间隔」调小一点。"
                        )
                    }
                }
                items(nodes, key = { it.id }) { node ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(46.dp)
                                .background(Ink.GoldDeep)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                node.text,
                                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                vm.timeLabel(node.ts),
                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                            )
                        }
                        Text(
                            "×",
                            style = TextStyle(fontSize = 13.sp, color = Ink.TextFaint),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { vm.deleteMemory(node.id) }
                                .padding(4.dp)
                        )
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Ink.SurfaceHi,
            title = { Text("清空所有记忆？", fontFamily = Display, color = Ink.Text) },
            text = { Text("她会忘记你们之间发生过的事，角色状态不受影响。", fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearMemories(ownerId)
                    confirmClear = false
                }) { Text("清空", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}
