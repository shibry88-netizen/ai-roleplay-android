package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.domain.ContextReport
import com.airoleplay.app.ui.components.Avatar
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState

/**
 * 逻辑双层聊天顶栏（从巨型 ChatScreen.kt 抽离）：
 * - 第一层：返回、头像、角色名、高频工具胶囊（注 / 记忆 / 趋势 / 上下文%）
 * - 第二层：剧情时钟 + 实时状态数值条（信息解耦，窄屏与大字号下都不再互相挤压）
 */
@Composable
internal fun ChatHeader(
    character: Character?,
    group: GroupChat?,
    ownerName: String,
    timeLine: String,
    stateLine: String,
    /** 渐进玩法的阶段进度；空串不显示，普通聊天顶栏保持不变。 */
    stageLine: String = "",
    /** 状态机的当前阶段；双人/普通群聊为空，不占位置。 */
    machineLine: String = "",
    noteActive: Boolean,
    report: ContextReport?,
    stats: List<StatDef>,
    state: CharState,
    onBack: () -> Unit,
    onNote: () -> Unit,
    onMemory: () -> Unit,
    onContext: () -> Unit,
    onStats: () -> Unit,
    onTrend: () -> Unit,
    /** 长按时间行打开「校正时间」。解析器推错了，这是唯一的出口。 */
    onEditClock: () -> Unit = {},
    /** 点时间行打开「剧情日历」：看日期、约定与跳转。 */
    onCalendar: () -> Unit = {}
) {
    BoxWithConstraints {
        val fs = LocalDensity.current.fontScale
        val compact = maxWidth < 380.dp || fs > 1.1f
        val tiny = maxWidth < 310.dp || fs > 1.55f
        val pad = if (compact) 10.dp else 14.dp

        Column(
            Modifier
                .fillMaxWidth()
                .background(Ink.Bar)
                .statusBarsPadding()
                .displayCutoutPadding()
        ) {
            // ── 第一层：身份与工具栏 ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = pad, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backPress = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(if (compact) 34.dp else 36.dp)
                        .pressScale(backPress, pressedScale = 0.92f)
                        .clip(CircleShape)
                        .background(Ink.Surface.copy(alpha = 0.85f))
                        .border(1.dp, Ink.Line, CircleShape)
                        .clickable(interactionSource = backPress, indication = null) { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("‹", style = TextStyle(fontSize = 22.sp, color = Ink.Text, fontFamily = Display))
                }
                Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                if (!tiny) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .border(1.dp, Ink.Gold.copy(alpha = 0.35f), CircleShape)
                            .padding(1.5.dp)
                    ) {
                        Avatar(
                            emoji = character?.emoji ?: "✦",
                            avatar = character?.avatar,
                            accent = character?.accent ?: 1,
                            size = if (compact) 30 else 34
                        )
                    }
                    Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                }
                Text(
                    ownerName,
                    style = TextStyle(
                        fontFamily = Display,
                        fontSize = if (compact) 17.sp else 18.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink.Text
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                HeaderChip(text = "注", active = noteActive, dense = compact, onClick = onNote)
                Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
                HeaderChip(text = if (compact) "忆" else "记忆", active = false, dense = compact, onClick = onMemory)
                Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
                HeaderChip(text = if (compact) "势" else "趋势", active = false, dense = compact, onClick = onTrend)
                Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
                ContextChip(report, dense = compact) { onContext() }
            }

            // ── 第二层：剧情时钟与状态数值带 ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Ink.Surface.copy(alpha = 0.55f))
                    .then(if (stats.isEmpty()) Modifier else Modifier.clickable { onStats() })
                    .padding(horizontal = pad + 2.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold))
                Spacer(Modifier.width(6.dp))
                Text(
                    timeLine,
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink.Gold,
                        letterSpacing = 0.3.sp
                    ),
                    maxLines = 1,
                    // 点：打开剧情日历；长按：校正时间。
                    // 这一行是钟点的入口，也是玩家纠正解析错误的地方。
                    modifier = Modifier
                        .testTag("chatTimeLine")
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onCalendar() },
                                onLongPress = { onEditClock() }
                            )
                        }
                )
                Text(
                    "  ·  ",
                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                )
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stateLine,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 10.5.sp,
                            color = Ink.TextDim,
                            letterSpacing = 0.2.sp
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (stats.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "调值 ›",
                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold)
                    )
                }
            }
            if (stageLine.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Ink.Gold.copy(alpha = 0.09f))
                        .padding(horizontal = pad + 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stageLine,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink.Gold,
                            letterSpacing = 0.2.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (machineLine.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Ink.Gold.copy(alpha = 0.05f))
                        .padding(horizontal = pad + 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Ink.Gold.copy(alpha = 0.75f)))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        machineLine,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 10.sp,
                            color = Ink.TextDim,
                            letterSpacing = 0.2.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
        }
    }
}

@Composable
private fun HeaderChip(text: String, active: Boolean, dense: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(press, pressedScale = 0.93f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Ink.Gold.copy(alpha = 0.14f) else Ink.Surface.copy(alpha = 0.78f))
            .border(
                1.dp,
                if (active) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                RoundedCornerShape(999.dp)
            )
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = if (dense) 8.dp else 10.dp, vertical = 5.5.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = if (dense) 10.sp else 10.5.sp,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                color = if (active) Ink.Gold else Ink.TextDim
            )
        )
    }
}
