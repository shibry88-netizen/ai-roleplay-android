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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

@Composable
fun ChatsScreen(vm: AppViewModel, onOpenChat: (String) -> Unit, onOpenOwner: (String, Boolean) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chats = remember(data.chats) { data.chats.sortedByDescending { it.updatedAt } }
    var pendingDelete by remember { mutableStateOf<ChatSession?>(null) }

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            item {
                Text("对话", style = TextStyle(fontFamily = Display, fontSize = 38.sp, color = Ink.Text))
                Spacer(Modifier.height(4.dp))
                Text(
                    "${chats.size} 段对话 · 全部存在本地",
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                )
                Spacer(Modifier.height(22.dp))
            }
            if (chats.isEmpty()) {
                item {
                    EmptyState(
                        "还没有对话",
                        "回到「境」，选一个角色说第一句话。",
                        "去首页"
                    ) { }
                }
            }
            items(chats, key = { it.id }) { chat ->
                val character = data.characters.find { it.id == chat.ownerId }
                val group = data.groups.find { it.id == chat.ownerId }
                val name = character?.name ?: group?.name ?: chat.ownerName
                val last = chat.messages.lastOrNull()
                GlassCard(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    onClick = { onOpenChat(chat.id) }
                ) {
                    Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 46)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = Ink.Text))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    chat.title,
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint),
                                    maxLines = 1
                                )
                                if (chat.parentId != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "分支",
                                        style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.GoldDeep),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .border(1.dp, Ink.GoldDeep.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                last?.text?.replace("\n", " ") ?: "空白对话",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                vm.timeLabel(chat.updatedAt),
                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "删除",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { pendingDelete = chat }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Ink.SurfaceHi,
            title = { Text("删除这段对话？", fontFamily = Display, color = Ink.Text) },
            text = { Text("消息会被移除，角色与状态保留。", fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteChat(target.id)
                    pendingDelete = null
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}

@Composable
fun HistoryScreen(
    vm: AppViewModel,
    ownerId: String,
    ownerName: String,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chats = remember(data.chats, ownerId) {
        data.chats.filter { it.ownerId == ownerId }.sortedByDescending { it.updatedAt }
    }
    var pendingDelete by remember { mutableStateOf<ChatSession?>(null) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader(ownerName, "${chats.size} 段对话", onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
            ) {
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Gold)
                            .clickable {
                                // 沿用最近一份存档，另起一段对话；进度接着上一段
                                val sid = chats.firstOrNull()?.saveId
                                vm.newChatFor(ownerId, ownerName, sid)
                                vm.activeChatId?.let { onOpenChat(it) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "＋ 开始新对话",
                            style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                }
                if (chats.isEmpty()) {
                    item { EmptyState("还没有对话", "开始第一段吧。") }
                }
                items(chats, key = { it.id }) { chat ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(16.dp))
                            .clickable { onOpenChat(chat.id) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(chat.title, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "${chat.messages.size} 条",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                                if (chat.parentId != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "分支",
                                        style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.GoldDeep),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .border(1.dp, Ink.GoldDeep.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                chat.messages.lastOrNull()?.text?.replace("\n", " ") ?: "空白对话",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            vm.timeLabel(chat.updatedAt),
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .clickable { pendingDelete = chat }
                                .padding(4.dp)
                        ) {
                            Text("×", style = TextStyle(fontSize = 14.sp, color = Ink.TextFaint))
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Ink.SurfaceHi,
            title = { Text("删除这段对话？", fontFamily = Display, color = Ink.Text) },
            text = { Text("消息会被移除，角色与状态保留。", fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteChat(target.id)
                    pendingDelete = null
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}
