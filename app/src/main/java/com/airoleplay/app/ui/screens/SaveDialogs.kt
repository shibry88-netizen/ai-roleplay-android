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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.SaveSlot
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 开对话前选存档。
 *
 * 「继续存档」接着那一局的进度、设定和对话；「从全新模板开始」另开一份干净的存档。
 * 两者互不干扰 —— 之后改模板不会动已经在玩的那一局。
 */
@Composable
fun SavePickerDialog(
    vm: AppViewModel,
    ownerId: String,
    ownerName: String,
    saves: List<SaveSlot>,
    onPick: (saveId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.72f
    JingDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxH)
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Text("和$ownerName 开始对话", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Text(
                "存档和模板是分开的：继续存档会接着上次的进度；从头开始会用模板的初始状态另开一份。",
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
            )
            Spacer(Modifier.height(16.dp))

            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                saves.forEach { s ->
                    val chats = vm.store.data.value.chats.count { it.saveId == s.id }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ink.Surface)
                            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                            .clickable { onPick(s.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text, fontWeight = FontWeight.Medium))
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "m ${s.state.m} · d ${s.state.d} · de ${s.state.de} · shame ${s.state.shame}" +
                                    if (chats > 0) " · $chats 段对话" else " · 还没说过话",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (s.state.scene.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    s.state.scene,
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text("继续 →", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Gold))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Ink.Gold)
                    .clickable { onPick(null) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "从全新模板开始",
                    style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold)
                )
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("取消") { onDismiss() }
        }
    }
}

/**
 * 保存设定时选写入范围。
 *
 * 模板和存档分开存之后，改模板默认不该动正在玩的那一局，所以保存时必须问一句。
 */
@Composable
fun SaveScopeDialog(
    characterName: String,
    saveCount: Int,
    onPick: (AppViewModel.SaveScope) -> Unit,
    onDismiss: () -> Unit
) {
    JingDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Text("这次修改写到哪？", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Text(
                "「$characterName」有 $saveCount 份存档。模板和存档是分开的，改模板不会动已经在玩的存档。",
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
            )
            Spacer(Modifier.height(16.dp))

            ScopeOption(
                "只改模板",
                "存档保持它开始时的设定，正在玩的这一局不受影响。"
            ) { onPick(AppViewModel.SaveScope.TEMPLATE_ONLY) }
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                "模板和全部存档一起改",
                "所有存档立刻用上新设定；进度和对话记录不动。"
            ) { onPick(AppViewModel.SaveScope.TEMPLATE_AND_SAVES) }
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                "只改存档",
                "模板保持原样。只有存档里的设定变，适合只想试一下。"
            ) { onPick(AppViewModel.SaveScope.SAVES_ONLY) }

            Spacer(Modifier.height(12.dp))
            GhostButton("取消") { onDismiss() }
        }
    }
}

@Composable
private fun ScopeOption(title: String, desc: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(title, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text, fontWeight = FontWeight.Medium))
        Spacer(Modifier.height(3.dp))
        Text(desc, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint))
    }
}
