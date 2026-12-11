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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.airoleplay.app.ui.components.JingSearchBar
import com.airoleplay.app.ui.components.JingSegmentedControl
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.StaggerIn
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingSpace
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun ChatsScreen(vm: AppViewModel, onOpenChat: (String) -> Unit, onOpenOwner: (String, Boolean) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val allChats = remember(data.chats) { data.chats.sortedByDescending { it.updatedAt } }
    var query by remember { mutableStateOf("") }
    // 0 全部 · 1 分支 · 2 多人
    var filter by rememberSaveable { mutableStateOf(0) }
    var pendingDelete by remember { mutableStateOf<ChatSession?>(null) }

    val chats = remember(allChats, query, filter, data.characters, data.groups) {
        val q = query.trim().lowercase()
        allChats.filter { chat ->
            val isGroup = data.groups.any { it.id == chat.ownerId }
            val matchFilter = when (filter) {
                1 -> chat.parentId != null
                2 -> isGroup
                else -> true
            }
            if (!matchFilter) return@filter false
            if (q.isEmpty()) return@filter true
            val character = data.characters.find { it.id == chat.ownerId }
            val group = data.groups.find { it.id == chat.ownerId }
            val name = (character?.name ?: group?.name ?: chat.ownerName).lowercase()
            val last = chat.messages.lastOrNull()?.text.orEmpty().lowercase()
            name.contains(q) || chat.title.lowercase().contains(q) || last.contains(q)
        }
    }

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = JingSpace.xl, vertical = JingSpace.md)
        ) {
            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("对话", style = TextStyle(fontFamily = Display, fontSize = 34.sp, color = Ink.Text))
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${allChats.size} 段对话 · 全部存在本地",
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                        )
                    }
                    if (allChats.isNotEmpty()) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.Gold.copy(alpha = 0.12f))
                                .border(1.dp, Ink.Gold.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "${allChats.sumOf { it.messages.size }} 条消息",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Gold, fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(JingSpace.lg))
                if (allChats.isNotEmpty()) {
                    JingSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索角色、标题或消息内容…"
                    )
                    Spacer(Modifier.height(10.dp))
                    JingSegmentedControl(
                        items = listOf("全部", "分支", "多人"),
                        selectedIndex = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(JingSpace.lg))
                } else {
                    Spacer(Modifier.height(6.dp))
                }
            }
            if (allChats.isEmpty()) {
                item {
                    EmptyState(
                        "还没有对话",
                        "回到「境」，选一个角色说第一句话。",
                        "去首页"
                    ) { }
                }
            } else if (chats.isEmpty()) {
                item {
                    EmptyState(
                        "没有找到匹配的对话",
                        "换个筛选条件或关键词试试。",
                        "重置筛选"
                    ) {
                        query = ""
                        filter = 0
                    }
                }
            }
            itemsIndexed(chats, key = { _, it -> it.id }) { idx, chat ->
                val character = data.characters.find { it.id == chat.ownerId }
                val group = data.groups.find { it.id == chat.ownerId }
                val name = character?.name ?: group?.name ?: chat.ownerName
                val last = chat.messages.lastOrNull()
                StaggerIn(idx) {
                    GlassCard(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        onClick = { onOpenChat(chat.id) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(character?.emoji ?: "✦", character?.avatar, character?.accent ?: 1, 48)
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        name,
                                        style = TextStyle(
                                            fontFamily = Display,
                                            fontSize = 16.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Ink.Text
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (chat.title.isNotBlank()) {
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            chat.title,
                                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (chat.parentId != null) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "分支",
                                            style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.Gold, fontWeight = FontWeight.Medium),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Ink.Gold.copy(alpha = 0.12f))
                                                .border(1.dp, Ink.Gold.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    last?.text?.replace("\n", " ") ?: "空白对话",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    "${chat.messages.size} 条消息",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    vm.timeLabel(chat.updatedAt),
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Ink.Rose.copy(alpha = 0.10f))
                                        .clickable { pendingDelete = chat }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "删除",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Rose, fontWeight = FontWeight.Medium)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(JingSpace.xxl)) }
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
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            ScreenHeader(ownerName, "${chats.size} 段对话", onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = JingSpace.xl, vertical = JingSpace.sm)
            ) {
                item {
                    PrimaryButton("＋ 开始新对话") {
                        val sid = chats.firstOrNull()?.saveId
                        vm.newChatFor(ownerId, ownerName, sid)
                        vm.activeChatId?.let { onOpenChat(it) }
                    }
                    Spacer(Modifier.height(18.dp))
                }
                if (chats.isEmpty()) {
                    item { EmptyState("还没有对话", "开始第一段吧。") }
                }
                itemsIndexed(chats, key = { _, it -> it.id }) { idx, chat ->
                    StaggerIn(idx) {
                        GlassCard(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            onClick = { onOpenChat(chat.id) }
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            chat.title,
                                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Ink.SurfaceHi)
                                                .padding(horizontal = 7.dp, vertical = 1.5.dp)
                                        ) {
                                            Text(
                                                "${chat.messages.size} 条",
                                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                            )
                                        }
                                        if (chat.parentId != null) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "分支",
                                                style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.Gold, fontWeight = FontWeight.Medium),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Ink.Gold.copy(alpha = 0.12f))
                                                    .border(1.dp, Ink.Gold.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        chat.messages.lastOrNull()?.text?.replace("\n", " ") ?: "空白对话",
                                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    vm.timeLabel(chat.updatedAt),
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Ink.Rose.copy(alpha = 0.10f))
                                        .clickable { pendingDelete = chat },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("×", style = TextStyle(fontSize = 14.sp, color = Ink.Rose))
                                }
                            }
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
