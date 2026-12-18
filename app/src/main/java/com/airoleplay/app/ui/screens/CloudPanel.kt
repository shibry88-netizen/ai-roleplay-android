package com.airoleplay.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.ImageStore
import com.airoleplay.app.domain.DuoPayload
import com.airoleplay.app.domain.GameplayPayload
import com.airoleplay.app.domain.GroupPayload
import com.airoleplay.app.domain.SkillZip
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.net.AdminUser
import com.airoleplay.app.net.InviteItem
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.GameplayStageEditor
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.HLine
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.components.StageDraft
import com.airoleplay.app.ui.components.stageDraftsValid
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtSize(b: Long): String = when {
    b >= 1L shl 30 -> String.format("%.1f GB", b / (1.0 * (1L shl 30)))
    b >= 1L shl 20 -> String.format("%.1f MB", b / (1.0 * (1L shl 20)))
    b >= 1 shl 10 -> String.format("%.0f KB", b / 1024.0)
    else -> "$b B"
}

private fun fmtTime(ts: Long): String {
    if (ts <= 0) return "还没同步过"
    val f = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    return f.format(Date(ts * 1000))
}

/**
 * 设置页的「云端」标签。
 *
 * 未登录时只有一张卡；登录后是账号、用量、同步三块，管理员再多两块。
 */
@Composable
fun CloudPanel(vm: AppViewModel, onLogin: () -> Unit, onCreateTemplate: () -> Unit = {}) {
    val cloud = vm.cloud
    val scope = rememberCoroutineScope()
    var adminUsers by remember { mutableStateOf<List<AdminUser>>(emptyList()) }
    var invites by remember { mutableStateOf<List<InviteItem>>(emptyList()) }
    var newCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var uploading by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val clip = LocalClipboardManager.current

    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(14.dp))

        if (!cloud.loggedIn) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("云端", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Text))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "登录后角色、对话、世界书与设置都会存在服务器上，换手机不丢。普通账号 500 MB，管理员 10 GB。",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("登录 / 注册") { onLogin() }
                }
            }
            Spacer(Modifier.height(20.dp))
            return@Column
        }

        val me = cloud.me
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Ink.SurfaceMax)
                            .border(1.dp, Ink.Gold.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            (me?.name?.takeIf { it.isNotBlank() } ?: me?.email ?: "?").take(1).uppercase(),
                            style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Gold)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            me?.name?.takeIf { it.isNotBlank() } ?: me?.email.orEmpty(),
                            style = TextStyle(fontFamily = Body, fontSize = 14.5.sp, color = Ink.Text, fontWeight = FontWeight.Medium),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            me?.email.orEmpty(),
                            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (me?.isAdmin == true) Ink.Gold.copy(alpha = 0.16f) else Ink.SurfaceMax)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (me?.isAdmin == true) "管理员" else "普通",
                            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = if (me?.isAdmin == true) Ink.Gold else Ink.TextDim)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                val used = me?.used ?: 0
                val quota = (me?.quota ?: 1).coerceAtLeast(1)
                val ratio = (used.toFloat() / quota).coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("云存储")
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${fmtSize(used)} / ${fmtSize(quota)}",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = if (ratio > 0.9f) Ink.Rose else Ink.TextDim)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Ink.SurfaceMax)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(ratio.coerceAtLeast(0.01f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (ratio > 0.9f) Ink.Rose else Ink.Gold)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "上次同步 " + fmtTime(vm.lastSyncAt),
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                )
            }
        }

        if (vm.cloudMsg != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                vm.cloudMsg!!,
                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim)
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                PrimaryButton(
                    text = if (vm.syncing) "同步中…" else "立即同步",
                    enabled = !vm.syncing
                ) { vm.syncNow() }
            }
            Box(Modifier.weight(1f)) {
                GhostButton(if (restoring) "恢复中…" else "从云端恢复") {
                    if (restoring) return@GhostButton
                    restoring = true
                    vm.restoreFromCloud { r ->
                        restoring = false
                        msg = r.fold({ "恢复了 $it 项" }, { it.message ?: "恢复失败" })
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                ToggleRow(
                    "自动同步",
                    "停手几秒后自动把改动推上去",
                    cloud.autoSync
                ) { cloud.autoSync = it }
                Spacer(Modifier.height(12.dp))
                HLine()
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    "同时备份 API 密钥",
                    "关闭时只备份地址与模型名，密钥留在本机",
                    cloud.syncSecrets
                ) { cloud.syncSecrets = it }
            }
        }

        if (msg != null) {
            Spacer(Modifier.height(10.dp))
            Text(msg!!, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim))
        }

        if (me?.isAdmin == true) {
            Spacer(Modifier.height(26.dp))
            SectionTitle("管理员", "邀请码、用户额度、模板上传")

            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("邀请码", style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                            Text(
                                "注册必填，一码一用",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                            )
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Ink.Gold.copy(alpha = 0.14f))
                                .clickable {
                                    scope.launch {
                                        vm.cloud.createInvites(1, 1, 30, "").onSuccess { newCodes = it + newCodes }
                                            .onFailure { msg = it.message }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text("生成一个", style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold))
                        }
                    }

                    if (newCodes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        newCodes.forEach { c ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink.SurfaceHi)
                                    .clickable {
                                        clip.setText(AnnotatedString(c))
                                        msg = "已复制 $c"
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(c, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, letterSpacing = 2.sp))
                                Spacer(Modifier.weight(1f))
                                Text("点按复制", style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint))
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                scope.launch {
                                    vm.cloud.invites().onSuccess { invites = it }.onFailure { msg = it.message }
                                }
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Text("查看已生成的邀请码", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
                    }

                    if (invites.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        invites.take(8).forEach { it ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(it.code, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text))
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "${it.uses}/${it.maxUses} 已用",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("用户", style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    scope.launch {
                                        vm.cloud.adminUsers().onSuccess { adminUsers = it }.onFailure { msg = it.message }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text("刷新", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
                        }
                    }
                    if (adminUsers.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "点「刷新」读取用户列表",
                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                        )
                    }
                    adminUsers.forEach { u ->
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    u.name.ifBlank { u.email },
                                    style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${fmtSize(u.used)} / ${fmtSize(u.quota)} · ${u.objects} 个对象",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            if (u.role != "admin") {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Ink.SurfaceMax)
                                        .clickable {
                                            scope.launch {
                                                vm.cloud.updateUser(u.id, quota = 2L * (1 shl 30))
                                                    .onSuccess { msg = "已把 ${u.email} 调到 2 GB" }
                                                    .onFailure { msg = it.message }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Text("给 2G", style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextDim))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("新建模板", style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "按 单人 / 双人 / 玩法 选类型，直接写设定发布到「册」页；群聊模板与技能走上传入口",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                    )
                    Spacer(Modifier.height(12.dp))
                    GhostButton("新建模板（单人 / 双人 / 玩法）") { onCreateTemplate() }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("上传群聊模板 / 技能") { uploading = true }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { vm.logout() }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("退出登录", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose))
        }
        Spacer(Modifier.height(30.dp))
    }

    if (uploading) {
        UploadTemplateDialog(vm, onDismiss = { uploading = false }) { ok, text ->
            uploading = false
            msg = text
            if (ok) newCodes = newCodes
        }
    }
}

@Composable
private fun ToggleRow(title: String, caption: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Text(caption, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 15.sp))
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (value) Ink.Gold else Ink.SurfaceMax)
                .clickable { onChange(!value) },
            contentAlignment = if (value) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (value) Ink.OnGold else Ink.TextFaint)
            )
        }
    }
}

private val tplJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

@Composable
private fun UploadTemplateDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        UploadTemplateSheet(vm, onDismiss, onResult)
    }
}

/**
 * 发布表单本体。抽出来不带 Dialog，测试里能直接渲染截图。
 *
 * 选择角色用 id 而不是对象引用：角色列表每次重组都会重新过滤一遍，
 * 拿旧对象比较容易看起来「点了没反应」，早先版本就栽在这上面。
 */
@Composable
internal fun UploadTemplateSheet(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val chars = vm.data.value.characters.filterNot { it.builtIn }

    var pickedId by remember { mutableStateOf(chars.firstOrNull()?.id) }
    val picked = chars.firstOrNull { it.id == pickedId } ?: chars.firstOrNull()

    var title by remember { mutableStateOf(chars.firstOrNull()?.name ?: "") }
    var summary by remember { mutableStateOf(chars.firstOrNull()?.tagline ?: "") }
    var tag by remember { mutableStateOf("人物") }

    var coverPath by remember { mutableStateOf<String?>(null) }
    var coverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    /** 0 = 单人模板，1 = 双人模板，2 = 技能。上传页共用一套外框，换的只是中间的表单。 */
    var tab by remember { mutableStateOf(0) }

    lateinit var launchPicker: () -> Unit
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        picking = true
        // import 会压到 1080px、JPEG 88，一般三五百 KB，远在服务端 2MB 之下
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
    launchPicker = {
        err = null
        runCatching {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        Unit
    }

    val maxH = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxH)
            .clip(RoundedCornerShape(22.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text("上传", style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Text(
                "角色模板发布到「册」页，按 单人 / 双人 / 玩法 / 群聊 分栏展示；技能存到云端，在对话页按会话启用。",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
            )

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                UploadTab("单人模板", tab == 0) { tab = 0 }
                UploadTab("双人模板", tab == 1) { tab = 1 }
                UploadTab("玩法模板", tab == 2) { tab = 2 }
                UploadTab("群聊模板", tab == 3) { tab = 3 }
                UploadTab("技能", tab == 4) { tab = 4 }
            }
            Spacer(Modifier.height(16.dp))
            if (tab == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(58.dp)
                        .height(74.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Ink.SurfaceMax)
                        .clickable { launchPicker() },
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
                        Text("角", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.GoldDeep))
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
                        if (coverPath == null) "可以传一张照片，不传就用左边的「角」字"
                        else "已选好，发布后显示在模板左侧",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallPill(if (picking) "读取中…" else if (coverPath == null) "选照片" else "换一张") {
                            if (!picking) launchPicker()
                        }
                        if (coverPath != null) {
                            SmallPill("去掉") {
                                coverPath = null
                                coverBytes = null
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            if (chars.isEmpty()) {
                Text(
                    "本机还没有自建角色",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                )
            } else {
                Text(
                    "选择角色 · 已选 ${picked?.name ?: "—"}",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                    modifier = Modifier.padding(bottom = 7.dp)
                )
                Column(Modifier.fillMaxWidth()) {
                    chars.forEach { c ->
                        val on = c.id == picked?.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Ink.SurfaceMax else Ink.SurfaceHi)
                                .border(1.dp, if (on) Ink.Gold else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable {
                                    if (!on) {
                                        val prev = picked
                                        pickedId = c.id
                                        if (title.isBlank() || title == prev?.name) title = c.name
                                        if (summary.isBlank() || summary == prev?.tagline) summary = c.tagline
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(c.emoji, fontSize = 15.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.name,
                                    style = TextStyle(
                                        fontFamily = Body, fontSize = 13.sp,
                                        color = if (on) Ink.Gold else Ink.Text,
                                        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
                                    )
                                )
                                if (c.tagline.isNotBlank()) {
                                    Text(
                                        c.tagline,
                                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (on) {
                                Text("已选", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                }
                Spacer(Modifier.height(9.dp))
                JingField("标题", title, { title = it }, singleLine = true, hint = "最多 40 字")
                Spacer(Modifier.height(10.dp))
                JingField("一句话简介", summary, { summary = it }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                JingField("标签", tag, { tag = it }, singleLine = true)
            }

            if (err != null) {
                Spacer(Modifier.height(10.dp))
                Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { GhostButton("取消") { onDismiss() } }
                Box(Modifier.weight(1.2f)) {
                    PrimaryButton(
                        text = when {
                            busy -> "上传中…"
                            picking -> "读取照片…"
                            else -> "发布"
                        },
                        enabled = !busy && !picking && picked != null && title.isNotBlank()
                    ) {
                        val c = picked ?: return@PrimaryButton
                        busy = true
                        err = null
                        scope.launch {
                            val payload = tplJson.encodeToString(Character.serializer(), c.forTemplate())
                            vm.cloud.uploadTemplate(title.trim(), summary.trim(), tag.trim(), payload, coverBytes)
                                .onSuccess { onResult(true, "已发布，模板页可以看到") }
                                .onFailure { err = it.message; busy = false }
                        }
                    }
                }
            }
            } else if (tab == 1) {
                DuoUploadPane(vm, onDismiss, onResult)
            } else if (tab == 2) {
                GameplayUploadPane(vm, onDismiss, onResult)
            } else if (tab == 3) {
                GroupUploadPane(vm, onDismiss, onResult)
            } else {
                SkillUploadPane(vm, onDismiss, onResult)
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, onClick: () -> Unit) {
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

@Composable
private fun UploadTab(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (on) Ink.SurfaceMax else Ink.Surface)
            .border(1.dp, if (on) Ink.Gold.copy(alpha = 0.5f) else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 11.5.sp,
                color = if (on) Ink.Gold else Ink.TextDim,
                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
            )
        )
    }
}

/**
 * 双人模板上传表单。
 *
 * 两个角色可以是本机自建的，也可以直接挑云端已有的单人模板 —— 后者更常用：
 * 角色都已经写好了，双人只是换一种同场方式，不必再抄一遍设定。
 * 关系必填：没有它模型不知道这两人为什么同处一室，对话会很生硬。
 */
@Composable
private fun DuoUploadPane(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val chars = vm.data.value.characters.filterNot { it.builtIn }

    /** 0 = 本机角色，1 = 云端模板。 */
    var source by remember { mutableStateOf(if (chars.isEmpty()) 1 else 0) }
    var cloud by remember { mutableStateOf<List<TemplateItem>>(emptyList()) }
    var cloudLoading by remember { mutableStateOf(false) }
    var cloudErr by remember { mutableStateOf<String?>(null) }

    // 选择键统一成字符串：本机角色是 "c:<id>"，云端模板是 "t:<id>"。
    // 早先想用 Long 装两边（角色 id 取哈希），哈希碰撞会让两个不同角色看起来是同一个。
    var firstKey by remember { mutableStateOf<String?>(null) }
    var secondKey by remember { mutableStateOf<String?>(null) }
    var relation by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("双人") }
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

    // 云端模板只在切过去时拉一次：上传页不是常驻页面，每次进来都重新拉是白费流量。
    androidx.compose.runtime.LaunchedEffect(source) {
        if (source != 1 || cloud.isNotEmpty()) return@LaunchedEffect
        cloudLoading = true
        vm.cloud.templates()
            .onSuccess { cloud = it.filter { t -> TemplateKinds.kindOf(t) == TemplateKinds.SINGLE } }
            .onFailure { cloudErr = it.message ?: "模板列表读不出来" }
        cloudLoading = false
    }

    val samePicked = firstKey != null && firstKey == secondKey
    val ready = firstKey != null && secondKey != null && !samePicked &&
        relation.isNotBlank() && title.isNotBlank()

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill("本机角色") { source = 0; firstKey = null; secondKey = null; err = null }
            SmallPill("云端模板") { source = 1; firstKey = null; secondKey = null; err = null }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (source == 0) "从本机自建角色里挑两个" else "从已发布的单人模板里挑两个，不用重新写设定",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
        )

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(58.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Ink.SurfaceMax)
                    .clickable {
                        err = null
                        runCatching {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        Unit
                    },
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
                    Text("双", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.GoldDeep))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("封面", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                Spacer(Modifier.height(2.dp))
                Text(
                    if (coverPath == null) "可以传一张合照，不传就用左边的「双」字"
                    else "已选好，发布后显示在模板左侧",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 15.sp)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallPill(if (picking) "读取中…" else if (coverPath == null) "选照片" else "换一张") {
                        if (!picking) {
                            err = null
                            runCatching {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        }
                    }
                    if (coverPath != null) {
                        SmallPill("去掉") { coverPath = null; coverBytes = null }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        if (source == 0 && chars.isEmpty()) {
            Text("本机还没有自建角色", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else if (source == 1 && cloudLoading) {
            Text("正在取回模板列表…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
        } else if (source == 1 && cloudErr != null) {
            Text(cloudErr!!, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose))
        } else if (source == 1 && cloud.isEmpty()) {
            Text("云端还没有单人模板", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else {
            val list = if (source == 0) {
                chars.map { Triple("c:${it.id}", it.name, it.tagline) }
            } else {
                cloud.map { Triple("t:${it.id}", it.title, it.summary) }
            }
            list.forEach { (key, name, sub) ->
                val isFirst = firstKey == key
                val isSecond = secondKey == key
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isFirst || isSecond) Ink.SurfaceMax else Ink.SurfaceHi)
                        .border(
                            1.dp,
                            if (isFirst || isSecond) Ink.Gold else androidx.compose.ui.graphics.Color.Transparent,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            err = null
                            when {
                                isFirst -> firstKey = null
                                isSecond -> secondKey = null
                                firstKey == null -> firstKey = key
                                secondKey == null -> secondKey = key
                                else -> secondKey = key
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = TextStyle(
                                fontFamily = Body, fontSize = 13.sp,
                                color = if (isFirst || isSecond) Ink.Gold else Ink.Text,
                                fontWeight = if (isFirst || isSecond) FontWeight.Medium else FontWeight.Normal
                            )
                        )
                        if (sub.isNotBlank()) {
                            Text(
                                sub,
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isFirst) {
                        Text("第一", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                    } else if (isSecond) {
                        Text("第二", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    samePicked -> "两个人不能是同一个角色"
                    firstKey == null -> "点一个当第一个"
                    secondKey == null -> "再点一个当第二个"
                    else -> "已选好两个，顺序就是每轮开口的顺序"
                },
                style = TextStyle(
                    fontFamily = Body, fontSize = 10.5.sp,
                    color = if (samePicked) Ink.Rose else Ink.TextFaint
                )
            )
        }

        Spacer(Modifier.height(12.dp))
        JingField(
            "两人的关系", relation, { relation = it },
            hint = "必填。写成既成事实，例如「表姐妹，认识多年，互相拆台」"
        )
        Spacer(Modifier.height(10.dp))
        JingField("标题", title, { title = it }, singleLine = true, hint = "最多 40 字")
        Spacer(Modifier.height(10.dp))
        JingField("一句话简介", summary, { summary = it }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        JingField("标签", tag, { tag = it }, singleLine = true)

        if (err != null) {
            Spacer(Modifier.height(10.dp))
            Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("取消") { onDismiss() } }
            Box(Modifier.weight(1.2f)) {
                PrimaryButton(
                    text = when {
                        busy -> "上传中…"
                        picking -> "读取照片…"
                        else -> "发布"
                    },
                    enabled = !busy && !picking && ready
                ) {
                    busy = true
                    err = null
                    scope.launch {
                        // 云端模板要先取回 payload 才拿得到角色本体；列表接口只给摘要。
                        val resolve: suspend (String) -> Character? = { key ->
                            if (key.startsWith("c:")) {
                                chars.firstOrNull { it.id == key.removePrefix("c:") }
                            } else {
                                val id = key.removePrefix("t:").toLongOrNull()
                                if (id == null) null else vm.cloud.template(id).getOrNull()?.let { full ->
                                    runCatching {
                                        tplJson.decodeFromString(Character.serializer(), full.payload)
                                    }.getOrNull()
                                }
                            }
                        }
                        val a = firstKey?.let { resolve(it) }
                        val b = secondKey?.let { resolve(it) }
                        if (a == null || b == null) {
                            err = "角色内容读不出来，可能模板已下架"
                            busy = false
                            return@launch
                        }
                        val payload = tplJson.encodeToString(
                            DuoPayload.serializer(),
                            // 双人不支持状态机：角色自带的也剥离掉，避免带到不生效的场景
                            DuoPayload(
                                listOf(
                                    a.forTemplate().copy(stateMachine = null),
                                    b.forTemplate().copy(stateMachine = null)
                                ),
                                relation.trim()
                            )
                        )
                        vm.cloud.uploadTemplate(
                            title.trim(), summary.trim(), tag.trim(), payload, coverBytes, kind = "duo"
                        )
                            .onSuccess { onResult(true, "双人模板已发布，模板页可以看到") }
                            .onFailure { err = it.message; busy = false }
                    }
                }
            }
        }
    }
}

/**
 * 玩法模板上传表单。
 *
 * 选一个角色当主角，再写清任务目标、规则与开局提示；发布后模板页「玩法」栏单独展示。
 * 取用时任务会挂到角色卡上，每轮注入【任务玩法】段。
 */
@Composable
private fun GameplayUploadPane(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val chars = vm.data.value.characters.filterNot { it.builtIn }

    var source by remember { mutableStateOf(if (chars.isEmpty()) 1 else 0) }
    var cloud by remember { mutableStateOf<List<TemplateItem>>(emptyList()) }
    var cloudLoading by remember { mutableStateOf(false) }
    var cloudErr by remember { mutableStateOf<String?>(null) }
    // 多选：第一个是主角，后面按选择顺序是后续阶段陆续认识的配角
    val picked = remember { mutableStateListOf<String>() }

    var taskTitle by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf("") }
    var intro by remember { mutableStateOf("") }
    var stages by remember { mutableStateOf(listOf<StageDraft>()) }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("玩法") }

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
            else -> { coverPath = path; coverBytes = bytes; err = null }
        }
        picking = false
    }

    androidx.compose.runtime.LaunchedEffect(source) {
        if (source != 1 || cloud.isNotEmpty()) return@LaunchedEffect
        cloudLoading = true
        vm.cloud.templates(kind = TemplateKinds.SINGLE)
            .onSuccess { cloud = it.filter { t -> TemplateKinds.kindOf(t) == TemplateKinds.SINGLE } }
            .onFailure { cloudErr = it.message ?: "模板列表读不出来" }
        cloudLoading = false
    }

    val pickedLabels = picked.mapNotNull { key ->
        val name = if (key.startsWith("c:")) {
            chars.firstOrNull { "c:${it.id}" == key }?.name
        } else {
            cloud.firstOrNull { "t:${it.id}" == key }?.title
        }
        if (name.isNullOrBlank()) null else key to name
    }
    val ready = picked.isNotEmpty() && title.isNotBlank() &&
        stageDraftsValid(stages) && (goal.isNotBlank() || stages.isNotEmpty())

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill("本机角色") { source = 0; picked.clear(); err = null }
            SmallPill("云端模板") { source = 1; picked.clear(); err = null }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (source == 0) "按顺序挑一个或多个角色：第一个是主角，后面的是后续阶段陆续认识的人" else "从云端单人模板里挑一个或多个：第一个是主角，其余陆续登场",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
        )

        Spacer(Modifier.height(10.dp))
        if (source == 0 && chars.isEmpty()) {
            Text("本机还没有自建角色", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else if (source == 1 && cloudLoading) {
            Text("正在取回模板列表…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
        } else if (source == 1 && cloudErr != null) {
            Text(cloudErr!!, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose))
        } else if (source == 1 && cloud.isEmpty()) {
            Text("云端还没有单人模板", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else {
            val list = if (source == 0) {
                chars.map { Triple("c:${it.id}", it.name, it.tagline) }
            } else {
                cloud.map { Triple("t:${it.id}", it.title, it.summary) }
            }
            list.forEach { (key, name, sub) ->
                val order = picked.indexOf(key)
                val on = order >= 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) Ink.SurfaceMax else Ink.SurfaceHi)
                        .border(1.dp, if (on) Ink.Gold else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable {
                            err = null
                            if (on) {
                                picked.remove(key)
                            } else if (picked.size < 8) {
                                picked.add(key)
                                if (title.isBlank()) title = name
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = TextStyle(
                                fontFamily = Body, fontSize = 13.sp,
                                color = if (on) Ink.Gold else Ink.Text,
                                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
                            )
                        )
                        if (sub.isNotBlank()) {
                            Text(
                                sub,
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (on) {
                        Text(
                            if (order == 0) "主角" else "配角 $order",
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold)
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        JingField("任务名称", taskTitle, { taskTitle = it }, singleLine = true, hint = "例如：七天内让她说出真相")
        Spacer(Modifier.height(10.dp))
        JingField(
            "任务目标", goal, { goal = it },
            hint = if (stages.isEmpty()) "必填。这一局要达成什么，模型每轮都会照着推进" else "总目标，可留空；已写阶段时以各阶段目标为准"
        )
        Spacer(Modifier.height(10.dp))
        JingField("规则 / 失败条件", rules, { rules = it }, hint = "可选。写限制、倒计时或失败条件")
        Spacer(Modifier.height(10.dp))
        JingField("开局提示", intro, { intro = it }, hint = "可选。开局给玩家的第一条线索或指引")
        Spacer(Modifier.height(14.dp))
        GameplayStageEditor(stages = stages, onChange = { stages = it }, castChoices = pickedLabels)

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(58.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Ink.SurfaceMax)
                    .clickable {
                        err = null
                        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    },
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
                    Text("玩", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.GoldDeep))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("封面", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallPill(if (picking) "读取中…" else if (coverPath == null) "选照片" else "换一张") {
                        if (!picking) {
                            err = null
                            runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                    }
                    if (coverPath != null) SmallPill("去掉") { coverPath = null; coverBytes = null }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        JingField("标题", title, { title = it }, singleLine = true, hint = "最多 40 字")
        Spacer(Modifier.height(10.dp))
        JingField("一句话简介", summary, { summary = it }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        JingField("标签", tag, { tag = it }, singleLine = true)

        if (err != null) {
            Spacer(Modifier.height(10.dp))
            Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("取消") { onDismiss() } }
            Box(Modifier.weight(1.2f)) {
                PrimaryButton(
                    text = when {
                        busy -> "上传中…"
                        picking -> "读取照片…"
                        else -> "发布"
                    },
                    enabled = !busy && !picking && ready
                ) {
                    if (picked.isEmpty()) return@PrimaryButton
                    busy = true
                    err = null
                    scope.launch {
                        val resolve: suspend (String) -> Character? = { k ->
                            if (k.startsWith("c:")) {
                                chars.firstOrNull { "c:${it.id}" == k }
                            } else {
                                val id = k.removePrefix("t:").toLongOrNull()
                                if (id == null) null else vm.cloud.template(id).getOrNull()?.let { full ->
                                    runCatching {
                                        tplJson.decodeFromString(Character.serializer(), full.payload)
                                    }.getOrNull()
                                }
                            }
                        }
                        val roster = mutableListOf<Character>()
                        var missing = false
                        picked.forEach { k ->
                            val who = resolve(k)
                            if (who == null) missing = true else roster += who
                        }
                        if (missing || roster.isEmpty()) {
                            err = "角色内容读不出来，可能模板已下架"
                            busy = false
                            return@launch
                        }
                        val namesByKey = picked.mapIndexed { i, k -> k to roster[i].name }.toMap()
                        val gameplay = Gameplay(
                            title = taskTitle.trim(),
                            goal = goal.trim(),
                            rules = rules.trim(),
                            intro = intro.trim(),
                            stages = stages.map { it.toStage(namesByKey) }.filter { it.hasContent() }
                        ).clean()
                        if (!gameplay.valid()) {
                            err = "每个阶段都要写阶段目标"
                            busy = false
                            return@launch
                        }
                        val payload = tplJson.encodeToString(
                            GameplayPayload.serializer(),
                            GameplayPayload(
                                character = roster.first().forTemplate(),
                                gameplay = gameplay,
                                cast = roster.drop(1).map { it.forTemplate() }
                            )
                        )
                        vm.cloud.uploadTemplate(
                            title.trim(), summary.trim(), tag.trim(), payload, coverBytes,
                            kind = TemplateKinds.GAMEPLAY
                        )
                            .onSuccess { onResult(true, "玩法模板已发布，模板页「玩法」可以看到") }
                            .onFailure { err = it.message; busy = false }
                    }
                }
            }
        }
    }
}

/**
 * 群聊模板上传表单。
 *
 * 至少挑三个角色（两个是双人模板的事），可本机或云端单人模板混选；
 * 选中的顺序就是群聊成员顺序。
 */
@Composable
private fun GroupUploadPane(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val chars = vm.data.value.characters.filterNot { it.builtIn }

    var source by remember { mutableStateOf(if (chars.isEmpty()) 1 else 0) }
    var cloud by remember { mutableStateOf<List<TemplateItem>>(emptyList()) }
    var cloudLoading by remember { mutableStateOf(false) }
    var cloudErr by remember { mutableStateOf<String?>(null) }
    val picked = remember { mutableStateListOf<String>() }

    var desc by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("群聊") }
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
            else -> { coverPath = path; coverBytes = bytes; err = null }
        }
        picking = false
    }

    androidx.compose.runtime.LaunchedEffect(source) {
        if (source != 1 || cloud.isNotEmpty()) return@LaunchedEffect
        cloudLoading = true
        vm.cloud.templates(kind = TemplateKinds.SINGLE)
            .onSuccess { cloud = it.filter { t -> TemplateKinds.kindOf(t) == TemplateKinds.SINGLE } }
            .onFailure { cloudErr = it.message ?: "模板列表读不出来" }
        cloudLoading = false
    }

    val ready = picked.size >= 3 && desc.isNotBlank() && title.isNotBlank()

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPill("本机角色") { source = 0; picked.clear(); err = null }
            SmallPill("云端模板") { source = 1; picked.clear(); err = null }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (source == 0) "从本机自建角色里挑至少三个" else "从云端单人模板里挑至少三个",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
        )

        Spacer(Modifier.height(10.dp))
        if (source == 0 && chars.isEmpty()) {
            Text("本机还没有自建角色", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else if (source == 1 && cloudLoading) {
            Text("正在取回模板列表…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
        } else if (source == 1 && cloudErr != null) {
            Text(cloudErr!!, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose))
        } else if (source == 1 && cloud.isEmpty()) {
            Text("云端还没有单人模板", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim))
        } else {
            val list = if (source == 0) {
                chars.map { Triple("c:${it.id}", it.name, it.tagline) }
            } else {
                cloud.map { Triple("t:${it.id}", it.title, it.summary) }
            }
            list.forEach { (key, name, sub) ->
                val order = picked.indexOf(key)
                val on = order >= 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) Ink.SurfaceMax else Ink.SurfaceHi)
                        .border(1.dp, if (on) Ink.Gold else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable {
                            err = null
                            if (on) picked.remove(key)
                            else if (picked.size < 8) picked.add(key)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = TextStyle(
                                fontFamily = Body, fontSize = 13.sp,
                                color = if (on) Ink.Gold else Ink.Text,
                                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
                            )
                        )
                        if (sub.isNotBlank()) {
                            Text(
                                sub,
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (on) {
                        Text("第 ${order + 1} 个", style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold))
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
            Spacer(Modifier.height(2.dp))
            Text(
                when {
                    picked.size < 3 -> "已选 ${picked.size} 个，至少再选 ${3 - picked.size} 个"
                    else -> "已选 ${picked.size} 个，顺序就是成员顺序"
                },
                style = TextStyle(
                    fontFamily = Body, fontSize = 10.5.sp,
                    color = if (picked.size < 3) Ink.TextFaint else Ink.Gold
                )
            )
        }

        Spacer(Modifier.height(12.dp))
        JingField(
            "群聊简介", desc, { desc = it },
            hint = "必填。这是什么地方、大家为什么凑在一起"
        )
        Spacer(Modifier.height(10.dp))
        JingField("标题", title, { title = it }, singleLine = true, hint = "最多 40 字")
        Spacer(Modifier.height(10.dp))
        JingField("一句话简介", summary, { summary = it }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        JingField("标签", tag, { tag = it }, singleLine = true)

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(58.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Ink.SurfaceMax)
                    .clickable {
                        err = null
                        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    },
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
                    Text("群", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.GoldDeep))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("封面", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallPill(if (picking) "读取中…" else if (coverPath == null) "选照片" else "换一张") {
                        if (!picking) {
                            err = null
                            runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                    }
                    if (coverPath != null) SmallPill("去掉") { coverPath = null; coverBytes = null }
                }
            }
        }

        if (err != null) {
            Spacer(Modifier.height(10.dp))
            Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("取消") { onDismiss() } }
            Box(Modifier.weight(1.2f)) {
                PrimaryButton(
                    text = when {
                        busy -> "上传中…"
                        picking -> "读取照片…"
                        else -> "发布"
                    },
                    enabled = !busy && !picking && ready
                ) {
                    busy = true
                    err = null
                    val keys = picked.toList()
                    scope.launch {
                        val resolve: suspend (String) -> Character? = { k ->
                            if (k.startsWith("c:")) {
                                chars.firstOrNull { it.id == k.removePrefix("c:") }
                            } else {
                                val id = k.removePrefix("t:").toLongOrNull()
                                if (id == null) null else vm.cloud.template(id).getOrNull()?.let { full ->
                                    runCatching {
                                        tplJson.decodeFromString(Character.serializer(), full.payload)
                                    }.getOrNull()
                                }
                            }
                        }
                        val members = keys.mapNotNull { resolve(it) }
                        if (members.size != keys.size || members.size < 3) {
                            err = "角色内容读不出来，可能模板已下架"
                            busy = false
                            return@launch
                        }
                        val payload = tplJson.encodeToString(
                            GroupPayload.serializer(),
                            GroupPayload(
                                members.map { it.forTemplate().copy(stateMachine = null) },
                                desc.trim()
                            )
                        )
                        vm.cloud.uploadTemplate(
                            title.trim(), summary.trim(), tag.trim(), payload, coverBytes,
                            kind = TemplateKinds.GROUP
                        )
                            .onSuccess { onResult(true, "群聊模板已发布，模板页「群聊」可以看到") }
                            .onFailure { err = it.message; busy = false }
                    }
                }
            }
        }
    }
}

/**
 * 技能上传表单。
 *
 * 和对话页那个面板共用同一套解析（[SkillZip]），只是这里没有会话上下文，
 * 传完不自动启用，只提示去哪里勾。
 */
@Composable
private fun SkillUploadPane(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onResult: (Boolean, String) -> Unit
) {
    val context = LocalContext.current
    var parsed by remember { mutableStateOf<SkillZip.Parsed?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var fileName by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            err = "这个文件读不出来"
            return@rememberLauncherForActivityResult
        }
        fileName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "skill.zip"
        runCatching { SkillZip.parse(bytes, fileName) }
            .onSuccess { parsed = it; err = null }
            .onFailure { parsed = null; err = it.message ?: "这个包解析不了" }
    }

    val p = parsed

    Column {
        if (p == null) {
            Text("选一个 Claude skill 包", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Text(
                "压缩包里要有 SKILL.md。只读这一份正文，附件不解析；正文原样保存，不改写、不摘要、不截断。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
            )
            Spacer(Modifier.height(16.dp))
            GhostButton("选择 zip 文件") {
                err = null
                picker.launch(
                    arrayOf(
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/octet-stream",
                        "text/markdown",
                        "text/plain"
                    )
                )
            }
        } else {
            Text(p.name, style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = Ink.Text))
            if (p.summary.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(p.summary, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append(p.chars)
                    append(" 字")
                    if (p.files.isNotEmpty()) append(" · ${p.files.size} 份附件")
                    append(" · 来自 $fileName")
                    if (p.chars > 20000) append("\n整包会全部拼进提示词，这个长度多数模型装不下")
                },
                style = TextStyle(
                    fontFamily = Body, fontSize = 10.sp,
                    color = if (p.chars > 20000) Ink.Rose.copy(alpha = 0.85f) else Ink.TextFaint,
                    lineHeight = 15.sp
                )
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Ink.SurfaceMax)
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(
                    p.body.take(1000) + if (p.body.length > 1000) "\n…" else "",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp)
                )
            }
            Spacer(Modifier.height(10.dp))
            SmallPill("换一个文件") { parsed = null; err = null }
        }

        if (err != null) {
            Spacer(Modifier.height(10.dp))
            Text(err!!, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GhostButton("取消") { onDismiss() } }
            Box(Modifier.weight(1.2f)) {
                PrimaryButton(
                    text = if (busy) "上传中…" else "上传技能",
                    enabled = !busy && p != null
                ) {
                    val skill = parsed ?: return@PrimaryButton
                    busy = true
                    err = null
                    vm.uploadSkill(null, skill) { ok, text ->
                        busy = false
                        if (ok) onResult(true, "$text，去对话页勾选启用") else err = text
                    }
                }
            }
        }
    }
}
