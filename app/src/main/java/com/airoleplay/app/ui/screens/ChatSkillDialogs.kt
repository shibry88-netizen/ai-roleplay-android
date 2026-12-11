@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.airoleplay.app.ui.screens
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.focus.onFocusChanged
import com.airoleplay.app.ui.components.pressScale
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.bubbleShape
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.DeltaText
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.data.SkillItem
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.SkillZip
import com.airoleplay.app.domain.StoryClock
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.ui.theme.Ink
import android.provider.OpenableColumns
import java.io.File

/**
 * 技能面板。
 *
 * 只做三件事：勾选（写进当前会话）、上传 zip、删自己传的。技能正文在这里不显示全文，
 * 只显示字数和描述——用户要确认的是「带了哪几个」，不是逐字校对。
 */
@Composable
internal fun SkillSheet(
    vm: AppViewModel,
    chatId: String,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val chat = data.chats.find { it.id == chatId }
    val enabled = chat?.enabledSkills.orEmpty().toSet()
    var deleting by remember { mutableStateOf<SkillItem?>(null) }
    var detail by remember { mutableStateOf<SkillItem?>(null) }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(Ink.Bar)
                    .clickable { }
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .width(34.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Ink.Line)
                        .align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("技能", style = TextStyle(fontFamily = Display, fontSize = 20.sp, color = Ink.Text))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "只对当前会话生效",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "完成",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold),
                        modifier = Modifier.clickable { onDismiss() }.padding(6.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "勾选的技能会原文放在系统提示最前面，一个字都不改。字越多越挤占上下文，长技能建议单独开一个会话。",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 17.sp)
                )
                Spacer(Modifier.height(10.dp))

                if (!vm.cloud.loggedIn) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            "先登录云账号，才能下载你上传的技能",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                        )
                    }
                } else if (vm.skillsLoading && vm.skills.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("加载中…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
                    }
                } else if (vm.skills.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("还没有技能", style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "把 Claude 的 skill 打包成 zip 传上来",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                        }
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        items(vm.skills, key = { it.id }) { s ->
                            val on = s.id in enabled
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { vm.toggleSkill(chatId, s.id) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (on) Ink.Gold else Color.Transparent)
                                        .border(1.dp, if (on) Ink.Gold else Ink.Line, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (on) {
                                        Text(
                                            "✓",
                                            style = TextStyle(fontSize = 11.sp, color = Ink.OnGold, fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        s.name,
                                        style = TextStyle(
                                            fontFamily = Body,
                                            fontSize = 14.sp,
                                            color = if (on) Ink.Text else Ink.TextDim
                                        ),
                                        maxLines = 1
                                    )
                                    if (s.summary.isNotBlank()) {
                                        Text(
                                            s.summary,
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                            maxLines = 1
                                        )
                                    }
                                }
                                val total = if (s.size > 0) s.size else s.body.length.toLong()
                                Text(
                                    buildString {
                                        append(total)
                                        append(" 字")
                                        val n = s.files.count { it.kind != "manual" && it.text.isNotBlank() }
                                        if (n > 0) append(" · $n 份")
                                        if (total > 20000) append(" · 偏长")
                                    },
                                    style = TextStyle(
                                        fontFamily = Body, fontSize = 10.sp,
                                        color = if (total > 20000) Ink.Rose.copy(alpha = 0.85f) else Ink.TextFaint
                                    )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "详情",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Gold.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .clickable { detail = s }
                                        .padding(horizontal = 3.dp, vertical = 6.dp)
                                )
                                if (s.mine) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "删",
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose.copy(alpha = 0.8f)),
                                        modifier = Modifier
                                            .clickable { deleting = s }
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft.copy(alpha = 0.5f)))
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink.SurfaceHi)
                            .border(1.dp, Ink.Line, RoundedCornerShape(12.dp))
                            .clickable(enabled = vm.cloud.loggedIn && !busy) { onPickFile() }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "＋ 上传 skill（zip）",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = if (vm.cloud.loggedIn) Ink.Gold else Ink.TextFaint)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "刷新",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim),
                        modifier = Modifier
                            .clickable(enabled = !vm.skillsLoading) {
                                busy = true
                                vm.refreshSkills(quiet = false)
                                busy = false
                            }
                            .padding(8.dp)
                    )
                }
            }
        }
    }

    detail?.let { item ->
        SkillDetailDialog(item) { detail = null }
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Ink.SurfaceHi,
            title = { Text("删掉「${target.name}」？", fontFamily = Display, color = Ink.Text) },
            text = {
                Text(
                    "云端和本地都会删掉，正在启用它的会话下次也不再生效。",
                    fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.deleteSkill(target.id) { _, _ -> }
                }) { Text("删除", color = Ink.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消", color = Ink.TextDim) }
            }
        )
    }
}

/** 上传前的确认：名称、描述、字数、正文开头。正文本身不会被改写。 */
@Composable
internal fun UploadSkillDialog(
    parsed: SkillZip.Parsed,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Ink.SurfaceHi)
                    .padding(18.dp)
            ) {
                Text("上传技能", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.height(10.dp))
                Text(parsed.name, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Gold))
                if (parsed.summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        parsed.summary,
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    buildString {
                        append(parsed.chars)
                        append(" 字 · 正文原样保存")
                        if (parsed.files.isNotEmpty()) append("，另带 ${parsed.files.size} 份附件")
                        if (parsed.chars > 20000) append("。整包会全部拼进提示词，这个长度多数模型装不下")
                    },
                    style = TextStyle(
                        fontFamily = Body, fontSize = 10.5.sp,
                        color = if (parsed.chars > 20000) Ink.Rose.copy(alpha = 0.85f) else Ink.TextFaint,
                        lineHeight = 16.sp
                    )
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Ink.Surface)
                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        parsed.body.take(1200) + if (parsed.body.length > 1200) "\n…" else "",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim, lineHeight = 17.sp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消", color = Ink.TextDim) }
                    TextButton(onClick = onConfirm) { Text("上传", color = Ink.Gold) }
                }
            }
        }
    }
}

/**
 * 技能详情：正文之外的东西都在这里——附件清单和安装说明。
 *
 * 安装说明只给人看，不进提示词；附件则相反，是会被整份拼进去的，所以这里把
 * 每份的字数标出来，用户能提前知道勾上它要付多少上下文。
 */
@Composable
internal fun SkillDetailDialog(skill: SkillItem, onDismiss: () -> Unit) {
    val attachments = skill.files.filter { it.kind != "manual" && it.text.isNotBlank() }
    val manual = skill.files.firstOrNull { it.kind == "manual" && it.text.isNotBlank() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { onDismiss() }
                .padding(horizontal = 18.dp, vertical = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Ink.SurfaceHi)
                    .clickable { }
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(skill.name, style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                        if (skill.summary.isNotBlank()) {
                            Text(
                                skill.summary,
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim),
                                maxLines = 2
                            )
                        }
                    }
                    Text(
                        "关闭",
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold),
                        modifier = Modifier.clickable { onDismiss() }.padding(6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "正文 ${skill.body.length} 字 · ${attachments.size} 份附件共 ${attachments.sumOf { it.text.length }} 字 · 启用后全部拼进提示词",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
                )
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                LazyColumn(Modifier.weight(1f).padding(top = 10.dp)) {
                    if (attachments.isEmpty()) {
                        item {
                            Text(
                                "这个技能没有附件，只有 SKILL.md 正文。",
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                            )
                        }
                    } else {
                        items(attachments, key = { it.path }) { f ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (f.kind == "script") "脚本" else "参考",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Ink.TextFaint),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Ink.SurfaceMax)
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    f.path,
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${f.text.length} 字",
                                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                                )
                            }
                        }
                    }
                    if (manual != null) {
                        item {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "安装说明",
                                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text)
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Ink.Surface)
                                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                Text(
                                    manual.text,
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim, lineHeight = 16.sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
