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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.airoleplay.app.data.LoreEntry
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
    var entryDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<LoreEntry?>(null) }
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

                // ── 分组三：关键词条目 ──
                item {
                    JingGroupCard(title = "关键词条目", caption = "命中才注入，省 token；对齐角色卡 character_book") {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "常驻条目每轮都在；其余条目在主关键词出现时激活（开「选择性」还要同时命中次要关键词）。预算用完时先丢优先级低的条目。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("预算", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "${draft.loreBudget} 字",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                )
                            }
                            Slider(
                                value = draft.loreBudget.toFloat(),
                                onValueChange = { v ->
                                    draft = draft.copy(loreBudget = (v.toInt() / 100 * 100).coerceIn(200, 4000))
                                },
                                valueRange = 200f..4000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Ink.Gold,
                                    activeTrackColor = Ink.Gold,
                                    inactiveTrackColor = Ink.SurfaceMax
                                )
                            )
                            if (draft.entries.isEmpty()) {
                                Text(
                                    "还没有条目。可以把长设定拆成「地点 / 人物 / 事件」几条，写清关键词。",
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                draft.entries.forEach { e ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Ink.Surface)
                                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(12.dp))
                                            .clickable {
                                                editingEntry = e
                                                entryDialog = true
                                            }
                                            .padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    e.name.ifBlank { e.keys.firstOrNull() ?: "未命名条目" },
                                                    style = TextStyle(
                                                        fontFamily = Body, fontSize = 12.5.sp,
                                                        color = if (e.enabled) Ink.Text else Ink.TextFaint
                                                    )
                                                )
                                                if (e.constant) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("常驻", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                                                }
                                                if (e.selective) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("选择性", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextDim))
                                                }
                                            }
                                            Text(
                                                (if (e.constant) "每轮" else e.keys.joinToString(" / ").ifBlank { "（无关键词）" }) +
                                                    " · 优先级 ${e.order} · ${e.content.length} 字",
                                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            "删",
                                            Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    draft = draft.copy(entries = draft.entries.filterNot { it.id == e.id })
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, Ink.Gold.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                    .clickable {
                                        editingEntry = LoreEntry(id = newId("l_"), order = 100)
                                        entryDialog = true
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                            ) {
                                Text("＋ 新建条目", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold))
                            }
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

    if (entryDialog) {
        editingEntry?.let { entry ->
            LoreEntryDialog(
                entry = entry,
                onDismiss = { entryDialog = false },
                onDelete = {
                    draft = draft.copy(entries = draft.entries.filterNot { it.id == entry.id })
                    entryDialog = false
                },
                onSave = { saved ->
                    val exists = draft.entries.any { it.id == saved.id }
                    draft = draft.copy(
                        entries = if (exists) draft.entries.map { if (it.id == saved.id) saved else it }
                        else draft.entries + saved
                    )
                    entryDialog = false
                }
            )
        }
    }
}

@Composable
private fun LoreEntryDialog(
    entry: LoreEntry,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (LoreEntry) -> Unit
) {
    var name by remember(entry.id) { mutableStateOf(entry.name) }
    var keysText by remember(entry.id) { mutableStateOf(entry.keys.joinToString("，")) }
    var secondaryText by remember(entry.id) { mutableStateOf(entry.secondaryKeys.joinToString("，")) }
    var content by remember(entry.id) { mutableStateOf(entry.content) }
    var constant by remember(entry.id) { mutableStateOf(entry.constant) }
    var selective by remember(entry.id) { mutableStateOf(entry.selective) }
    var enabled by remember(entry.id) { mutableStateOf(entry.enabled) }
    var orderText by remember(entry.id) { mutableStateOf(entry.order.toString()) }
    var error by remember(entry.id) { mutableStateOf<String?>(null) }

    fun splitKeys(s: String): List<String> =
        s.split(Regex("[,，、;；\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.SurfaceHi,
        titleContentColor = Ink.Text,
        textContentColor = Ink.TextDim,
        title = { Text(if (entry.name.isBlank() && entry.content.isBlank()) "新建条目" else "编辑条目", fontFamily = Display) },
        text = {
            Column {
                JingField("名称", name, { name = it }, placeholder = "例如：雾港旧灯塔", singleLine = true)
                Spacer(Modifier.height(8.dp))
                JingField(
                    "主关键词", keysText, { keysText = it },
                    placeholder = "旧灯塔，渡口，钟楼（逗号或顿号分隔）",
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                JingField(
                    "次要关键词", secondaryText, { secondaryText = it },
                    placeholder = "只有打开「选择性」才生效，需同时命中",
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                JingField(
                    "条目内容", content, { content = it },
                    placeholder = "命中后注入提示词的设定正文。",
                    minHeight = 90
                )
                Spacer(Modifier.height(8.dp))
                JingField(
                    "优先级", orderText, { orderText = it.filter { ch -> ch.isDigit() }.take(4) },
                    placeholder = "数字越大越靠后、优先级越高",
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ToggleChip("常驻", constant) { constant = it }
                    ToggleChip("选择性", selective) { selective = it }
                    ToggleChip("启用", enabled) { enabled = it }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onDelete) { Text("删除", color = Ink.Rose) }
                TextButton(onClick = {
                    val body = content.trim()
                    val keys = splitKeys(keysText)
                    if (body.isEmpty()) {
                        error = "内容不能为空"
                        return@TextButton
                    }
                    if (!constant && keys.isEmpty()) {
                        error = "写一个主关键词，或者打开「常驻」"
                        return@TextButton
                    }
                    onSave(
                        entry.copy(
                            name = name.trim().take(60),
                            keys = keys.take(20),
                            secondaryKeys = splitKeys(secondaryText).take(20),
                            selective = selective,
                            constant = constant,
                            content = body.take(4000),
                            order = orderText.toIntOrNull() ?: 100,
                            enabled = enabled
                        )
                    )
                }) { Text("保存", color = Ink.Gold) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = Ink.TextDim) } }
    )
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: (Boolean) -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold.copy(alpha = 0.18f) else Ink.Surface)
            .border(1.dp, if (selected) Ink.Gold else Ink.LineSoft, RoundedCornerShape(999.dp))
            .clickable { onClick(!selected) }
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(
            label,
            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = if (selected) Ink.Gold else Ink.TextDim)
        )
    }
}
