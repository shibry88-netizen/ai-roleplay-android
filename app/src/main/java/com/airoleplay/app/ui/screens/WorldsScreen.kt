package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.DashedCard
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.StaggerIn
import com.airoleplay.app.ui.components.accentOf
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

@Composable
fun WorldsScreen(vm: AppViewModel, onOpenWorld: (String) -> Unit, onNewWorld: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()

    Backdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("世界", style = TextStyle(fontFamily = Display, fontSize = 36.sp, color = Ink.Text))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "他们生活的地方，也是 prompt 里的规则",
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                        )
                    }
                    val addPress = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .pressScale(addPress, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable(interactionSource = addPress, indication = null) { onNewWorld() }
                            .padding(horizontal = 16.dp, vertical = 8.5.dp)
                    ) {
                        Text(
                            "＋ 新建",
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink.OnGold
                            )
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }

            itemsIndexed(data.worlds, key = { _, w -> w.id }) { idx, w ->
                StaggerIn(idx) {
                    val press = remember { MutableInteractionSource() }
                    val shape = RoundedCornerShape(Ink.radiusCard.coerceAtLeast(20).dp)
                    val ruleCount = w.rule.lines().count { it.isNotBlank() }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(154.dp)
                            .pressScale(press)
                            .clip(shape)
                            .background(Brush.linearGradient(accentOf(w.accent)))
                            .border(1.dp, Ink.Glass.copy(alpha = 0.24f), shape)
                            .clickable(interactionSource = press, indication = null) { onOpenWorld(w.id) }
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xD407070A), Color(0x7307070A), Color(0x1F07070A))
                                    )
                                )
                        )
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x33FFFFFF))
                                        .border(1.dp, Color(0x2EFFFFFF), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(w.emoji, style = TextStyle(fontSize = 20.sp))
                                }
                                Spacer(Modifier.weight(1f))
                                if (w.custom) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0x3DFFFFFF))
                                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 9.dp, vertical = 3.5.dp)
                                    ) {
                                        Text(
                                            "自定义",
                                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Color.White, fontWeight = FontWeight.Medium)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x4D07070A))
                                        .border(1.dp, Color(0x29FFFFFF), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 9.dp, vertical = 3.5.dp)
                                ) {
                                    Text(
                                        if (ruleCount == 0) "尚未填写规则" else "$ruleCount 条规则",
                                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Color(0xCCFFFFFF))
                                    )
                                }
                            }
                            Column {
                                Text(
                                    w.name,
                                    style = TextStyle(fontFamily = Display, fontSize = 25.sp, fontWeight = FontWeight.Medium, color = Color.White),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    w.desc,
                                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Color(0xD9FFFFFF)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            item {
                Spacer(Modifier.height(6.dp))
                DashedCard(
                    modifier = Modifier.fillMaxWidth(),
                    corner = Ink.radiusCard.coerceAtMost(20),
                    borderColor = Ink.Line,
                    onClick = onNewWorld
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 17.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "＋ 新建一个世界",
                            style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink.Gold)
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                GlassCard(Modifier.fillMaxWidth(), color = Ink.Surface.copy(alpha = 0.72f)) {
                    Column(Modifier.padding(15.dp)) {
                        Label("世界书 · 会被拼进角色 prompt", Ink.GoldDeep)
                        Spacer(Modifier.height(7.dp))
                        Text(
                            "基础设定描述世界如何运转；时代给出时间坐标；规则是硬约束——模型会据此判断什么能做、什么会发生。",
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 19.sp)
                        )
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}
