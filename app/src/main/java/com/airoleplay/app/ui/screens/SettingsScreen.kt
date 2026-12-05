package com.airoleplay.app.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.ModelCatalog
import com.airoleplay.app.data.ModelOption
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.Pill
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

@Composable
fun SettingsScreen(vm: AppViewModel) {
    var cfg by remember { mutableStateOf(vm.store.config.value) }
    var models by remember { mutableStateOf(vm.modelCache) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var modelsExpanded by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val shown = remember(models, modelQuery) {
        val q = modelQuery.trim()
        if (q.isEmpty()) models else models.filter { it.id.contains(q, ignoreCase = true) }
    }

    fun update(new: ApiConfig) {
        cfg = new
        vm.saveConfig(new)
    }

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            item {
                Text("设置", style = TextStyle(fontFamily = Display, fontSize = 38.sp, color = Ink.Text))
                Spacer(Modifier.height(4.dp))
                Text(
                    "模型、记忆与状态引擎",
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                )
                Spacer(Modifier.height(22.dp))
                SectionTitle("模型接入", "密钥只存在这台手机的应用私有目录")
                Spacer(Modifier.height(12.dp))
            }

            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("OpenAI 格式", cfg.format == "openai", { update(cfg.copy(format = "openai")) })
                            Pill("Claude 格式", cfg.format == "claude", { update(cfg.copy(format = "claude")) })
                        }
                        Spacer(Modifier.height(16.dp))
                        JingField(
                            "API 地址",
                            cfg.base,
                            { update(cfg.copy(base = it)) },
                            placeholder = if (cfg.format == "claude") "https://api.anthropic.com" else "https://api.openai.com/v1",
                            singleLine = true,
                            keyboardType = KeyboardType.Uri
                        )
                        Spacer(Modifier.height(14.dp))
                        JingField(
                            "API Key",
                            cfg.key,
                            { update(cfg.copy(key = it.trim())) },
                            placeholder = "sk-...",
                            singleLine = true,
                            keyboardType = KeyboardType.Password
                        )
                        Spacer(Modifier.height(14.dp))
                        JingField(
                            "模型",
                            cfg.model,
                            { update(cfg.copy(model = it.trim())) },
                            placeholder = "gpt-4o-mini / claude-sonnet-4-5",
                            singleLine = true
                        )
                        Spacer(Modifier.height(10.dp))
                        ModelProbe(vm.modelMetaFor(cfg.model))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (loading) Ink.SurfaceMax else Ink.SurfaceHi)
                                    .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !loading) {
                                        loading = true
                                        error = null
                                        vm.fetchModels { result ->
                                            loading = false
                                            result.onSuccess {
                                                models = it
                                                modelQuery = ""
                                                modelsExpanded = true
                                            }
                                            result.onFailure { error = it.message ?: "拉取失败" }
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    if (loading) "拉取中…" else "拉取可用模型",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (vm.modelProbeStat.isNotBlank()) vm.modelProbeStat else "读取接口的能力字段",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                            )
                        }
                        error?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                it,
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose, lineHeight = 17.sp)
                            )
                        }
                        if (models.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { modelsExpanded = !modelsExpanded }
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "模型库",
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "${models.size}",
                                    style = TextStyle(fontFamily = Display, fontSize = 14.sp, color = Ink.Gold)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "个",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (modelsExpanded) "收起" else "展开全部",
                                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold)
                                )
                                Spacer(Modifier.width(6.dp))
                                Chevron(up = modelsExpanded)
                            }
                        }
                    }
                }
            }

            if (modelsExpanded && models.isNotEmpty()) {
                item(key = "model-search") {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ink.SurfaceHi)
                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "／",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint)
                            )
                            Spacer(Modifier.width(9.dp))
                            Box(Modifier.weight(1f)) {
                                if (modelQuery.isEmpty()) {
                                    Text(
                                        "搜索模型名，如 claude / 4o / deepseek",
                                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint)
                                    )
                                }
                                BasicTextField(
                                    value = modelQuery,
                                    onValueChange = { modelQuery = it },
                                    textStyle = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text),
                                    cursorBrush = SolidColor(Ink.Gold),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (modelQuery.isNotEmpty()) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "清除",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { modelQuery = "" }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (modelQuery.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "匹配 ${shown.size} / ${models.size}",
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "长度来自接口字段或公开模型库；带 ≈ 的是按名字推测，仅供参考",
                        style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint, lineHeight = 14.sp)
                    )
                    Spacer(Modifier.height(8.dp))
                }

                if (shown.isEmpty()) {
                    item(key = "model-empty") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink.Surface)
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "没有匹配的模型，换个关键词或直接手填",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                        }
                    }
                } else {
                    itemsIndexed(shown, key = { _, m -> m.id }) { index, m ->
                        ModelRow(
                            model = m,
                            selected = m.id == cfg.model,
                            first = index == 0,
                            last = index == shown.lastIndex,
                            onClick = {
                                update(cfg.copy(model = m.id))
                                modelsExpanded = false
                                modelQuery = ""
                                scope.launch { listState.scrollToItem(1) }
                            }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(26.dp)) }

            item {
                SectionTitle("生成", "留白越多，她越自由")
                Spacer(Modifier.height(12.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("温度", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
                                Text(
                                    "越高越发散，角色扮演建议 0.7 – 1.0",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            Text(
                                String.format("%.2f", cfg.temperature),
                                style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Gold)
                            )
                        }
                        Slider(
                            value = cfg.temperature,
                            onValueChange = { update(cfg.copy(temperature = (it * 100).toInt() / 100f)) },
                            valueRange = 0f..1.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = Ink.Gold,
                                activeTrackColor = Ink.Gold,
                                inactiveTrackColor = Ink.SurfaceMax
                            )
                        )
                        Spacer(Modifier.height(10.dp))
                        EffortSelector(cfg, vm.modelMetaFor(cfg.model)) { update(cfg.copy(reasoningEffort = it)) }
                        Spacer(Modifier.height(14.dp))
                        StepperRow(
                            "单次回复上限",
                            "${cfg.maxTokens} tokens",
                            onMinus = { update(cfg.copy(maxTokens = (cfg.maxTokens - 100).coerceIn(300, 2400))) },
                            onPlus = { update(cfg.copy(maxTokens = (cfg.maxTokens + 100).coerceIn(300, 2400))) }
                        )
                        Spacer(Modifier.height(14.dp))
                        StepperRow(
                            "记忆间隔",
                            "每 ${cfg.memoryRounds} 轮",
                            onMinus = { update(cfg.copy(memoryRounds = (cfg.memoryRounds - 1).coerceIn(2, 20))) },
                            onPlus = { update(cfg.copy(memoryRounds = (cfg.memoryRounds + 1).coerceIn(2, 20))) }
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "每隔这么多轮，自动把对话压缩成一条记忆，注入之后的 prompt。",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
            }

            item {
                SectionTitle("状态引擎", "她为什么会变")
                Spacer(Modifier.height(12.dp))
                GlassCard(Modifier.fillMaxWidth(), color = Color(0xFF101015)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "每次回复，模型先输出一个状态块：",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Ink.Bg)
                                .border(1.dp, Ink.LineSoft, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                "<state>{\"m\":4,\"d\":3,\"de\":1,\"shame\":1,\"reason\":\"你表达了关心\"}</state>",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.GoldDeep, lineHeight = 17.sp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "[m] 心情 · [d] 依赖度 · [de] 开发度 · [shame] 羞耻度。四项是本轮增量（-8 ~ 8），应用后写回角色；下一轮 prompt 会带上新值，并要求表演匹配。模型没给状态块时，用语义规则兜底。",
                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
            }

            item {
                SectionTitle("关于")
                Spacer(Modifier.height(12.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        AboutRow("版本", "境 3.0.3 · 原生 Kotlin")
                        AboutRow("对话数据", "仅保存在本机，不上传")
                        AboutRow("密钥", "应用私有存储，不做云端同步")
                        AboutRow("离线", "无网络时可浏览角色，不能生成")
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "修改会自动保存。\n如果拉取模型失败，多半是地址缺少 /v1，或密钥没有模型列表权限；仍可直接手填模型名。",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                )
                Spacer(Modifier.height(34.dp))
            }
        }
    }
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Text(value, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
        }
        StepButton("−", onMinus)
        Spacer(Modifier.width(8.dp))
        StepButton("＋", onPlus)
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Ink.SurfaceHi)
            .border(1.dp, Ink.Line, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.TextDim))
    }
}

@Composable
private fun ModelProbe(m: ModelOption) {
    val valueColor = when (m.ctxSource) {
        CtxSource.API -> Ink.Text
        CtxSource.CATALOG, CtxSource.BUILTIN -> Ink.TextDim
        CtxSource.GUESS, CtxSource.NONE -> Ink.TextFaint
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("上下文", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint))
        Spacer(Modifier.width(6.dp))
        Text(
            if (m.contextTokens == null) "—" else m.context,
            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = valueColor)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            ModelCatalog.sourceLabel(m.ctxSource),
            style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint)
        )
        Spacer(Modifier.weight(1f))
        Text(
            when {
                m.reasoning && m.supportsEffort -> "思考模型 · 可调档"
                m.reasoning -> "思考模型"
                else -> "非思考模型"
            },
            style = TextStyle(
                fontFamily = Body,
                fontSize = 9.sp,
                color = if (m.reasoning) Ink.Blue else Ink.TextFaint
            )
        )
    }
}

@Composable
private fun EffortSelector(cfg: ApiConfig, meta: ModelOption, onChange: (String) -> Unit) {
    val efforts = remember(meta.id, meta.efforts) {
        val set = meta.efforts.toSet()
        val ordered = listOf("minimal", "low", "medium", "high", "xhigh").filter { it in set }
        if (ordered.isEmpty()) emptyList() else listOf("auto") + ordered
    }
    val enabled = meta.supportsEffort && efforts.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("思考强度", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Spacer(Modifier.weight(1f))
            if (!enabled) {
                Text(
                    if (meta.reasoning) "该模型不开放档位" else "当前模型不思考",
                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            if (enabled) "越高越慢，也越会推演；角色扮演建议「低」或「中」"
            else "只有 o 系 / gpt-5 / Claude 4 这类模型会真的思考，其余模型直接生成",
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
        )
        if (enabled) {
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                efforts.forEach { e ->
                    val selected = cfg.reasoningEffort == e || (e == "auto" && cfg.reasoningEffort !in efforts)
                    EffortChip(ModelCatalog.effortLabel(e), selected) { onChange(e) }
                }
            }
        }
    }
}

@Composable
private fun EffortChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Ink.Gold.copy(alpha = 0.13f) else Ink.SurfaceHi)
            .border(
                1.dp,
                if (selected) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 11.sp,
                color = if (selected) Ink.Gold else Ink.TextDim
            )
        )
    }
}

@Composable
private fun Chevron(up: Boolean) {
    Canvas(Modifier.size(11.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * (if (up) 0.66f else 0.34f))
            lineTo(w * 0.5f, h * (if (up) 0.32f else 0.68f))
            lineTo(w * 0.88f, h * (if (up) 0.66f else 0.34f))
        }
        drawPath(
            path,
            color = Ink.Gold,
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun ModelRow(
    model: ModelOption,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(
        topStart = if (first) 14.dp else 0.dp,
        topEnd = if (first) 14.dp else 0.dp,
        bottomStart = if (last) 14.dp else 0.dp,
        bottomEnd = if (last) 14.dp else 0.dp
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Ink.SurfaceHi else Ink.Surface)
            .clickable { onClick() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(13.dp)
                    .background(if (selected) Ink.Gold else Color.Transparent)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                model.id,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = Body,
                    fontSize = 12.sp,
                    color = if (selected) Ink.Gold else Ink.TextDim
                ),
                modifier = Modifier.weight(1f)
            )
            if (model.context != "—") {
                Spacer(Modifier.width(8.dp))
                Text(model.context, style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint))
            }
            if (model.reasoning) {
                Spacer(Modifier.width(6.dp))
                Text("推理", style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.Blue))
            }
            if (selected) {
                Spacer(Modifier.width(7.dp))
                Text("✓", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
            }
        }
        if (!last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 26.dp)
                    .height(1.dp)
                    .background(Ink.LineSoft)
            )
        }
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint))
        Spacer(Modifier.weight(1f))
        Text(value, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim))
    }
}
