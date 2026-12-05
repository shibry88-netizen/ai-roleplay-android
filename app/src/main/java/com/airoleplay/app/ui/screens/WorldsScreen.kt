package com.airoleplay.app.ui.screens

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.components.SectionTitle
import com.airoleplay.app.ui.components.accentOf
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
                        Text("世界", style = TextStyle(fontFamily = Display, fontSize = 38.sp, color = Ink.Text))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "他们生活的地方，也是 prompt 里的规则",
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint)
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold)
                            .clickable { onNewWorld() }
                            .padding(horizontal = 15.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "＋ 新建",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Color(0xFF171207))
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            items(data.worlds, key = { it.id }) { w ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(accentOf(w.accent)))
                        .clickable { onOpenWorld(w.id) }
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xCC07070A), Color(0x6607070A), Color(0x1107070A))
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
                            Text(w.emoji, style = TextStyle(fontSize = 26.sp))
                            Spacer(Modifier.weight(1f))
                            if (w.custom) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0x33FFFFFF))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "自定义",
                                        style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Color.White)
                                    )
                                }
                            }
                        }
                        Column {
                            Text(
                                w.name,
                                style = TextStyle(fontFamily = Display, fontSize = 25.sp, color = Color.White)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                w.desc,
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Color(0xCCFFFFFF)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(7.dp))
                            Text(
                                if (w.rule.isBlank()) "尚未填写规则" else "${w.rule.lines().count { it.isNotBlank() }} 条规则",
                                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Color(0x88FFFFFF))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            item {
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(20.dp))
                        .clickable { onNewWorld() }
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("＋ 新建一个世界", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold))
                }
                Spacer(Modifier.height(24.dp))
                Label("世界书 · 会被拼进角色 prompt")
                Spacer(Modifier.height(8.dp))
                Text(
                    "基础设定描述世界如何运转；时代给出时间坐标；规则是硬约束——模型会据此判断什么能做、什么会发生。",
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 19.sp)
                )
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}
