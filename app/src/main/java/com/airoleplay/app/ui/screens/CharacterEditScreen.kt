package com.airoleplay.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ImageStore
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.TagDict
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding

@Composable
fun CharacterEditScreen(
    vm: AppViewModel,
    id: String,
    templateId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val existing = data.characters.find { it.id == id }
    val isNew = existing == null

    var draft by remember(id) {
        mutableStateOf(
            existing ?: Character(
                id = newId("c_"),
                name = "",
                tagline = "",
                accent = (0..4).random(),
                createdAt = System.currentTimeMillis()
            )
        )
    }
    var quickText by remember(id) { mutableStateOf(draft.quickReplies.joinToString("\n")) }
    val context = LocalContext.current
    var askingScope by remember { mutableStateOf(false) }

    // 有存档时保存要问一句写到哪里；新建角色没有存档可问，直接存模板。
    val saveCount = remember(data.saves, draft.id) { data.saves.count { s -> s.characters.any { it.id == draft.id } } }

    fun commit(scope: AppViewModel.SaveScope) {
        val name = draft.name.trim()
        val final = draft.copy(
            name = name,
            tagline = draft.tagline.trim(),
            quickReplies = quickText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        )
        vm.saveCharacterScoped(final, scope)
        val tip = when {
            isNew -> "已创建「$name」"
            scope == AppViewModel.SaveScope.TEMPLATE_ONLY -> "已保存到模板，$saveCount 份存档未改动"
            scope == AppViewModel.SaveScope.SAVES_ONLY -> "已写入 $saveCount 份存档，模板未改动"
            else -> "模板与 $saveCount 份存档都已更新"
        }
        vm.say(tip)
        onSaved()
    }

    fun requestSave() {
        val name = draft.name.trim()
        if (name.isBlank()) {
            vm.say("先给她一个名字")
            return
        }
        val dup = vm.data.value.characters.any { it.name == name && it.id != draft.id }
        if (dup) {
            vm.say("已经有一个叫「$name」的角色了")
            return
        }
        if (saveCount > 0) askingScope = true else commit(AppViewModel.SaveScope.TEMPLATE_ONLY)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val path = ImageStore.import(context, uri)
            if (path != null) draft = draft.copy(avatar = path)
        }
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
            ScreenHeader(
                title = if (isNew) "新建角色" else "编辑角色",
                subtitle = if (isNew) "写下她的名字，其余可以慢慢补" else draft.name,
                onBack = onBack,
                trailing = {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable { requestSave() }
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
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            Avatar(draft.emoji, draft.avatar, draft.accent, 84)
                            Box(
                                Modifier
                                    .size(84.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                            )
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Ink.Gold),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("＋", style = TextStyle(fontSize = 14.sp, color = Ink.OnGold))
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "头像",
                                style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "点击上传，自动压缩后只存在手机里",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                listOf("🌙", "🕯️", "🔧", "🎭", "✦").forEach { e ->
                                    Box(
                                        Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Ink.SurfaceHi)
                                            .border(1.dp, Ink.LineSoft, CircleShape)
                                            .clickable { draft = draft.copy(emoji = e) },
                                        contentAlignment = Alignment.Center
                                    ) { Text(e, style = TextStyle(fontSize = 13.sp)) }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                if (isNew) {
                    item {
                        Label("从模板开始")
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Ink.Gold)
                                    .clickable {
                                        draft = Character(
                                            id = draft.id,
                                            name = "",
                                            accent = (0..4).random(),
                                            createdAt = System.currentTimeMillis()
                                        )
                                        quickText = ""
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                            ) {
                                Text("空白", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.OnGold))
                            }
                            data.characters.take(4).forEach { tpl ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                                        .clickable {
                                            draft = tpl.copy(
                                                id = draft.id,
                                                name = tpl.name + "·新",
                                                builtIn = false,
                                                avatar = null,
                                                createdAt = System.currentTimeMillis()
                                            )
                                            quickText = draft.quickReplies.joinToString("\n")
                                        }
                                        .padding(horizontal = 13.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        tpl.name,
                                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }

                item {
                    JingField("昵称", draft.name, { draft = draft.copy(name = it) }, placeholder = "她的名字", singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    JingField("一句话", draft.tagline, { draft = draft.copy(tagline = it) }, placeholder = "身份 · 气质，例如「星港引航员 · 冷静克制」", singleLine = true)
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "角色描述", draft.desc, { draft = draft.copy(desc = it) },
                        placeholder = "年龄、职业、习惯性动作、说话的方式……模特越具体，她越像一个人。",
                        minHeight = 110
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "外貌特征", draft.appearance, { draft = draft.copy(appearance = it) },
                        placeholder = "发色与长度、瞳色、身高体型、常穿的衣服、身上能一眼认出的细节。\n例：银灰短发到下颌，左眉一道浅疤，常年穿深蓝引航员外套，袖口磨白。",
                        minHeight = 120,
                        hint = "对话时会照这个演"
                    )
                    Spacer(Modifier.height(12.dp))
                    LookTagsField(
                        value = draft.appearanceTags,
                        appearance = draft.appearance,
                        onChange = { draft = draft.copy(appearanceTags = it) }
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "性格", draft.persona, { draft = draft.copy(persona = it) },
                        placeholder = "她如何表达在意？生气时是什么样子？有什么不肯说出口的事？",
                        minHeight = 110
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "场景", draft.scenario, { draft = draft.copy(scenario = it) },
                        placeholder = "你们此刻在哪里？光线、声音、气味。",
                        minHeight = 80
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "开场白", draft.greeting, { draft = draft.copy(greeting = it) },
                        placeholder = "新对话的第一句话，可以带动作描写。",
                        minHeight = 100
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "对话示例", draft.example, { draft = draft.copy(example = it) },
                        placeholder = "用户：……\n她：……",
                        minHeight = 90,
                        hint = "教她说话的方式"
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "补充设定", draft.supplement, { draft = draft.copy(supplement = it) },
                        placeholder = "每一轮对话都会附在提示词末尾。\n例：她其实怕水；生气时会改用方言；不要主动提起她的母亲。",
                        minHeight = 110,
                        hint = "优先级最高，用来纠正或临时加规则"
                    )
                    Spacer(Modifier.height(16.dp))
                    JingField(
                        "快捷回复", quickText, { quickText = it },
                        placeholder = "每行一句，会出现在聊天输入框上方",
                        minHeight = 80
                    )
                    Spacer(Modifier.height(22.dp))
                }

                item {
                    Label("世界书")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "最多引用 5 个世界，设定会拼进她的 prompt。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.worlds.forEach { w ->
                            val checked = draft.worldRefs.contains(w.id)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (checked) Ink.SurfaceHi else Ink.Surface)
                                    .border(1.dp, if (checked) Ink.GoldDeep else Ink.LineSoft, RoundedCornerShape(14.dp))
                                    .clickable {
                                        val refs = draft.worldRefs
                                        draft = when {
                                            checked -> draft.copy(worldRefs = refs - w.id)
                                            refs.size >= 5 -> {
                                                vm.say("最多引用 5 个世界")
                                                draft
                                            }
                                            else -> draft.copy(worldRefs = refs + w.id)
                                        }
                                    }
                                    .padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(w.emoji, style = TextStyle(fontSize = 15.sp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(w.name, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                                    Text(
                                        w.desc,
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    if (checked) "✓" else "＋",
                                    style = TextStyle(fontSize = 13.sp, color = if (checked) Ink.Gold else Ink.TextFaint)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }

                item {
                    Label("初始状态")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "对话会从这里开始，随后由模型根据你的言行推动。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                    )
                    Spacer(Modifier.height(10.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            StateSlider("心情", "m", draft.state.m, Ink.Gold) { v ->
                                draft = draft.copy(state = draft.state.copy(m = v))
                            }
                            StateSlider("依赖度", "d", draft.state.d, Color(0xFFB08B6A)) { v ->
                                draft = draft.copy(state = draft.state.copy(d = v))
                            }
                            StateSlider("开发度", "de", draft.state.de, Color(0xFF9A7E9E)) { v ->
                                draft = draft.copy(state = draft.state.copy(de = v))
                            }
                            StateSlider("羞耻度", "shame", draft.state.shame, Color(0xFF8C9EB5)) { v ->
                                draft = draft.copy(state = draft.state.copy(shame = v))
                            }
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }

                item {
                    StatSection(draft.stats) { draft = draft.copy(stats = it) }
                    Spacer(Modifier.height(30.dp))
                }

                item {
                    // 事实卡紧跟数值区：两者都是「结构化的设定」，和上面的散文人设分开看。
                    FactSection(draft.facts) { draft = draft.copy(facts = it) }
                    Spacer(Modifier.height(30.dp))
                }

                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Ink.Gold)
                            .clickable { requestSave() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isNew) "创建角色" else "保存修改",
                            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, Ink.Line, RoundedCornerShape(16.dp))
                            .clickable { onBack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim))
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

        if (askingScope) {
            SaveScopeDialog(
                characterName = draft.name.trim(),
                saveCount = saveCount,
                onPick = { scope ->
                    askingScope = false
                    commit(scope)
                },
                onDismiss = { askingScope = false }
            )
        }
        }
    }
}

/**
 * 出图标签：留空则按「外貌特征」自动翻译，手填则原样优先。
 *
 * 下面那行小字是**实际会发出去的串**，不是用户输入的原样。
 * 中文会被翻成英文 tag，所以必须让用户看见翻译结果，否则他写了一堆中文
 * 以为生效了，实际进 CLIP 全是占位符。
 */
@Composable
private fun LookTagsField(value: String, appearance: String, onChange: (String) -> Unit) {
    val auto = remember(appearance) { TagDict.autoTags(appearance) }
    val effective = remember(value, auto) {
        if (value.isBlank()) auto else TagDict.normalizeManual(value)
    }
    val tokens = remember(effective) { TagDict.estimateTokens(effective) }
    val over = tokens > 60

    JingField(
        "出图标签", value, onChange,
        placeholder = if (auto == "1girl") "留空则按「外貌特征」自动翻译" else auto,
        minHeight = 56,
        hint = when {
            value.isBlank() -> "自动 · 可改"
            value.any { it in '\u4e00'..'\u9fff' } -> "中文会转成英文"
            else -> "手填优先"
        }
    )
    Spacer(Modifier.height(7.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            effective,
            style = TextStyle(
                fontFamily = Body, fontSize = 11.sp, lineHeight = 16.sp,
                color = if (over) Ink.Rose else Ink.TextFaint
            ),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "≈$tokens/77",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = if (over) Ink.Rose else Ink.TextFaint)
        )
    }
}

@Composable
private fun StateSlider(label: String, code: String, value: Int, tint: Color, onChange: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                code,
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                modifier = Modifier.width(44.dp)
            )
            Text(label, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim), modifier = Modifier.weight(1f))
            Text(
                value.toString(),
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text, fontWeight = FontWeight.Medium)
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = tint,
                activeTrackColor = tint,
                inactiveTrackColor = Ink.SurfaceMax
            )
        )
        Spacer(Modifier.height(2.dp))
    }
}
