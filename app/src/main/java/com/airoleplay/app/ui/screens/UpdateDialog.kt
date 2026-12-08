package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.net.Announcement
import com.airoleplay.app.net.UpdateInfo
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 启动时的更新提示。
 *
 * 只在检测到新版本时出现。下载期间按钮变进度条；验签不过或全部通道失败时
 * 把原因摆在明面上，而不是让用户对着一个转圈发呆。
 */
@Composable
fun UpdateDialog(vm: AppViewModel, info: UpdateInfo) {
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.78f
    val progress = vm.updateProgress
    val err = vm.updateError

    Dialog(
        // 点弹窗外不关：启动时手指还在屏幕上，很容易一碰就把它收掉。
        // 返回键仍然可以关，但只关这一次，不写「稍后」。
        onDismissRequest = { if (progress == null) vm.hideUpdate() },
        properties = DialogProperties(dismissOnClickOutside = false)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxH)
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("有新版本", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text))
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ink.Gold.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        "${vm.updater.currentVersion} → ${info.version}",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    info.notes.ifBlank { "这次更新没有写说明。" },
                    style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextDim, lineHeight = 21.sp)
                )
            }

            if (err != null) {
                Spacer(Modifier.height(12.dp))
                Text(err, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose))
            }

            Spacer(Modifier.height(16.dp))
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = Ink.Gold,
                    trackColor = Ink.SurfaceMax
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (progress <= 0f) "正在连接…" else "下载中 ${(progress * 100).toInt()}%",
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { GhostButton("稍后") { vm.dismissUpdate() } }
                    Box(Modifier.weight(1.3f)) {
                        PrimaryButton(if (err == null) "立即更新" else "重试") { vm.startUpdate() }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "下载后会自动校验签名，确认是官方包才安装。",
                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                )
            }
        }
    }
}

/**
 * 云公告。
 *
 * 强制公告（force）没有「知道了」以外的退路，普通公告点掉就不再弹。
 */
@Composable
fun AnnounceDialog(items: List<Announcement>, onDismiss: () -> Unit) {
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.72f
    Dialog(onDismissRequest = { if (items.none { it.force }) onDismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxH)
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Text("公告", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text))
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items.forEach { a ->
                    val warn = a.level == "warn"
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (warn) Ink.Rose.copy(alpha = 0.08f) else Ink.Surface)
                            .border(
                                1.dp,
                                if (warn) Ink.Rose.copy(alpha = 0.35f) else Ink.LineSoft,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                a.title,
                                style = TextStyle(
                                    fontFamily = Body, fontSize = 13.5.sp,
                                    color = if (warn) Ink.Rose else Ink.Text,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (a.force) {
                                Spacer(Modifier.width(8.dp))
                                Text("必读", style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.Rose))
                            }
                        }
                        if (a.body.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                a.body,
                                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("知道了") { onDismiss() }
        }
    }
}
