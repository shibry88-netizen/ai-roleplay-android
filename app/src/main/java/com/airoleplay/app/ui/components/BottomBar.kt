package com.airoleplay.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer

enum class NavKind { Home, Chat, World, Template, Settings }

@Composable
fun NavGlyph(kind: NavKind, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
        when (kind) {
            NavKind.Home -> {
                drawCircle(color, radius = w * 0.30f, center = Offset(w / 2, h / 2), style = stroke)
                drawCircle(color, radius = w * 0.09f, center = Offset(w / 2, h / 2))
                drawLine(color, Offset(w * 0.5f, h * 0.02f), Offset(w * 0.5f, h * 0.16f), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
            }
            NavKind.Chat -> {
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.16f)
                    lineTo(w * 0.88f, h * 0.16f)
                    lineTo(w * 0.88f, h * 0.72f)
                    lineTo(w * 0.46f, h * 0.72f)
                    lineTo(w * 0.24f, h * 0.9f)
                    lineTo(w * 0.24f, h * 0.72f)
                    lineTo(w * 0.12f, h * 0.72f)
                    close()
                }
                drawPath(p, color, style = stroke)
            }
            NavKind.World -> {
                drawCircle(color, radius = w * 0.36f, center = Offset(w / 2, h / 2), style = stroke)
                drawOval(
                    color,
                    topLeft = Offset(w * 0.14f, h * 0.31f),
                    size = Size(w * 0.72f, h * 0.38f),
                    style = Stroke(width = 1.1.dp.toPx())
                )
                drawLine(color, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.86f), strokeWidth = 1.dp.toPx())
            }
            NavKind.Template -> {
                // 一叠纸：两张错开的圆角矩形，后面那张只露一条边
                val r = androidx.compose.ui.geometry.CornerRadius(w * 0.12f, w * 0.12f)
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.18f, h * 0.12f),
                    size = Size(w * 0.58f, h * 0.68f),
                    cornerRadius = r,
                    style = Stroke(width = 1.1.dp.toPx())
                )
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.3f, h * 0.26f),
                    size = Size(w * 0.58f, h * 0.68f),
                    cornerRadius = r,
                    style = stroke
                )
            }
            NavKind.Settings -> {
                listOf(0.28f, 0.5f, 0.72f).forEachIndexed { i, y ->
                    drawLine(color, Offset(w * 0.1f, h * y), Offset(w * 0.9f, h * y), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
                    val x = if (i == 1) 0.62f else 0.38f
                    drawCircle(color, radius = w * 0.07f, center = Offset(w * x, h * y))
                }
            }
        }
    }
}

@Composable
fun JingBottomBar(current: NavKind, onSelect: (NavKind) -> Unit, bottomInset: Int = 0) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Ink.Bar)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp + bottomInset.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val items = listOf(
                Triple(NavKind.Home, "境", "首页"),
                Triple(NavKind.Chat, "语", "对话"),
                Triple(NavKind.World, "界", "世界"),
                Triple(NavKind.Template, "册", "模板"),
                Triple(NavKind.Settings, "设", "设置")
            )
            items.forEach { (kind, glyph, name) ->
                val active = kind == current
                // 切页时图标抬一点、颜色渐变，而不是整块瞬间换色。
                // 底部栏一直在视野里，硬切最容易被眼睛抓到。
                val lift by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                    label = "nav-lift"
                )
                val tint by animateColorAsState(
                    targetValue = if (active) Ink.Gold else Ink.TextFaint,
                    animationSpec = tween(Motion.BASE, easing = Motion.Enter),
                    label = "nav-tint"
                )
                val press = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .pressScale(press, pressedScale = 0.92f)
                        .graphicsLayer { translationY = -2.5.dp.toPx() * lift }
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(interactionSource = press, indication = null) { onSelect(kind) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NavGlyph(kind, tint)
                    Text(
                        name,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                            color = tint,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
