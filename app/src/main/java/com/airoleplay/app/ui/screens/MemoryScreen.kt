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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.MemoryPick
import com.airoleplay.app.domain.Summary
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.JingInfoBanner
import com.airoleplay.app.ui.components.JingMetricTile
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun MemoryScreen(vm: AppViewModel, ownerId: String, ownerName: String, onBack: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val save = remember(data.saves, ownerId) { vm.saveForOwner(ownerId) }
    val nodes = remember(data.memories, ownerId, save?.id) {
        data.memories
            .filter { if (save != null) it.saveId == save.id else it.ownerId == ownerId }
            // 钉住的排最前：它们是「她不能忘的事」，不该埋在几十条碎片里
            .sortedWith(compareByDescending<MemoryNode> { it.pinned }.thenByDescending { it.ts })
    }
    val pinnedCount = remember(nodes) { nodes.count { it.pinned } }
    val core = save?.summary.orEmpty()
    val cfg = vm.summaryConfig()
    // 实际注入量可能远小于全文：8K 模型只吃一千多字，不标出来用户会以为她全记得
    val injected = remember(core, data.saves) { vm.coreInjectedChars(ownerId) }
    val eventCount = save?.keyEvents?.size ?: 0
    // 记忆页报的字数要和真正注入的一致：漏算事件簿会显示成「注入 700 字」而正文只有 500 字
    val eventChars = remember(save?.keyEvents) { save?.keyEvents?.sumOf { it.text.length + 3 } ?: 0 }
    val totalChars = core.length + eventChars

    var confirmClear by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var rebuilding by remember { mutableStateOf(false) }
    var coreOpen by remember { mutableStateOf(false) }
    var addingEvent by remember { mutableStateOf(false) }
    var eventDraft by remember { mutableStateOf("") }
    var tip by remember { mutableStateOf("") }
    val rounds = vm.store.config.value.memoryRounds

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            ScreenHeader(
                ownerName,
                "核心记忆 ${if (core.isBlank()) 0 else 1} 条 · 事件簿 $eventCount 条 · 对话记忆 ${nodes.size} 条" +
                    if (pinnedCount > 0) " · 钉住 $pinnedCount 条" else "",
                onBack,
                trailing = {
                    if (nodes.isNotEmpty() || core.isNotBlank()) {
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
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        JingMetricTile(
                            label = "核心记忆",
                            value = if (core.isBlank()) "0" else "1",
                            accent = Ink.Gold,
                            modifier = Modifier.weight(1f)
                        )
                        JingMetricTile(
                            label = "事件簿",
                            value = "$eventCount",
                            accent = Ink.Text,
                            modifier = Modifier.weight(1f)
                        )
                        JingMetricTile(
                            label = "对话记忆",
                            value = "${nodes.size}",
                            accent = Ink.Text,
                            modifier = Modifier.weight(1f)
                        )
                        JingMetricTile(
                            label = "已钉住",
                            value = "$pinnedCount/${MemoryPick.MAX_PINNED}",
                            accent = if (pinnedCount > 0) Ink.Sage else Ink.TextDim,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    JingInfoBanner(
                        title = "记忆运转机制",
                        body = "每 $rounds 轮生成对话碎片，攒够 ${cfg.everyMemories} 条自动折叠为核心记忆；" +
                            "钉住的记忆每轮必带且不会被折叠（最多 ${MemoryPick.MAX_PINNED} 条）。"
                    )
                    Spacer(Modifier.height(18.dp))
                }

                // ── 核心记忆 ──────────────────────────────
                item {
                    Label("核心记忆")
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.GoldDeep.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        if (core.isBlank()) {
                            Text(
                                "还没有。攒够 ${cfg.everyMemories} 条对话记忆会自动生成，也可以现在手动重写。",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint, lineHeight = 19.sp)
                            )
                        } else {
                            Text(
                                core,
                                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp),
                                maxLines = if (coreOpen) Int.MAX_VALUE else 6,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when {
                                        !cfg.enabled && totalChars > 0 -> "$totalChars 字 · 已关闭，不注入"
                                        injected in 1 until totalChars -> "$totalChars 字 · 本轮注入 $injected 字"
                                        else -> "$totalChars 字 · ≈${Summary.estimateTokens(core) / 1000}K token"
                                    } + if (save != null && save.coreAt > 0) " · ${vm.timeLabel(save.coreAt)}" else "",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.weight(1f))
                                if (core.length > 220) {
                                    Text(
                                        if (coreOpen) "收起" else "展开",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Gold),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { coreOpen = !coreOpen }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (rebuilding) "重写中…" else "立即重写",
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 11.5.sp,
                                    color = if (rebuilding || nodes.isEmpty()) Ink.TextFaint else Ink.Gold
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = !rebuilding && nodes.isNotEmpty()) {
                                        rebuilding = true
                                        tip = ""
                                        vm.rebuildCoreNow(ownerId) { ok, msg ->
                                            rebuilding = false
                                            tip = msg
                                            if (ok) coreOpen = false
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "编辑",
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        draft = core
                                        editing = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        if (tip.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                tip,
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                // ── 事件簿 ──────────────────────────────
                item {
                    val events = save?.keyEvents.orEmpty()
                    Label("事件簿")
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        if (events.isEmpty()) {
                            Text(
                                "还没有。核心记忆重写时会自动整理最关键的事；也可以手动加一条" +
                                    "「她答应过什么」这种必须留原话的事。",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint, lineHeight = 19.sp)
                            )
                        } else {
                            events.forEachIndexed { i, e ->
                                if (i > 0) Spacer(Modifier.height(7.dp))
                                Row(verticalAlignment = Alignment.Top) {
                                    Text("·", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.GoldDeep))
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        e.text,
                                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim, lineHeight = 19.sp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (e.manual) {
                                        Text(
                                            "手动",
                                            style = TextStyle(fontFamily = Body, fontSize = 8.5.sp, color = Ink.GoldDeep),
                                            modifier = Modifier.padding(start = 6.dp, top = 3.dp)
                                        )
                                    }
                                    Text(
                                        "×",
                                        style = TextStyle(fontSize = 12.sp, color = Ink.TextFaint),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { save?.let { vm.deleteKeyEvent(ownerId, e.id) } }
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (events.size >= Summary.EVENTS_MAX) "已满 ${Summary.EVENTS_MAX} 条" else "+ 手动加一条",
                            style = TextStyle(
                                fontFamily = Body, fontSize = 11.5.sp,
                                color = if (events.size >= Summary.EVENTS_MAX) Ink.TextFaint else Ink.Gold
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = save != null && events.size < Summary.EVENTS_MAX) {
                                    eventDraft = ""
                                    addingEvent = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "每条一句话，永远整条注入，不会被折叠；手动加的不会被摘要重写替换。",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                }

                // ── 对话记忆 ──────────────────────────────
                item {
                    Label("对话记忆")
                    Spacer(Modifier.height(8.dp))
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
                            .border(
                                1.dp,
                                // 钉住的那条描金边：它和普通记忆不是一个量级的东西
                                if (node.pinned) Ink.Gold.copy(alpha = 0.55f) else Ink.LineSoft,
                                RoundedCornerShape(16.dp)
                            )
                            .padding(14.dp)
                    ) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(46.dp)
                                .background(if (node.pinned) Ink.Gold else Ink.GoldDeep.copy(alpha = 0.5f))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                node.text,
                                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    vm.timeLabel(node.ts),
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (node.pinned) "已钉住 · 每轮必带" else "钉住",
                                    style = TextStyle(
                                        fontFamily = Body,
                                        fontSize = 10.5.sp,
                                        color = if (node.pinned) Ink.Gold else Ink.TextFaint
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { vm.togglePin(node.id) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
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

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = Ink.SurfaceHi,
            title = { Text("编辑核心记忆", fontFamily = Display, color = Ink.Text) },
            text = {
                Column {
                    JingField(
                        "正文",
                        draft,
                        { draft = it },
                        placeholder = "## 人物与关系\n…\n\n## 已发生的事\n…",
                        minHeight = 220,
                        hint = "${draft.length} 字 · 直接改，下一轮生效"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveCoreText(ownerId, draft)
                    editing = false
                }) { Text("保存", color = Ink.Gold) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }

    if (addingEvent) {
        AlertDialog(
            onDismissRequest = { addingEvent = false },
            containerColor = Ink.SurfaceHi,
            title = { Text("加一条关键事件", fontFamily = Display, color = Ink.Text) },
            text = {
                Column {
                    JingField(
                        "事件",
                        eventDraft,
                        { eventDraft = it.take(80) },
                        placeholder = "例如：她答应周六陪你去海边",
                        minHeight = 72,
                        hint = "${eventDraft.length}/80 · 一句话，写清谁做了什么"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (eventDraft.isNotBlank()) {
                        vm.addKeyEvent(ownerId, eventDraft)
                        addingEvent = false
                    }
                }) { Text("添加", color = Ink.Gold) }
            },
            dismissButton = { TextButton(onClick = { addingEvent = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Ink.SurfaceHi,
            title = { Text("清空这一局的记忆？", fontFamily = Display, color = Ink.Text) },
            text = {
                Text(
                    "核心记忆和全部对话记忆都会删掉，她会忘记你们之间发生过的事。角色状态不受影响。" +
                        if (pinnedCount > 0) "\n\n钉住的 $pinnedCount 条会留下 —— 那是她不能忘的事。" else "",
                    fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearMemoryFor(ownerId)
                    confirmClear = false
                }) { Text("清空", color = Ink.Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消", color = Ink.TextDim) } }
        )
    }
}
