package com.airoleplay.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Ink

enum class NavKind { Home, Chat, World, Template, Settings }

@Composable
fun NavGlyph(kind: NavKind, color: Color, active: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val sw = (if (active) 1.65 else 1.35).dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        when (kind) {
            NavKind.Home -> {
                drawCircle(color, radius = w * 0.31f, center = Offset(w / 2, h / 2), style = stroke)
                drawCircle(color, radius = w * (if (active) 0.11f else 0.085f), center = Offset(w / 2, h / 2))
                drawLine(
                    color,
                    Offset(w * 0.5f, h * 0.03f),
                    Offset(w * 0.5f, h * 0.16f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
            NavKind.Chat -> {
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.16f)
                    lineTo(w * 0.88f, h * 0.16f)
                    lineTo(w * 0.88f, h * 0.72f)
                    lineTo(w * 0.46f, h * 0.72f)
                    lineTo(w * 0.24f, h * 0.90f)
                    lineTo(w * 0.24f, h * 0.72f)
                    lineTo(w * 0.12f, h * 0.72f)
                    close()
                }
                drawPath(p, color, style = stroke)
                if (active) {
                    drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.36f, h * 0.44f))
                    drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.64f, h * 0.44f))
                }
            }
            NavKind.World -> {
                drawCircle(color, radius = w * 0.36f, center = Offset(w / 2, h / 2), style = stroke)
                drawOval(
                    color,
                    topLeft = Offset(w * 0.14f, h * 0.31f),
                    size = Size(w * 0.72f, h * 0.38f),
                    style = Stroke(width = (if (active) 1.25 else 1.05).dp.toPx())
                )
                drawLine(color, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.86f), strokeWidth = 1.1.dp.toPx())
            }
            NavKind.Template -> {
                val r = CornerRadius(w * 0.12f, w * 0.12f)
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.18f, h * 0.12f),
                    size = Size(w * 0.58f, h * 0.68f),
                    cornerRadius = r,
                    style = Stroke(width = 1.1.dp.toPx())
                )
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.30f, h * 0.26f),
                    size = Size(w * 0.58f, h * 0.68f),
                    cornerRadius = r,
                    style = stroke
                )
            }
            NavKind.Settings -> {
                listOf(0.28f, 0.50f, 0.72f).forEachIndexed { i, y ->
                    drawLine(color, Offset(w * 0.10f, h * y), Offset(w * 0.90f, h * y), strokeWidth = sw * 0.85f, cap = StrokeCap.Round)
                    val x = if (i == 1) 0.64f else 0.36f
                    drawCircle(color, radius = w * (if (active) 0.085f else 0.07f), center = Offset(w * x, h * y))
                }
            }
        }
    }
}

@Composable
fun JingBottomBar(current: NavKind, onSelect: (NavKind) -> Unit, bottomInset: Int = 0) {
    // 悬浮胶囊式底部栏：四周留出呼吸感边距，选中项配柔和金辉胶囊底衬与轻微上浮
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to Ink.Bg.copy(alpha = 0.82f),
                    1f to Ink.Bg
                )
            )
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp + bottomInset.dp)
    ) {
        val dockShape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(dockShape)
                .background(Ink.Bar)
                .background(
                    Brush.verticalGradient(
                        0f to Ink.Glass.copy(alpha = if (Ink.isDark) 0.08f else 0.35f),
                        0.4f to Color.Transparent,
                        1f to Color.Transparent
                    )
                )
                .border(1.dp, Ink.Line, dockShape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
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
            items.forEach { (kind, _, name) ->
                val active = kind == current
                val lift by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                    label = "nav-lift"
                )
                val tint by animateColorAsState(
                    targetValue = if (active) Ink.Gold else Ink.TextFaint,
                    animationSpec = tween(Motion.BASE, easing = Motion.Enter),
                    label = "nav-tint"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (active) Ink.Gold.copy(alpha = 0.13f) else Color.Transparent,
                    animationSpec = tween(Motion.BASE, easing = Motion.Enter),
                    label = "nav-pill-bg"
                )
                val press = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .weight(1f)
                        .pressScale(press, pressedScale = 0.92f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(pillBg)
                        .clickable(interactionSource = press, indication = null) { onSelect(kind) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.graphicsLayer { translationY = -1.5.dp.toPx() * lift }) {
                        NavGlyph(kind, tint, active = active)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        name,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = tint,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
