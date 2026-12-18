package com.airoleplay.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.ImageStore
import com.airoleplay.app.data.StateMachine
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.DuoPayload
import com.airoleplay.app.domain.GameplayPayload
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.GameplayStageEditor
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.JingSegmentedControl
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.StageDraft
import com.airoleplay.app.ui.components.StateMachineEditor
import com.airoleplay.app.ui.components.stageDraftsValid
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val createJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

private fun createKindOf(raw: String): String = when (raw.trim().lowercase()) {
    TemplateKinds.DUO -> TemplateKinds.DUO
    TemplateKinds.GAMEPLAY -> TemplateKinds.GAMEPLAY
    TemplateKinds.SINGLE -> TemplateKinds.SINGLE
    else -> ""
}

private fun defaultTagOf(kind: String): String = when (kind) {
    TemplateKinds.DUO -> "双人"
    TemplateKinds.GAMEPLAY -> "玩法"
    else -> "人物"
}

private fun markOf(kind: String): String = when (kind) {
    TemplateKinds.DUO -> "双"
    TemplateKinds.GAMEPLAY -> "玩"
    else -> "单"
}

private fun splitAlt(text: String): List<String> =
    text.split(Regex("(?m)^\\s*---\\s*$")).map { it.trim() }.filter { it.isNotEmpty() }

/**
 * 新建模板时的单个角色草稿。
 *
 * 字段对齐现有单人角色编辑页（也是 SillyTavern 角色卡 V2/V3 最常用的一组）：
 * 昵称 / 一句话 / 角色描述 / 外貌特征 / 性格 / 场景 / 开场白 / 备选开场 /
 * 对话示例 / 补充设定 / 出图标签。双人模板放两份，玩法模板在主角之外再加任务。
 */
internal data class PromptDraft(
    val name: String = "",
    val tagline: String = "",
    val desc: String = "",
    val appearance: String = "",
    val appearanceTags: String = "",
    val persona: String = "",
    val scenario: String = "",
    val greeting: String = "",
    val altText: String = "",
    val example: String = "",
    val supplement: String = "",
    val machine: StateMachine? = null
) {
    fun toCharacter(): Character = Character(
        id = newId("c"),
        name = name.trim(),
        tagline = tagline.trim(),
        desc = desc.trim(),
        appearance = appearance.trim(),
        appearanceTags = appearanceTags.trim(),
        persona = persona.trim(),
        scenario = scenario.trim(),
        greeting = greeting.trim(),
        altGreetings = splitAlt(altText),
        example = example.trim(),
        supplement = supplement.trim(),
        stateMachine = machine?.clean(),
        createdAt = System.currentTimeMillis()
    )

    companion object {
        fun from(c: Character): PromptDraft = PromptDraft(
            name = c.name,
            tagline = c.tagline,
            desc = c.desc,
            appearance = c.appearance,
            appearanceTags = c.appearanceTags,
            persona = c.persona,
            scenario = c.scenario,
            greeting = c.greeting,
            altText = c.altGreetings.joinToString("\n---\n"),
            example = c.example,
            supplement = c.supplement,
            machine = c.stateMachine
        )
    }
}

/**
 * 新建模板页。
 *
 * 第一屏先选类型：单人 / 双人 / 玩法，再进入对应表单。模板页、设置里的云端入口都
 * 走这一页，不再要求先在本机建好角色再回来「上传」。
 *
 * 字段沿用现有单人提示词（也是 SillyTavern 角色卡 V2/V3 的常用切分）：
 * 描述负责「她是谁」，性格管表达方式，场景给开场处境，开场白负责第一印象，
 * 示例教口吻，补充设定每轮附带。双人就是把两份角色设定加一段关系；玩法再加
 * 任务目标与规则，发布后每轮注入【任务玩法】。
 */
@Composable
fun TemplateCreateScreen(
    vm: AppViewModel,
    initialKind: String = "",
    onBack: () -> Unit,
    onPublished: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chars = vm.data.value.characters.filterNot { it.builtIn }

    var kind by remember(initialKind) { mutableStateOf(createKindOf(initialKind)) }

    var solo by remember { mutableStateOf(PromptDraft()) }
    var duoA by remember { mutableStateOf(PromptDraft()) }
    var duoB by remember { mutableStateOf(PromptDraft()) }
    var relation by remember { mutableStateOf("") }
    var charIdx by remember { mutableStateOf(0) }

    var taskTitle by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf("") }
    var intro by remember { mutableStateOf("") }
    // 玩法模板的其他登场角色（solo 是主角，extras 是后续陆续认识的配角）与阶段草稿。
    var extras by remember { mutableStateOf(listOf<PromptDraft>()) }
    var castIdx by remember { mutableStateOf(0) }
    var stages by remember { mutableStateOf(listOf<StageDraft>()) }

    var title by remember(kind) { mutableStateOf("") }
    var summary by remember(kind) { mutableStateOf("") }
    var tag by remember(kind) { mutableStateOf(defaultTagOf(kind)) }
    var coverPath by remember { mutableStateOf<String?>(null) }
    var coverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        picking = true
        val path = ImageStore.import(context, uri)
        val bytes = path?.let { runCatching { File(it).readBytes() }.getOrNull() }
        when {
            path == null || bytes == null -> err = "这张图读不出来，换一张试试"
            bytes.size > 2 * 1024 * 1024 -> err = "照片超过 2 MB，换一张小一点的"
            else -> {
                coverPath = path
                coverBytes = bytes
                err = null
            }
        }
        picking = false
    }
    val openPicker = {
        err = null
        if (!picking) {
            runCatching {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Unit
        }
    }

    val gameCast = listOf(solo) + extras
    val gameCastDraft = gameCast.getOrElse(castIdx) { solo }
    fun setGameCastDraft(next: PromptDraft) {
        if (castIdx <= 0) solo = next
        else extras = extras.mapIndexed { i, d -> if (i == castIdx - 1) next else d }
    }
    fun addGameCast() {
        extras = extras + PromptDraft()
        castIdx = extras.size
    }
    fun removeGameCastAt(index: Int) {
        if (index <= 0 || index > extras.size) return
        extras = extras.filterIndexed { i, _ -> i != index - 1 }
        // 阶段里引用的角色 key 是序号，删掉中间一位后要把它后面的序号往前挪
        stages = stages.map { st ->
            st.copy(cast = st.cast.mapNotNull { key ->
                val n = key.toIntOrNull() ?: return@mapNotNull key
                when {
                    n == index -> null
                    n > index -> (n - 1).toString()
                    else -> key
                }
            })
        }
        castIdx = castIdx.coerceAtMost(extras.size)
    }
    val gameCastChoices = (listOf("0" to solo.name) +
        extras.mapIndexed { i, d -> "${i + 1}" to d.name })
        .filter { it.second.isNotBlank() }

    val ready = title.isNotBlank() && when (kind) {
        TemplateKinds.SINGLE -> solo.name.isNotBlank() && solo.machine?.clean()?.problem() == null
        TemplateKinds.DUO -> duoA.name.isNotBlank() && duoB.name.isNotBlank() && relation.isNotBlank()
        TemplateKinds.GAMEPLAY -> solo.name.isNotBlank() &&
            extras.all { it.name.isNotBlank() } &&
            gameCast.map { it.name.trim() }.distinct().size == gameCast.size &&
            stageDraftsValid(stages) &&
            gameCast.all { it.machine?.clean()?.problem() == null } &&
            (goal.isNotBlank() || stages.isNotEmpty())
        else -> false
    }

    fun publish() {
        if (busy || kind.isEmpty()) return
        val cleanTitle = title.trim()
        val singleMachineErr = if (kind == TemplateKinds.SINGLE) solo.machine?.clean()?.problem() else null
        val castMachineErr = if (kind == TemplateKinds.GAMEPLAY) {
            gameCast.firstNotNullOfOrNull { d ->
                d.machine?.clean()?.problem()?.let { p ->
                    val who = d.name.trim().ifBlank { "角色" }
                    "状态机（$who）：$p"
                }
            }
        } else null
        val bad = when {
            cleanTitle.isBlank() -> "先填模板标题"
            kind == TemplateKinds.SINGLE && solo.name.isBlank() -> "先填角色昵称"
            singleMachineErr != null -> singleMachineErr
            castMachineErr != null -> castMachineErr
            kind == TemplateKinds.DUO && (duoA.name.isBlank() || duoB.name.isBlank()) -> "两个角色都要有昵称"
            kind == TemplateKinds.DUO && relation.isBlank() -> "写一句两人的关系"
            kind == TemplateKinds.GAMEPLAY && solo.name.isBlank() -> "先填主角昵称"
            kind == TemplateKinds.GAMEPLAY && extras.any { it.name.isBlank() } -> "配角也要有昵称"
            kind == TemplateKinds.GAMEPLAY && gameCast.map { it.name.trim() }.distinct().size < gameCast.size -> "角色昵称不能重复"
            kind == TemplateKinds.GAMEPLAY && stages.any { it.goal.isBlank() } -> "每个阶段都要写阶段目标"
            kind == TemplateKinds.GAMEPLAY && goal.isBlank() && stages.isEmpty() -> "玩法模板必须写任务目标"
            else -> null
        }
        if (bad != null) {
            err = bad
            return
        }
        val roster = gameCast.map { it.toCharacter().forTemplate() }
        val namesByKey = roster.mapIndexed { i, c -> i.toString() to c.name }.toMap()
        val builtGameplay = Gameplay(
            title = taskTitle.trim(),
            goal = goal.trim(),
            rules = rules.trim(),
            intro = intro.trim(),
            stages = stages.map { it.toStage(namesByKey) }.filter { it.hasContent() }
        ).clean()
        val payload = when (kind) {
            TemplateKinds.SINGLE -> createJson.encodeToString(
                Character.serializer(),
                solo.toCharacter().forTemplate()
            )
            TemplateKinds.DUO -> createJson.encodeToString(
                DuoPayload.serializer(),
                DuoPayload(
                    duo = listOf(duoA.toCharacter().forTemplate(), duoB.toCharacter().forTemplate()),
                    relation = relation.trim()
                )
            )
            else -> createJson.encodeToString(
                GameplayPayload.serializer(),
                GameplayPayload(
                    character = roster.first(),
                    gameplay = builtGameplay,
                    cast = roster.drop(1)
                )
            )
        }
        if (kind == TemplateKinds.GAMEPLAY && !builtGameplay.valid()) {
            err = "玩法模板必须写任务目标"
            return
        }
        busy = true
        err = null
        scope.launch {
            vm.cloud.uploadTemplate(
                title = cleanTitle,
                summary = summary.trim(),
                tag = tag.trim(),
                payload = payload,
                cover = coverBytes,
                kind = kind
            ).onSuccess {
                val label = TemplateKinds.label(kind)
                vm.say("${label}模板已发布，模板页「${label}」可以看到")
                busy = false
                onPublished()
            }.onFailure {
                err = it.message ?: "发布失败"
                busy = false
            }
        }
    }

    val headerTitle = when (kind) {
        TemplateKinds.SINGLE -> "新建单人模板"
        TemplateKinds.DUO -> "新建双人模板"
        TemplateKinds.GAMEPLAY -> "新建玩法模板"
        else -> "新建模板"
    }

    Backdrop {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            ScreenHeader(
                title = headerTitle,
                subtitle = if (kind.isEmpty()) "先选类型，再照提示词写设定" else "发布后取用者可以直接开聊",
                onBack = onBack,
                trailing = {
                    if (kind.isNotEmpty()) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.SurfaceHi)
                                .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                                .clickable {
                                    kind = ""
                                    err = null
                                }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "换类型",
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 11.5.sp,
                                    color = Ink.TextDim, fontWeight = FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 28.dp)
            ) {
                if (kind.isEmpty()) {
                    Text(
                        "三种模板用不同的提示词结构。选一个类型开始写，发布后直接出现在模板页对应分栏。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                    )
                    Spacer(Modifier.height(14.dp))
                    KindOption(
                        title = "单人模板",
                        badge = "单",
                        desc = "一个角色 + 完整人设、开场白与对话示例，字段沿用现有单人提示词。",
                        points = "适合单个角色卡：描述 / 外貌 / 性格 / 场景 / 开场白 / 示例 / 补充设定"
                    ) { kind = TemplateKinds.SINGLE }
                    Spacer(Modifier.height(11.dp))
                    KindOption(
                        title = "双人模板",
                        badge = "双",
                        desc = "两个角色各自一套独立人设，再写清两人的关系，同场互动。",
                        points = "两个角色分别填提示词，关系会写进群聊简介并每轮注入"
                    ) { kind = TemplateKinds.DUO }
                    Spacer(Modifier.height(11.dp))
                    KindOption(
                        title = "玩法模板",
                        badge = "玩",
                        desc = "一个角色 + 任务目标与规则，每轮推动任务向前一步。",
                        points = "任务目标必填；开局提示与失败条件可选"
                    ) { kind = TemplateKinds.GAMEPLAY }

                    Spacer(Modifier.height(18.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "为什么这样分",
                                style = TextStyle(fontFamily = Display, fontSize = 14.sp, color = Ink.Text)
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "单人字段沿用本机角色编辑页和 SillyTavern 角色卡 V2/V3 的常用切分：" +
                                    "描述管「她是谁」，性格管表达方式，场景给开场处境，开场白决定第一印象，" +
                                    "对话示例教口吻，补充设定每轮附带。双人把两份设定加一段关系；玩法在主角之上再加任务，" +
                                    "发布后每轮注入【任务玩法】。群聊模板与技能仍可在设置 → 云端上传。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                            )
                        }
                    }
                } else {
                    Text(
                        when (kind) {
                            TemplateKinds.SINGLE -> "给这个角色写一套完整设定，发布后别人在「单人」栏取用。"
                            TemplateKinds.DUO -> "两份角色设定 + 一段关系，发布后别人在「双人」栏取用。"
                            else -> "主角设定 + 任务玩法，发布后别人在「玩法」栏取用。"
                        },
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                    )
                    Spacer(Modifier.height(14.dp))

                    Label("模板信息")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .width(58.dp)
                                .height(74.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Ink.SurfaceMax)
                                .clickable { openPicker() },
                            contentAlignment = Alignment.Center
                        ) {
                            val cp = coverPath
                            if (cp != null) {
                                AsyncImage(
                                    model = File(cp),
                                    contentDescription = "模板封面",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    markOf(kind),
                                    style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.GoldDeep)
                                )
                            }
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Ink.Gold),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("＋", style = TextStyle(fontSize = 11.sp, color = Ink.OnGold))
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("封面", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (coverPath == null) "可以传一张图，不传就用左边的字" else "已选好，发布后显示在模板左侧",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionPill(if (picking) "读取中…" else if (coverPath == null) "选照片" else "换一张") {
                                    openPicker()
                                }
                                if (coverPath != null) {
                                    ActionPill("去掉") {
                                        coverPath = null
                                        coverBytes = null
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    JingField("模板标题", title, { title = it }, singleLine = true, hint = "最多 40 字")
                    Spacer(Modifier.height(12.dp))
                    JingField("一句话简介", summary, { summary = it }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    JingField("标签", tag, { tag = it }, singleLine = true)
                    Spacer(Modifier.height(20.dp))

                    when (kind) {
                        TemplateKinds.SINGLE -> {
                            CharacterPromptForm(
                                draft = solo,
                                onChange = { solo = it },
                                candidates = chars,
                                sectionLabel = "单人提示词"
                            )
                            Spacer(Modifier.height(20.dp))
                            StateMachineEditor(
                                machine = solo.machine,
                                onChange = { solo = solo.copy(machine = it) }
                            )
                        }
                        TemplateKinds.DUO -> {
                            JingField(
                                "两人的关系",
                                relation,
                                { relation = it },
                                hint = "必填",
                                placeholder = "写成既成事实，例如「表姐妹，认识多年，互相拆台」"
                            )
                            Spacer(Modifier.height(16.dp))
                            Label("两个角色")
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "每一边都有一套独立人设；顺序就是每轮开口的顺序。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                            Spacer(Modifier.height(8.dp))
                            JingSegmentedControl(
                                items = listOf("角色 A", "角色 B"),
                                selectedIndex = charIdx,
                                onSelect = { charIdx = it },
                                modifier = Modifier.fillMaxWidth(),
                                fillWidth = true
                            )
                            Spacer(Modifier.height(12.dp))
                            CharacterPromptForm(
                                draft = if (charIdx == 0) duoA else duoB,
                                onChange = { if (charIdx == 0) duoA = it else duoB = it },
                                candidates = chars,
                                sectionLabel = if (charIdx == 0) "角色 A 提示词" else "角色 B 提示词",
                                nameHint = if (charIdx == 0) "第一个开口的角色" else "第二个开口的角色"
                            )
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label("登场角色")
                                Spacer(Modifier.weight(1f))
                                ActionPill("＋ 添加配角") { addGameCast() }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "主角先登场；配角会在后续阶段陆续认识，未出场前不会出现在剧情里。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                            if (gameCast.size > 1 || castIdx > 0) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    gameCast.forEachIndexed { i, d ->
                                        ChoicePill(
                                            if (i == 0) "主角" else "配角 $i" + (if (d.name.isNotBlank()) " · ${d.name}" else ""),
                                            selected = castIdx == i
                                        ) { castIdx = i }
                                    }
                                    if (castIdx > 0) {
                                        ActionPill("移除这个配角") { removeGameCastAt(castIdx) }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            CharacterPromptForm(
                                draft = gameCastDraft,
                                onChange = { setGameCastDraft(it) },
                                candidates = chars,
                                sectionLabel = if (castIdx == 0) "主角提示词" else "配角提示词",
                                nameHint = if (castIdx == 0) "承担任务的主角" else "后续阶段才会认识的角色"
                            )
                            Spacer(Modifier.height(20.dp))
                            StateMachineEditor(
                                machine = gameCastDraft.machine,
                                onChange = { setGameCastDraft(gameCastDraft.copy(machine = it)) },
                                note = "玩法里每个登场角色都可以有自己独立的状态机：各自用一条数值驱动行为阶段，进入剧情后才生效。双人与群聊不支持状态机。"
                            )
                            Spacer(Modifier.height(18.dp))
                            Label("任务玩法")
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "发布后每轮注入【任务玩法】，模型会围绕目标推进剧情，也不会替玩家直接完成；也可以下面分阶段写，让角色一个个登场。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                            Spacer(Modifier.height(10.dp))
                            JingField("任务名称", taskTitle, { taskTitle = it }, singleLine = true, hint = "可留空")
                            Spacer(Modifier.height(12.dp))
                            JingField(
                                "任务目标", goal, { goal = it }, minHeight = 80,
                                hint = if (stages.isEmpty()) "必填" else "总目标，可留空；已写阶段时以各阶段目标为准"
                            )
                            Spacer(Modifier.height(12.dp))
                            JingField("规则 / 失败条件", rules, { rules = it }, minHeight = 70, hint = "可留空")
                            Spacer(Modifier.height(12.dp))
                            JingField("开局提示", intro, { intro = it }, minHeight = 64, hint = "可留空")
                            Spacer(Modifier.height(20.dp))
                            GameplayStageEditor(stages = stages, onChange = { stages = it }, castChoices = gameCastChoices)
                        }
                    }

                    if (err != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
                    }

                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) { GhostButton("取消") { onBack() } }
                        Box(Modifier.weight(1.2f)) {
                            PrimaryButton(
                                text = when {
                                    busy -> "发布中…"
                                    picking -> "读取照片…"
                                    else -> "发布到云端"
                                },
                                enabled = !busy && !picking && ready
                            ) { publish() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindOption(
    title: String,
    badge: String,
    desc: String,
    points: String,
    onClick: () -> Unit
) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.Gold.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(badge, style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Gold))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.Text))
                Spacer(Modifier.height(3.dp))
                Text(
                    desc,
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 17.sp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    points,
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text("›", style = TextStyle(fontSize = 20.sp, color = Ink.Gold))
        }
    }
}

@Composable
private fun CharacterPromptForm(
    draft: PromptDraft,
    onChange: (PromptDraft) -> Unit,
    candidates: List<Character>,
    sectionLabel: String,
    nameHint: String = "她的名字"
) {
    Column {
        Label(sectionLabel)
        if (candidates.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "可以从本机角色带入，带入后仍可继续改",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
            )
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ChoicePill("空白", selected = draft.name.isBlank()) { onChange(PromptDraft()) }
                candidates.take(8).forEach { c ->
                    ChoicePill(c.name, selected = draft.name == c.name) { onChange(PromptDraft.from(c)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        JingField(
            "昵称", draft.name, { onChange(draft.copy(name = it)) },
            placeholder = nameHint, singleLine = true
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "一句话", draft.tagline, { onChange(draft.copy(tagline = it)) },
            placeholder = "身份 · 气质，例如「星港引航员 · 冷静克制」", singleLine = true
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "角色描述", draft.desc, { onChange(draft.copy(desc = it)) },
            placeholder = "年龄、职业、习惯性动作、说话的方式……她是谁，越具体越像一个人。",
            minHeight = 100
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "外貌特征", draft.appearance, { onChange(draft.copy(appearance = it)) },
            placeholder = "发色与长度、瞳色、身高体型、常穿的衣服、身上能一眼认出的细节。",
            minHeight = 90
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "性格", draft.persona, { onChange(draft.copy(persona = it)) },
            placeholder = "她如何表达在意？生气时是什么样子？有什么不肯说出口的事？",
            minHeight = 90
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "场景", draft.scenario, { onChange(draft.copy(scenario = it)) },
            placeholder = "你们此刻在哪里？光线、声音、气味。",
            minHeight = 70
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "开场白", draft.greeting, { onChange(draft.copy(greeting = it)) },
            placeholder = "新对话的第一句话，可以带动作描写。",
            minHeight = 90
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "备选开场", draft.altText, { onChange(draft.copy(altText = it)) },
            placeholder = "每段之间用 --- 分隔，新开对话时随机选一条。",
            minHeight = 70,
            hint = "可留空"
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "对话示例", draft.example, { onChange(draft.copy(example = it)) },
            placeholder = "用户：……\n她：……",
            minHeight = 80,
            hint = "教她说话的方式"
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "补充设定", draft.supplement, { onChange(draft.copy(supplement = it)) },
            placeholder = "每轮附带在提示词里，用来纠正或临时加规则。",
            minHeight = 90,
            hint = "优先级最高"
        )
        Spacer(Modifier.height(14.dp))
        JingField(
            "出图标签", draft.appearanceTags, { onChange(draft.copy(appearanceTags = it)) },
            placeholder = "留空则按「外貌特征」自动翻译",
            minHeight = 56,
            hint = "可留空"
        )
    }
}

@Composable
private fun ChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold else Ink.SurfaceHi)
            .border(1.dp, if (selected) Ink.Gold else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 11.sp,
                color = if (selected) Ink.OnGold else Ink.TextDim,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Ink.Line, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim))
    }
}
