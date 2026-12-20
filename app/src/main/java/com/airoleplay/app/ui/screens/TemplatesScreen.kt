package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.newId
import com.airoleplay.app.domain.DuoPayload
import com.airoleplay.app.domain.GameplayPayload
import com.airoleplay.app.domain.GroupPayload
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.EventItem
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.HLine
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.JingSegmentedControl
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.StateBars
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import androidx.compose.foundation.layout.navigationBarsPadding

private val tplJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * 模板页。
 *
 * 3.24.0 起必须登录：服务端把列表、详情、取用都改成了鉴权接口，
 * 封面走带签名的临时地址。未登录时这里只给一张登录引导卡，
 * 连搜索框都不出现，免得让人以为「搜不到」是网络问题。
 * 管理员在设置页上传，这里只管展示与取用。
 */
@Composable
fun TemplatesScreen(
    vm: AppViewModel,
    onOpenCharacter: (String) -> Unit,
    onOpenAuth: () -> Unit = {},
    /** 导入双人模板后跳到群聊。 */
    onOpenGroup: (String) -> Unit = {},
    preview: List<TemplateItem>? = null,
    /** 从首页「玩法」入口进来时直接落在对应 tab。 */
    initialKind: String = "",
    /** 管理员点「＋ 新建」：进入新建模板页，先选 单人 / 双人 / 玩法。 */
    onCreateTemplate: (String) -> Unit = {}
) {
    var items by remember { mutableStateOf(preview.orEmpty()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var kindTab by rememberSaveable { mutableStateOf(TemplateKinds.normalize(initialKind)) }
    var detail by remember { mutableStateOf<TemplateItem?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailErr by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    var delTarget by remember { mutableStateOf<TemplateItem?>(null) }
    /** 长按模板弹出的三项操作（置顶 / 编辑 / 删除）作用对象。 */
    var actionTarget by remember { mutableStateOf<TemplateItem?>(null) }
    /** 置顶请求或编辑前拉取正文时的忙碌态，防连点。 */
    var actionBusy by remember { mutableStateOf(false) }
    /** 正在编辑的模板（已拉取完整正文）；非 null 时整页切成编辑表单。 */
    var editTarget by remember { mutableStateOf<TemplateItem?>(null) }
    /** 管理员正在配置概率事件的模板。普通用户永远为 null。 */
    var eventTarget by remember { mutableStateOf<TemplateItem?>(null) }
    var deleting by remember { mutableStateOf(false) }
    // me 是快照状态，登录/退出会触发重组；普通用户拿不到长按，服务端也会再拦一道
    val isAdmin = vm.cloud.me?.isAdmin == true
    val loggedIn = vm.cloud.loggedIn
    val scope = rememberCoroutineScope()
    val counts = TemplateKinds.ALL.associateWith { k -> items.count { TemplateKinds.kindOf(it) == k } }
    val shown = items.filter { TemplateKinds.kindOf(it) == kindTab }
        .sortedWith(compareByDescending<TemplateItem> { it.pinned }.thenByDescending { it.createdAt })

    // 列表接口只给摘要，正文要在点开时单独拉一次；不然 payload 为空，按钮永远是灰的。
    fun openDetail(item: TemplateItem, force: Boolean = false) {
        detail = item
        detailErr = null
        if (!force && item.payload.isNotBlank()) {
            detailLoading = false
            return
        }
        detailLoading = true
        scope.launch {
            vm.cloud.template(item.id)
                .onSuccess { full ->
                    detail = full
                    detailLoading = false
                }
                .onFailure {
                    detailErr = it.message ?: "读取失败"
                    detailLoading = false
                }
        }
    }

    // 账号可能在后台被提成管理员，进页面刷一次身份，长按入口才不会缺席。
    // 失败（离线、token 过期）不影响浏览：列表本身是公开接口。
    LaunchedEffect(Unit) {
        if (vm.cloud.loggedIn) vm.cloud.refreshMe()
    }

    LaunchedEffect(tick, loggedIn) {
        if (preview != null) {
            loading = false
            return@LaunchedEffect
        }
        if (!loggedIn) {
            items = emptyList()
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        vm.cloud.templates(q).onSuccess {
            items = it
            loading = false
        }.onFailure {
            error = it.message
            loading = false
        }
    }

    val editing = editTarget
    if (editing != null) {
        TemplateCreateScreen(
            vm = vm,
            initialKind = TemplateKinds.kindOf(editing),
            onBack = { editTarget = null },
            onPublished = {
                editTarget = null
                detail = null
                detailErr = null
                tick++
                toast = "已保存修改，云端模板已更新"
            },
            editing = editing
        )
        return
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("模板", style = TextStyle(fontFamily = Display, fontSize = 28.sp, color = Ink.Text))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "别人写好的角色，取来即用",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    if (loggedIn && isAdmin) {
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Ink.Gold)
                                .clickable { onCreateTemplate("") }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                "＋ 新建",
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 12.sp,
                                    color = Ink.OnGold, fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
                if (loggedIn) {
                    // 模板列表按类型分区：双人卡不再和单人卡混在一起
                    Spacer(Modifier.height(12.dp))
                    JingSegmentedControl(
                        items = TemplateKinds.ALL.map { "${TemplateKinds.label(it)} ${counts[it] ?: 0}" },
                        selectedIndex = TemplateKinds.ALL.indexOf(kindTab).coerceAtLeast(0),
                        onSelect = { kindTab = TemplateKinds.ALL[it] },
                        modifier = Modifier.fillMaxWidth(),
                        fillWidth = true
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            JingField("", q, { q = it }, placeholder = "搜名字、简介或标签", singleLine = true)
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Ink.SurfaceMax)
                                .clickable { tick++ }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("搜索", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                        }
                    }
                }
                // 长按是隐藏手势，给管理员留一行说明，不然没人会去试
                if (loggedIn && isAdmin) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "管理员：长按任意模板可置顶、编辑或删除",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                    )
                }
            }

            when {
                !loggedIn && preview == null -> LoginGate(onOpenAuth)
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("读取中…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
                }
                error != null -> EmptyState(
                    title = "没能连上模板库",
                    desc = error ?: "",
                    action = "重试"
                ) { tick++ }
                shown.isEmpty() -> EmptyState(
                    title = "还没有${TemplateKinds.label(kindTab)}模板",
                    desc = "管理员可以在设置 → 云端里，把${TemplateKinds.label(kindTab)}模板发布到这里",
                    action = "刷新"
                ) { tick++ }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 4.dp, 20.dp, 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(shown, key = { it.id }) { t ->
                        TemplateCard(
                            t = t,
                            onClick = { openDetail(t) },
                            onLongClick = if (isAdmin) {
                                { actionTarget = t }
                            } else null
                        )
                    }
                }
            }
        }
    }

    detail?.let { t ->
        TemplateDetail(
            t = t,
            loading = detailLoading,
            error = detailErr,
            onRetry = { openDetail(t, force = true) },
            onDismiss = {
                detail = null
                detailErr = null
            },
            onOpenEvents = if (isAdmin) ({ eventTarget = t }) else null,
            onUse = {
                val kind = TemplateKinds.kindOf(t)
                val now = System.currentTimeMillis()
                // 同一个模板重复点取用不该再复制一份人：本机已经有来自这个模板的同名角色就复用它，
                // 已经建过的房间（成员完全一致）也直接打开，不重复计数。
                fun existingOf(src: Character): Character? = vm.store.data.value.characters.firstOrNull {
                    !it.builtIn && it.tplId == t.id && it.name.trim() == src.name.trim()
                }
                fun existingGroupOf(ids: List<String>): GroupChat? =
                    vm.store.data.value.groups.firstOrNull { it.memberIds.toSet() == ids.toSet() }
                fun markTaken() {
                    items = items.map { if (it.id == t.id) it.copy(downloads = it.downloads + 1) else it }
                    // 计数是锦上添花，失败也不该挡着用户用
                    scope.launch { vm.cloud.takeTemplate(t.id) }
                }
                when (kind) {
                    TemplateKinds.DUO -> {
                        val duoPayload = runCatching {
                            tplJson.decodeFromString(DuoPayload.serializer(), t.payload)
                        }.getOrNull()
                        val pair = duoPayload?.duo
                        if (pair == null || pair.size != 2) {
                            toast = "这个双人模板的内容读不出来"
                        } else {
                            // 两个角色都记下来源模板：概率事件对两个人都生效
                            val oldA = existingOf(pair[0])
                            val oldB = existingOf(pair[1])
                            val a = oldA ?: pair[0].forTemplate()
                                .copy(id = newId("c"), createdAt = now, tplId = t.id)
                                .also { vm.store.upsertCharacter(it) }
                            val b = oldB ?: pair[1].forTemplate()
                                .copy(id = newId("c"), createdAt = now, tplId = t.id)
                                .also { vm.store.upsertCharacter(it) }
                            val existingGroup = existingGroupOf(listOf(a.id, b.id))
                            val g = existingGroup ?: GroupChat(
                                id = newId("g"),
                                name = t.title,
                                memberIds = listOf(a.id, b.id),
                                // 关系写在群聊简介里：双人的提示词每轮都要用它
                                desc = duoPayload.relation.ifBlank { t.summary },
                                createdAt = now
                            ).also { vm.saveGroup(it) }
                            val fresh = oldA == null || oldB == null || existingGroup == null
                            if (fresh) markTaken()
                            detail = null
                            toast = if (fresh) "已加入双人场景：${a.name} 与 ${b.name}"
                            else "已在这个双人场景里：${a.name} 与 ${b.name}"
                            onOpenGroup(g.id)
                        }
                    }
                    TemplateKinds.GAMEPLAY -> {
                        val p = runCatching {
                            tplJson.decodeFromString(GameplayPayload.serializer(), t.payload)
                        }.getOrNull()
                        val base = p?.character
                        val task = p?.gameplay?.clean()
                        if (p == null || base == null || task == null || !task.valid()) {
                            toast = "这个玩法模板的内容读不出来"
                        } else if (task.stages.isNotEmpty()) {
                            // 循序渐进玩法：全部登场角色建成多人场，未解锁的人留在角色表里但暂不登场。
                            val all = (listOfNotNull(p.character) + p.cast).filter { it.name.isNotBlank() }
                            val names = all.map { it.name }.toSet()
                            val missing = task.stages.flatMap { it.cast }.filter { it !in names }
                            if (all.isEmpty() || missing.isNotEmpty()) {
                                toast = "玩法模板的阶段角色对不上，内容读不出来"
                            } else {
                                val olds = all.map { existingOf(it) }
                                val created = all.mapIndexed { i, c ->
                                    olds[i] ?: c.forTemplate()
                                        .copy(id = newId("c"), createdAt = now, tplId = t.id)
                                        .also { vm.store.upsertCharacter(it) }
                                }
                                val ids = created.map { it.id }
                                val existingGroup = existingGroupOf(ids)
                                val g = existingGroup ?: GroupChat(
                                    id = newId("g"),
                                    name = t.title,
                                    memberIds = ids,
                                    desc = task.intro.ifBlank { t.summary },
                                    gameplay = task,
                                    createdAt = now
                                ).also { vm.saveGroup(it) }
                                val fresh = olds.any { it == null } || existingGroup == null
                                if (fresh) markTaken()
                                detail = null
                                toast = if (fresh) "已加入渐进玩法：${t.title}（${task.stages.size} 个阶段）"
                                else "已在这个渐进玩法里：${t.title}（${task.stages.size} 个阶段）"
                                onOpenGroup(g.id)
                            }
                        } else {
                            val existing = existingOf(base)
                            if (existing != null) {
                                detail = null
                                toast = "已在人物里：${existing.name}"
                                onOpenCharacter(existing.id)
                            } else {
                                val copy = base.forTemplate().copy(
                                    id = newId("c"),
                                    createdAt = now,
                                    tplId = t.id,
                                    gameplay = task
                                )
                                vm.store.upsertCharacter(copy)
                                markTaken()
                                detail = null
                                toast = "已加入玩法：${copy.name}"
                                onOpenCharacter(copy.id)
                            }
                        }
                    }
                    TemplateKinds.GROUP -> {
                        val p = runCatching {
                            tplJson.decodeFromString(GroupPayload.serializer(), t.payload)
                        }.getOrNull()
                        val members = p?.members.orEmpty()
                        if (members.size < 3) {
                            toast = "这个群聊模板的内容读不出来"
                        } else {
                            val olds = members.map { existingOf(it) }
                            val created = members.mapIndexed { i, m ->
                                olds[i] ?: m.forTemplate()
                                    .copy(id = newId("c"), createdAt = now, tplId = t.id)
                                    .also { vm.store.upsertCharacter(it) }
                            }
                            val ids = created.map { it.id }
                            val existingGroup = existingGroupOf(ids)
                            val g = existingGroup ?: GroupChat(
                                id = newId("g"),
                                name = t.title,
                                memberIds = ids,
                                desc = p?.desc?.ifBlank { t.summary }.orEmpty(),
                                createdAt = now
                            ).also { vm.saveGroup(it) }
                            val fresh = olds.any { it == null } || existingGroup == null
                            if (fresh) markTaken()
                            detail = null
                            toast = if (fresh) "已加入群聊：${t.title}（${created.size} 人）"
                            else "已在这个群聊里：${t.title}（${created.size} 人）"
                            onOpenGroup(g.id)
                        }
                    }
                    else -> {
                        val c = runCatching { tplJson.decodeFromString(Character.serializer(), t.payload) }.getOrNull()
                        if (c == null) {
                            toast = "这个模板的内容读不出来"
                        } else {
                            val existing = existingOf(c)
                            if (existing != null) {
                                // 已经取过这个模板了：直接打开原来那个，不再新建同名副本
                                detail = null
                                toast = "已在人物里：${existing.name}"
                                onOpenCharacter(existing.id)
                            } else {
                                // 记下来源模板：这个角色以后每轮都要凭它向服务端掷概率事件的骰子
                                val copy = c.forTemplate().copy(
                                    id = newId("c"),
                                    createdAt = now,
                                    tplId = t.id
                                )
                                vm.store.upsertCharacter(copy)
                                markTaken()
                                detail = null
                                toast = "已加入人物：${copy.name}"
                                onOpenCharacter(copy.id)
                            }
                        }
                    }
                }
            }
        )
    }

    actionTarget?.let { t ->
        TemplateActionsDialog(
            t = t,
            busy = actionBusy,
            onDismiss = { if (!actionBusy) actionTarget = null },
            onPin = {
                if (!actionBusy) {
                    actionBusy = true
                    val next = !t.pinned
                    scope.launch {
                        vm.cloud.setTemplatePinned(t.id, next)
                            .onSuccess {
                                items = items.map { if (it.id == t.id) it.copy(pinned = next) else it }
                                toast = if (next) "已置顶《${t.title}》" else "已取消置顶《${t.title}》"
                                actionTarget = null
                            }
                            .onFailure { toast = it.message ?: if (next) "置顶失败" else "取消置顶失败" }
                        actionBusy = false
                    }
                }
            },
            onEdit = {
                if (!actionBusy) {
                    actionBusy = true
                    scope.launch {
                        vm.cloud.template(t.id)
                            .onSuccess {
                                actionTarget = null
                                editTarget = it
                            }
                            .onFailure { toast = it.message ?: "读取模板失败" }
                        actionBusy = false
                    }
                }
            },
            onDelete = {
                actionTarget = null
                delTarget = t
            }
        )
    }

    delTarget?.let { t ->
        DeleteTemplateDialog(
            t = t,
            busy = deleting,
            onDismiss = { if (!deleting) delTarget = null },
            onConfirm = {
                if (!deleting) {
                    deleting = true
                    scope.launch {
                        vm.cloud.deleteTemplate(t.id)
                            .onSuccess {
                                items = items.filterNot { it.id == t.id }
                                if (detail?.id == t.id) {
                                    detail = null
                                    detailErr = null
                                }
                                delTarget = null
                                toast = "已删除《${t.title}》"
                            }
                            .onFailure { toast = it.message ?: "删除失败" }
                        deleting = false
                    }
                }
            }
        )
    }

    eventTarget?.let { t ->
        EventConfigDialog(
            vm = vm,
            tplId = t.id,
            title = t.title,
            onDismiss = { eventTarget = null },
            onSaved = { msg ->
                eventTarget = null
                detail = null
                toast = msg
            }
        )
    }

    if (toast != null) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 88.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.SurfaceMax)
                    .clickable { toast = null }
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(toast!!, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text))
            }
        }
    }
}

@Composable
private fun TemplateCard(t: TemplateItem, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, onLongClick = onLongClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(62.dp)
                    .aspectRatio(0.78f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink.SurfaceMax)
            ) {
                if (t.cover.isNotBlank()) {
                    AsyncImage(
                        model = CloudClient.BASE + t.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("角", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.GoldDeep))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.title,
                    style = TextStyle(fontFamily = Display, fontSize = 16.5.sp, color = Ink.Text),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (t.summary.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        t.summary,
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 17.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val kindLabel = TemplateKinds.label(TemplateKinds.kindOf(t))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Ink.Gold.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(kindLabel, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                    }
                    if (t.pinned) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Ink.Gold.copy(alpha = 0.24f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("置顶", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                        }
                    }
                    if (t.tag.isNotBlank() && t.tag.trim() != kindLabel) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Ink.SurfaceMax)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(t.tag, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextDim))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${t.downloads} 次取用 · ${t.author}",
                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * 管理员长按模板弹出的三个操作：置顶（已置顶时为取消置顶）、编辑、删除。
 */
@Composable
private fun TemplateActionsDialog(
    t: TemplateItem,
    busy: Boolean,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("template-action-dialog")
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(22.dp)
        ) {
            Text(
                "《${t.title}》",
                style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (busy) "处理中…" else "选择操作",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
            )
            Spacer(Modifier.height(14.dp))
            TemplateActionRow(if (t.pinned) "取消置顶" else "置顶", Ink.Gold, enabled = !busy, onClick = onPin)
            Spacer(Modifier.height(8.dp))
            TemplateActionRow("编辑", Ink.Text, enabled = !busy, onClick = onEdit)
            Spacer(Modifier.height(8.dp))
            TemplateActionRow("删除", Ink.Rose, enabled = !busy, onClick = onDelete)
            Spacer(Modifier.height(14.dp))
            com.airoleplay.app.ui.components.GhostButton("取消") { if (!busy) onDismiss() }
        }
    }
}

@Composable
private fun TemplateActionRow(
    text: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.SurfaceHi)
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (enabled) color else Ink.TextFaint, letterSpacing = 1.sp
            )
        )
    }
}

/**
 * 长按模板后的删除确认。
 *
 * 云端删除是软删除（status 置 0），但对外就是「撤下」——别人再搜不到、也点不开，
 * 已取用过的角色仍留在对方本机。文案要把这层说清楚，管理员才不会以为误删了别人的角色。
 */
@Composable
private fun DeleteTemplateDialog(
    t: TemplateItem,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("template-delete-dialog")
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(22.dp)
        ) {
            Text("删除模板", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Text))
            Spacer(Modifier.height(10.dp))
            Text(
                "《${t.title}》会从云端模板库撤下，其他人就搜不到、也取不到了。" +
                    "已经取用过的角色保存在对方本机，不受影响。",
                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    com.airoleplay.app.ui.components.GhostButton("取消") { if (!busy) onDismiss() }
                }
                Box(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .heightIn(min = 50.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (busy) Ink.SurfaceMax else Ink.Rose)
                            .clickable(enabled = !busy) { onConfirm() }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (busy) "删除中…" else "删除",
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (busy) Ink.TextFaint else Ink.OnGold,
                                letterSpacing = 1.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateDetail(
    t: TemplateItem,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onUse: () -> Unit,
    onOpenEvents: (() -> Unit)? = null
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        TemplateDetailCard(t, loading, error, onRetry, onDismiss, onUse, onOpenEvents)
    }
}

/** 详情卡本体，和 Dialog 分开，测试里能直接渲染截图。 */
@Composable
internal fun TemplateDetailCard(
    t: TemplateItem,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onUse: () -> Unit,
    onOpenEvents: (() -> Unit)? = null
) {
    // 四种模板的 payload 形状不同：单人=Character，双人={"duo":[...]}，玩法={"character":…,"gameplay":…}，
    // 群聊={"members":[...],"desc":…}。按模板类型分派解析，界面上的 tab 和按钮文案也统一走同一口径。
    val kind = remember(t.id, t.kind, t.payload) { TemplateKinds.kindOf(t) }
    val isDuo = kind == TemplateKinds.DUO
    val isGameplay = kind == TemplateKinds.GAMEPLAY
    val isGroup = kind == TemplateKinds.GROUP
    val duo = remember(t.id, t.payload, isDuo) {
        if (t.payload.isBlank() || !isDuo) null
        else runCatching { tplJson.decodeFromString(DuoPayload.serializer(), t.payload) }.getOrNull()
            ?.takeIf { it.duo.size == 2 }
    }
    val play = remember(t.id, t.payload, isGameplay) {
        if (t.payload.isBlank() || !isGameplay) null
        else runCatching { tplJson.decodeFromString(GameplayPayload.serializer(), t.payload) }.getOrNull()
    }
    val group = remember(t.id, t.payload, isGroup) {
        if (t.payload.isBlank() || !isGroup) null
        else runCatching { tplJson.decodeFromString(GroupPayload.serializer(), t.payload) }.getOrNull()
            ?.takeIf { it.members.size >= 3 }
    }
    val c = remember(t.id, t.payload, kind) {
        if (t.payload.isBlank() || isDuo || isGroup) null
        else if (isGameplay) play?.character
        else runCatching { tplJson.decodeFromString(Character.serializer(), t.payload) }.getOrNull()
    }
    val usable = when (kind) {
        TemplateKinds.DUO -> duo != null
        TemplateKinds.GAMEPLAY -> c != null && play?.gameplay?.valid() == true
        TemplateKinds.GROUP -> group != null
        else -> c != null
    } && !loading
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.84f).dp

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxH)
            .clip(RoundedCornerShape(24.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
    ) {
        // 标题固定，下面的角色内容单独滚动——人设往往几千字，不能把按钮顶出屏幕
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 12.dp)) {
            Text(t.title, style = TextStyle(fontFamily = Display, fontSize = 21.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${t.author} · ${t.downloads} 次取用",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                    modifier = Modifier.weight(1f)
                )
                // 只有管理员看得到：普通用户连入口都没有，更看不到概率是多少
                if (onOpenEvents != null) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .border(1.dp, Ink.Gold.copy(alpha = 0.5f), RoundedCornerShape(9.dp))
                            .clickable { onOpenEvents() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "概率事件",
                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Gold)
                        )
                    }
                }
            }
        }

        HLine(Modifier.padding(horizontal = 22.dp))

        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, bottom = 8.dp)
        ) {
            when {
                loading -> Text(
                    "正在取回角色内容…",
                    style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint),
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                error != null -> Column {
                    Text(
                        error,
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose, lineHeight = 19.sp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                            .clickable { onRetry() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("重试", style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text))
                    }
                }
                c != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .width(56.dp)
                                .height(70.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Ink.SurfaceMax),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(c.emoji, fontSize = 28.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                c.name,
                                style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.Text)
                            )
                            if (c.tagline.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    c.tagline,
                                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 17.sp)
                                )
                            }
                        }
                    }

                    DetailBlock("简介", c.desc)
                    DetailBlock("外貌", c.appearance)
                    DetailBlock("性格", c.persona)
                    DetailBlock("场景", c.scenario)
                    DetailBlock("开场白", c.greeting, quote = true)
                    DetailBlock("对话示例", c.example)
                    DetailBlock("补充设定", c.supplement)

                    if (c.quickReplies.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Label("快捷回复")
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            c.quickReplies.take(8).forEach { q ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Ink.SurfaceHi)
                                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 11.dp, vertical = 7.dp)
                                ) {
                                    Text(q, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim))
                                }
                            }
                        }
                    }

                    val hasState = c.state.m != 50 || c.state.d != 20 || c.state.de != 10 || c.state.shame != 40
                    if (hasState) {
                        Spacer(Modifier.height(14.dp))
                        Label("初始状态")
                        Spacer(Modifier.height(10.dp))
                        StateBars(c.state, showScene = false)
                    }

                    // 玩法模板：任务目标与规则显示在人物设定之后，取用前就能看清要玩什么
                    play?.gameplay?.clean()?.takeIf { it.valid() }?.let { g ->
                        Spacer(Modifier.height(14.dp))
                        HLine()
                        Spacer(Modifier.height(12.dp))
                        Label("任务玩法")
                        if (g.title.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                g.title,
                                style = TextStyle(
                                    fontFamily = Display, fontSize = 15.sp,
                                    color = Ink.Text, fontWeight = FontWeight.Medium
                                )
                            )
                        }
                        if (g.stages.isNotEmpty()) {
                            if (g.goal.isNotBlank()) DetailBlock("总目标", g.goal)
                            DetailBlock("通用规则", g.rules)
                            DetailBlock("开局提示", g.intro)
                            Spacer(Modifier.height(10.dp))
                            Label("渐进阶段（按顺序推进）")
                            Spacer(Modifier.height(8.dp))
                            g.stages.forEachIndexed { idx, st ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(Ink.SurfaceHi)
                                        .padding(horizontal = 11.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        "第 ${idx + 1} 阶段" + if (st.title.isNotBlank()) " · ${st.title}" else "",
                                        style = TextStyle(
                                            fontFamily = Body, fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium, color = Ink.Gold
                                        )
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        st.goal,
                                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text, lineHeight = 17.sp)
                                    )
                                    if (st.cast.isNotEmpty()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            "本阶段新登场：${st.cast.joinToString("、")} · 最多 ${st.rounds} 轮",
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                        )
                                    } else {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            "最多 ${st.rounds} 轮",
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                        )
                                    }
                                    if (st.rules.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            "规则：${st.rules}",
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp)
                                        )
                                    }
                                }
                            }
                        } else {
                            DetailBlock("任务目标", g.goal)
                            DetailBlock("规则", g.rules)
                            DetailBlock("开局提示", g.intro)
                        }
                    }

                    // 渐进玩法的其他登场角色：主角详情在上方，配角在这里先给出名片
                    val extraCast = play?.cast.orEmpty().filter { it.name.isNotBlank() }
                    if (isGameplay && extraCast.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        HLine()
                        Spacer(Modifier.height(12.dp))
                        Label("后续登场角色（${extraCast.size} 位）")
                        Spacer(Modifier.height(8.dp))
                        extraCast.forEach { m ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Ink.SurfaceHi)
                                    .padding(horizontal = 11.dp, vertical = 9.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(m.emoji, style = TextStyle(fontSize = 16.sp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        m.name,
                                        style = TextStyle(fontFamily = Display, fontSize = 13.5.sp, color = Ink.Text)
                                    )
                                    if (m.tagline.isNotBlank()) {
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            m.tagline,
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (m.desc.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        m.desc,
                                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 16.sp),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                }
                duo != null -> {
                    Text(
                        "你和下面两个人同场。两个人每轮各自开口，各有自己的状态值与心里话。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                    )
                    Spacer(Modifier.height(12.dp))
                    duo.duo.forEachIndexed { i, m ->
                        if (i > 0) {
                            Spacer(Modifier.height(12.dp))
                            HLine()
                            Spacer(Modifier.height(12.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .width(46.dp)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink.SurfaceMax),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(m.emoji, fontSize = 22.sp)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    m.name,
                                    style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = Ink.Text)
                                )
                                if (m.tagline.isNotBlank()) {
                                    Text(
                                        m.tagline,
                                        style = TextStyle(
                                            fontFamily = Body, fontSize = 10.5.sp,
                                            color = Ink.TextFaint, lineHeight = 16.sp
                                        ),
                                        maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DetailBlock("简介", m.desc)
                        DetailBlock("性格", m.persona)
                        DetailBlock("开场白", m.greeting, quote = true)
                    }
                    if (duo.relation.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        HLine()
                        Spacer(Modifier.height(12.dp))
                        Label("两人的关系")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            duo.relation,
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim, lineHeight = 19.sp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                group != null -> {
                    Text(
                        "你和下面 ${group.members.size} 个人同场。每个人各有自己的设定，群聊是同一间屋子里的共同剧情。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp)
                    )
                    if (group.desc.isNotBlank()) {
                        DetailBlock("群聊简介", group.desc)
                    }
                    Spacer(Modifier.height(4.dp))
                    group.members.forEachIndexed { i, m ->
                        if (i > 0) {
                            Spacer(Modifier.height(12.dp))
                            HLine()
                            Spacer(Modifier.height(12.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .width(46.dp)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink.SurfaceMax),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(m.emoji, fontSize = 22.sp)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    m.name,
                                    style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = Ink.Text)
                                )
                                if (m.tagline.isNotBlank()) {
                                    Text(
                                        m.tagline,
                                        style = TextStyle(
                                            fontFamily = Body, fontSize = 10.5.sp,
                                            color = Ink.TextFaint, lineHeight = 16.sp
                                        ),
                                        maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DetailBlock("简介", m.desc)
                        DetailBlock("性格", m.persona)
                        DetailBlock("开场白", m.greeting, quote = true)
                    }
                    Spacer(Modifier.height(6.dp))
                }
                else -> {
                    Text(
                        t.summary,
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "这个模板的内容读不出来，可能发布时出了错。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose)
                    )
                }
            }
        }

        Row(
            Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.weight(1f)) {
                com.airoleplay.app.ui.components.GhostButton("关闭") { onDismiss() }
            }
            Box(Modifier.weight(1.3f)) {
                com.airoleplay.app.ui.components.PrimaryButton(
                    when (kind) {
                        TemplateKinds.DUO -> "加入双人场景"
                        TemplateKinds.GAMEPLAY -> "开始任务玩法"
                        TemplateKinds.GROUP -> "创建群聊"
                        else -> "取用这个角色"
                    },
                    enabled = usable
                ) { onUse() }
            }
        }
    }
}

@Composable
private fun DetailBlock(title: String, body: String, quote: Boolean = false) {
    if (body.isBlank()) return
    Spacer(Modifier.height(14.dp))
    Label(title)
    Spacer(Modifier.height(7.dp))
    Text(
        body,
        style = TextStyle(
            fontFamily = if (quote) Display else Body,
            fontSize = if (quote) 14.sp else 12.5.sp,
            lineHeight = if (quote) 24.sp else 21.sp,
            color = if (quote) Ink.Text else Ink.TextDim
        )
    )
}

/**
 * 未登录时的模板页：一张卡，说清为什么看不到、登录能得到什么。
 * 不做成空白页，也不假装「加载失败」，省得用户反复点重试。
 */
@Composable
private fun LoginGate(onOpenAuth: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp)) {
                Text(
                    "登录后查看云端模板",
                    style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Text)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "模板库只对已登录用户开放，云端同步与云存储也一样。\n登录一次，换手机角色和对话都还在。",
                    style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                )
                Spacer(Modifier.height(18.dp))
                PrimaryButton("登录 / 注册", onClick = onOpenAuth)
            }
        }
    }
}

/** 事件草稿。id 留空由服务端按序号补，但这里主动生成，避免删行后编号错位。 */
private data class EventDraft(
    val id: String,
    val text: String,
    val weight: Int,
    val once: Boolean
)

/**
 * 管理员的概率事件配置面板。
 *
 * 概率、冷却、事件池只在这里可见：服务端对普通用户一律不下发，这个面板也只在
 * 管理员身份下才被打开（见 [TemplatesScreen] 里 onOpenEvents 的赋值）。
 */
@Composable
private fun EventConfigDialog(
    vm: AppViewModel,
    tplId: Long,
    title: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var official by remember { mutableStateOf(false) }
    var chance by remember { mutableStateOf(0) }
    var cooldown by remember { mutableStateOf(30) }
    val rows = remember { mutableStateListOf<EventDraft>() }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(tplId) {
        vm.cloud.templateEvents(tplId)
            .onSuccess { cfg ->
                official = cfg.official
                chance = cfg.chance
                cooldown = cfg.cooldown
                rows.clear()
                rows.addAll(cfg.events.map { EventDraft(it.id, it.text, it.weight, it.once) })
            }
            .onFailure { err = it.message ?: "读取失败" }
        loading = false
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.86f).dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
        ) {
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 12.dp)) {
                Text("概率事件", style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text))
                Spacer(Modifier.height(4.dp))
                Text(
                    "《$title》· 只有管理员看得到这些设置",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                )
            }

            HLine(Modifier.padding(horizontal = 22.dp))

            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 22.dp, end = 22.dp, bottom = 8.dp)
            ) {
                when {
                    loading -> Text(
                        "正在读取配置…",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    err != null -> Text(
                        err!!,
                        style = TextStyle(
                            fontFamily = Body, fontSize = 12.5.sp,
                            color = Ink.Rose, lineHeight = 19.sp
                        ),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    else -> {
                        ToggleLine(
                            "官方模板",
                            if (official) "会掷骰" else "不掷骰",
                            official
                        ) { official = it }
                        Spacer(Modifier.height(14.dp))

                        NumSlider("每轮触发概率", "$chance%", chance, 0f..100f) { chance = it }
                        Spacer(Modifier.height(10.dp))
                        NumSlider("触发后冷却", "$cooldown 分钟", cooldown, 0f..120f) { cooldown = it }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "每轮对话开始前掷一次骰子，命中才把事件写进这一轮的提示词。" +
                                "普通用户看不到概率，也看不到这里有哪些事件。",
                            style = TextStyle(
                                fontFamily = Body, fontSize = 10.5.sp,
                                color = Ink.TextFaint, lineHeight = 17.sp
                            )
                        )

                        Spacer(Modifier.height(16.dp))
                        Label("事件池（${rows.count { it.text.isNotBlank() }} 条）")
                        Spacer(Modifier.height(4.dp))

                        // 遍历快照而不是 rows 本身：删除行会改列表，直接遍历会抛并发修改异常
                        val snapshot = rows.toList()
                        snapshot.forEachIndexed { i, d ->
                            EventDraftRow(
                                index = i,
                                d = d,
                                onChange = { rows[i] = it },
                                onRemove = { rows.remove(d) }
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                                .clickable {
                                    rows.add(
                                        EventDraft("e" + System.currentTimeMillis().toString(36), "", 1, false)
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("+ 加一条", style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            Row(
                Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    com.airoleplay.app.ui.components.GhostButton("取消") { if (!saving) onDismiss() }
                }
                Box(Modifier.weight(1.3f)) {
                    PrimaryButton("保存", enabled = !saving && !loading) {
                        saving = true
                        scope.launch {
                            vm.cloud.saveTemplateEvents(
                                tplId, official, chance, cooldown,
                                rows.map { EventItem(it.id, it.text.trim(), it.weight, it.once) }
                            )
                                .onSuccess { n -> onSaved("已保存，事件池 $n 条") }
                                .onFailure { err = it.message ?: "保存失败" }
                            saving = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleLine(title: String, state: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!on) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
            Text(state, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (on) Ink.Gold.copy(alpha = 0.22f) else Ink.SurfaceMax)
                .border(1.dp, if (on) Ink.Gold else Ink.Line, RoundedCornerShape(9.dp))
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            Text(
                if (on) "开" else "关",
                style = TextStyle(
                    fontFamily = Body, fontSize = 11.sp,
                    color = if (on) Ink.Gold else Ink.TextFaint
                )
            )
        }
    }
}

@Composable
private fun NumSlider(
    label: String,
    valueText: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Int) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                modifier = Modifier.weight(1f)
            )
            Text(
                valueText,
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text, fontWeight = FontWeight.Medium)
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Ink.Gold,
                activeTrackColor = Ink.Gold,
                inactiveTrackColor = Ink.SurfaceMax
            )
        )
    }
}

@Composable
private fun EventDraftRow(
    index: Int,
    d: EventDraft,
    onChange: (EventDraft) -> Unit,
    onRemove: () -> Unit
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        JingField(
            "事件 ${index + 1}",
            d.text,
            { onChange(d.copy(text = it)) },
            placeholder = "一句话写「这一轮必须发生的事」",
            minHeight = 46,
            hint = if (d.once) "只触发一次" else null
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("权重", style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint))
            Spacer(Modifier.width(6.dp))
            MiniChip("−") { onChange(d.copy(weight = (d.weight - 1).coerceAtLeast(1))) }
            Spacer(Modifier.width(6.dp))
            Text(d.weight.toString(), style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text))
            Spacer(Modifier.width(6.dp))
            MiniChip("+") { onChange(d.copy(weight = (d.weight + 1).coerceAtMost(9))) }
            Spacer(Modifier.width(12.dp))
            MiniChip(if (d.once) "一次性 ✓" else "可重复", on = d.once) {
                onChange(d.copy(once = !d.once))
            }
            Spacer(Modifier.weight(1f))
            MiniChip("删除") { onRemove() }
        }
    }
}

@Composable
private fun MiniChip(text: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (on) Ink.Gold.copy(alpha = 0.18f) else Ink.SurfaceHi)
            .border(1.dp, if (on) Ink.Gold.copy(alpha = 0.6f) else Ink.LineSoft, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 10.5.sp,
                color = if (on) Ink.Gold else Ink.TextDim
            )
        )
    }
}
