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
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.DuoPayload
import com.airoleplay.app.domain.GameplayPayload
import com.airoleplay.app.domain.GroupPayload
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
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
    TemplateKinds.GROUP -> "群"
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
    // 下面这些字段不在提示词表单里露出，但编辑云端模板时要原样保留，不能保存一次就丢。
    val emoji: String = "🌙",
    val accent: Int = 0,
    val stats: List<StatDef> = emptyList(),
    val quickReplies: List<String> = emptyList()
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
        emoji = emoji,
        accent = accent,
        stats = stats,
        quickReplies = quickReplies,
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
            emoji = c.emoji,
            accent = c.accent,
            stats = c.stats,
            quickReplies = c.quickReplies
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
    onPublished: () -> Unit = {},
    /** 传入云端模板时进入编辑模式：表单全量回填，保存时覆盖原模板（含封面）。 */
    editing: TemplateItem? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chars = vm.data.value.characters.filterNot { it.builtIn }
    val edit = editing
    val editKind = edit?.let { TemplateKinds.kindOf(it) }.orEmpty()
    val startKind = if (edit != null) editKind else createKindOf(initialKind)

    val editSingle = remember(edit?.id, edit?.payload, startKind) {
        if (edit != null && startKind == TemplateKinds.SINGLE) {
            runCatching { createJson.decodeFromString(Character.serializer(), edit.payload) }.getOrNull()
        } else null
    }
    val editDuo = remember(edit?.id, edit?.payload, startKind) {
        if (edit != null && startKind == TemplateKinds.DUO) {
            runCatching { createJson.decodeFromString(DuoPayload.serializer(), edit.payload) }.getOrNull()
        } else null
    }
    val editGameplay = remember(edit?.id, edit?.payload, startKind) {
        if (edit != null && startKind == TemplateKinds.GAMEPLAY) {
            runCatching { createJson.decodeFromString(GameplayPayload.serializer(), edit.payload) }.getOrNull()
        } else null
    }
    val editGroup = remember(edit?.id, edit?.payload, startKind) {
        if (edit != null && startKind == TemplateKinds.GROUP) {
            runCatching { createJson.decodeFromString(GroupPayload.serializer(), edit.payload) }.getOrNull()
        } else null
    }
    val editStages = remember(editGameplay) {
        val gp = editGameplay ?: return@remember emptyList<StageDraft>()
        // 阶段里存的是角色名，编辑表单的勾选按角色表序号走（与新建页一致）。
        val roster = listOfNotNull(gp.character) + gp.cast
        gp.gameplay.stages.map { st ->
            StageDraft(
                title = st.title,
                goal = st.goal,
                rules = st.rules,
                intro = st.intro,
                cast = st.cast.mapNotNull { n ->
                    roster.indexOfFirst { it.name == n }.takeIf { it >= 0 }?.toString()
                }.distinct(),
                rounds = st.rounds
            )
        }
    }

    var kind by remember(edit?.id, initialKind) { mutableStateOf(startKind) }

    var solo by remember(edit?.id, edit?.payload) {
        mutableStateOf(
            editSingle?.let { PromptDraft.from(it) }
                ?: editGameplay?.character?.let { PromptDraft.from(it) }
                ?: PromptDraft()
        )
    }
    var duoA by remember(edit?.id, edit?.payload) {
        mutableStateOf(editDuo?.duo?.getOrNull(0)?.let { PromptDraft.from(it) } ?: PromptDraft())
    }
    var duoB by remember(edit?.id, edit?.payload) {
        mutableStateOf(editDuo?.duo?.getOrNull(1)?.let { PromptDraft.from(it) } ?: PromptDraft())
    }
    var relation by remember(edit?.id, edit?.payload) { mutableStateOf(editDuo?.relation.orEmpty()) }
    var charIdx by remember { mutableStateOf(0) }

    var taskTitle by remember(edit?.id, edit?.payload) { mutableStateOf(editGameplay?.gameplay?.title.orEmpty()) }
    var goal by remember(edit?.id, edit?.payload) { mutableStateOf(editGameplay?.gameplay?.goal.orEmpty()) }
    var rules by remember(edit?.id, edit?.payload) { mutableStateOf(editGameplay?.gameplay?.rules.orEmpty()) }
    var intro by remember(edit?.id, edit?.payload) { mutableStateOf(editGameplay?.gameplay?.intro.orEmpty()) }
    // 玩法模板的其他登场角色（solo 是主角，extras 是后续陆续认识的配角）与阶段草稿。
    var extras by remember(edit?.id, edit?.payload) {
        mutableStateOf(editGameplay?.cast?.map { PromptDraft.from(it) }.orEmpty())
    }
    var castIdx by remember { mutableStateOf(0) }
    var stages by remember(edit?.id, edit?.payload) { mutableStateOf(editStages) }

    // 群聊模板只在编辑模式进入（新建页仍只开放单/双/玩法三栏）。
    var groupMembers by remember(edit?.id, edit?.payload) {
        mutableStateOf(editGroup?.members?.map { PromptDraft.from(it) }.orEmpty())
    }
    var groupDesc by remember(edit?.id, edit?.payload) { mutableStateOf(editGroup?.desc.orEmpty()) }
    var groupIdx by remember { mutableStateOf(0) }

    var title by remember(kind, edit?.id) { mutableStateOf(edit?.title.orEmpty()) }
    var summary by remember(kind, edit?.id) { mutableStateOf(edit?.summary.orEmpty()) }
    var tag by remember(kind, edit?.id) { mutableStateOf(edit?.tag ?: defaultTagOf(kind)) }
    var coverPath by remember(edit?.id) { mutableStateOf<String?>(null) }
    var coverBytes by remember(edit?.id) { mutableStateOf<ByteArray?>(null) }
    var coverCleared by remember(edit?.id) { mutableStateOf(false) }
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
                coverCleared = false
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

    fun addGroupMember() {
        groupMembers = groupMembers + PromptDraft()
        groupIdx = groupMembers.size - 1
    }
    fun removeGroupMemberAt(index: Int) {
        if (groupMembers.size <= 3 || index !in groupMembers.indices) return
        groupMembers = groupMembers.filterIndexed { i, _ -> i != index }
        groupIdx = groupIdx.coerceAtMost(groupMembers.size - 1)
    }

    val ready = title.isNotBlank() && when (kind) {
        TemplateKinds.SINGLE -> solo.name.isNotBlank()
        TemplateKinds.DUO -> duoA.name.isNotBlank() && duoB.name.isNotBlank() && relation.isNotBlank()
        TemplateKinds.GAMEPLAY -> solo.name.isNotBlank() &&
            extras.all { it.name.isNotBlank() } &&
            gameCast.map { it.name.trim() }.distinct().size == gameCast.size &&
            stageDraftsValid(stages) &&
            (goal.isNotBlank() || stages.isNotEmpty())
        TemplateKinds.GROUP -> groupDesc.isNotBlank() &&
            groupMembers.size >= 3 &&
            groupMembers.all { it.name.isNotBlank() } &&
            groupMembers.map { it.name.trim() }.distinct().size == groupMembers.size
        else -> false
    }

    fun publish() {
        if (busy || kind.isEmpty()) return
        val cleanTitle = title.trim()
        val bad = when {
            cleanTitle.isBlank() -> "先填模板标题"
            kind == TemplateKinds.SINGLE && solo.name.isBlank() -> "先填角色昵称"
            kind == TemplateKinds.DUO && (duoA.name.isBlank() || duoB.name.isBlank()) -> "两个角色都要有昵称"
            kind == TemplateKinds.DUO && relation.isBlank() -> "写一句两人的关系"
            kind == TemplateKinds.GAMEPLAY && solo.name.isBlank() -> "先填主角昵称"
            kind == TemplateKinds.GAMEPLAY && extras.any { it.name.isBlank() } -> "配角也要有昵称"
            kind == TemplateKinds.GAMEPLAY && gameCast.map { it.name.trim() }.distinct().size < gameCast.size -> "角色昵称不能重复"
            kind == TemplateKinds.GAMEPLAY && stages.any { it.goal.isBlank() } -> "每个阶段都要写阶段目标"
            kind == TemplateKinds.GAMEPLAY && goal.isBlank() && stages.isEmpty() -> "玩法模板必须写任务目标"
            kind == TemplateKinds.GROUP && groupMembers.size < 3 -> "群聊模板至少需要 3 个成员"
            kind == TemplateKinds.GROUP && groupMembers.any { it.name.isBlank() } -> "每个成员都要有昵称"
            kind == TemplateKinds.GROUP && groupMembers.map { it.name.trim() }.distinct().size < groupMembers.size -> "成员昵称不能重复"
            kind == TemplateKinds.GROUP && groupDesc.isBlank() -> "写一句群聊简介"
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
            TemplateKinds.GAMEPLAY -> createJson.encodeToString(
                GameplayPayload.serializer(),
                GameplayPayload(
                    character = roster.first(),
                    gameplay = builtGameplay,
                    cast = roster.drop(1)
                )
            )
            else -> createJson.encodeToString(
                GroupPayload.serializer(),
                GroupPayload(
                    members = groupMembers.map { it.toCharacter().forTemplate() },
                    desc = groupDesc.trim()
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
            if (edit != null) {
                vm.cloud.updateTemplate(
                    id = edit.id,
                    title = cleanTitle,
                    summary = summary.trim(),
                    tag = tag.trim(),
                    payload = payload,
                    cover = coverBytes,
                    removeCover = coverCleared && coverBytes == null,
                    kind = kind
                ).onSuccess {
                    vm.say("模板已保存，云端列表已更新")
                    busy = false
                    onPublished()
                }.onFailure {
                    err = it.message ?: "保存失败"
                    busy = false
                }
            } else {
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
    }

    val headerTitle = when {
        edit != null -> "编辑${TemplateKinds.label(kind)}模板"
        kind == TemplateKinds.SINGLE -> "新建单人模板"
        kind == TemplateKinds.DUO -> "新建双人模板"
        kind == TemplateKinds.GAMEPLAY -> "新建玩法模板"
        else -> "新建模板"
    }
    val existingCover = edit?.cover.orEmpty()
    val hasRemoteCover = existingCover.isNotBlank() && !coverCleared
    val hasCover = coverPath != null || hasRemoteCover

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
                subtitle = when {
                    edit != null -> "可修改标题、全部内容与封面，保存后覆盖云端原模板"
                    kind.isEmpty() -> "先选类型，再照提示词写设定"
                    else -> "发布后取用者可以直接开聊"
                },
                onBack = onBack,
                trailing = {
                    if (kind.isNotEmpty() && edit == null) {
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
                            TemplateKinds.GROUP -> "群聊简介 + 每位成员的完整设定，保存后在「群聊」栏更新。"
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
                            when {
                                cp != null -> AsyncImage(
                                    model = File(cp),
                                    contentDescription = "模板封面",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                hasRemoteCover -> AsyncImage(
                                    model = CloudClient.BASE + existingCover,
                                    contentDescription = "模板封面",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                else -> Text(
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
                                when {
                                    edit == null && coverPath == null -> "可以传一张图，不传就用左边的字"
                                    edit == null -> "已选好，发布后显示在模板左侧"
                                    coverBytes != null -> "已选新封面，保存后替换模板左侧封面"
                                    coverCleared -> "保存后会移除当前封面"
                                    existingCover.isNotBlank() -> "当前云端封面，可换一张或去掉"
                                    else -> "还没有封面，可以选一张"
                                },
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ActionPill(if (picking) "读取中…" else if (hasCover) "换一张" else "选照片") {
                                    openPicker()
                                }
                                if (hasCover) {
                                    ActionPill("去掉") {
                                        coverPath = null
                                        coverBytes = null
                                        coverCleared = true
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
                        TemplateKinds.GAMEPLAY -> {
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
                        else -> {
                            JingField(
                                "群聊简介",
                                groupDesc,
                                { groupDesc = it },
                                minHeight = 80,
                                hint = "必填。这是什么地方、大家为什么凑在一起"
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label("群聊成员（至少 3 个）")
                                Spacer(Modifier.weight(1f))
                                ActionPill("＋ 添加成员") { addGroupMember() }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "每个成员都有完整人设，顺序就是群成员顺序；少于 3 人的群聊模板不能保存。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                            )
                            if (groupMembers.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    groupMembers.forEachIndexed { i, d ->
                                        ChoicePill(
                                            "成员 ${i + 1}" + (if (d.name.isNotBlank()) " · ${d.name}" else ""),
                                            selected = groupIdx == i
                                        ) { groupIdx = i }
                                    }
                                    if (groupIdx in groupMembers.indices && groupMembers.size > 3) {
                                        ActionPill("移除这个成员") { removeGroupMemberAt(groupIdx) }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            val gm = groupMembers.getOrElse(groupIdx) { PromptDraft() }
                            CharacterPromptForm(
                                draft = gm,
                                onChange = { next ->
                                    if (groupIdx in groupMembers.indices) {
                                        groupMembers = groupMembers.mapIndexed { i, d -> if (i == groupIdx) next else d }
                                    }
                                },
                                candidates = chars,
                                sectionLabel = "成员 ${groupIdx + 1} 提示词",
                                nameHint = "群里的一位成员"
                            )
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
                                    busy -> if (edit != null) "保存中…" else "发布中…"
                                    picking -> "读取照片…"
                                    edit != null -> "保存修改"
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
