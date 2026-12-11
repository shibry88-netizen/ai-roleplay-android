package com.airoleplay.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.Palette
import com.airoleplay.app.ui.theme.UiStyle
import com.airoleplay.app.ui.theme.coverOf
import com.airoleplay.app.ui.theme.palettesOf
import androidx.compose.foundation.layout.navigationBarsPadding

/**
 * 外观：先选风格，再选这套风格下的配色。
 *
 * 两层是有必要的：五个风格代表五种形状语汇（圆角、有没有描边、气泡带不带角），
 * 同一风格下再分深浅。点风格卡展开列表，点配色立刻生效。
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<UiStyle?>(Ink.style) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            ScreenHeader("外观", "选一种风格，再挑配色", onBack = onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(UiStyle.values().toList()) { st ->
                    StyleCard(
                        style = st,
                        active = Ink.style == st,
                        expanded = open == st,
                        onClick = { open = if (open == st) null else st }
                    )
                    AnimatedVisibility(
                        visible = open == st,
                        enter = fadeIn(tween(180)) + expandVertically(tween(240, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(Modifier.height(2.dp))
                            palettesOf(st).forEach { p ->
                                ThemeRow(p, Ink.key == p.key) { Ink.apply(ctx, p) }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleCard(style: UiStyle, active: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val cover = coverOf(style)
    val count = palettesOf(style).size
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(if (active) 20.dp else 18.dp)
    val rot by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "style-chevron"
    )

    Row(
        Modifier
            .fillMaxWidth()
            .pressScale(press)
            .clip(shape)
            .background(if (active) Ink.SurfaceMax else Ink.Surface)
            .border(
                1.dp,
                if (active) Ink.Gold.copy(alpha = 0.58f) else Ink.Line,
                shape
            )
            .clickable(interactionSource = press, indication = null) { onClick() }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 迷你界面样张：真实预览该风格的卡片圆角、AI 气泡与用户气泡
        Box(
            Modifier
                .size(width = 62.dp, height = 50.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(cover.Bg)
                .border(1.dp, cover.Line, RoundedCornerShape(13.dp))
                .padding(6.dp)
        ) {
            // 顶部卡片块
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape((cover.radiusCard / 3).coerceAtLeast(3).dp))
                    .background(cover.Surface)
                    .border(0.7.dp, cover.Line, RoundedCornerShape((cover.radiusCard / 3).coerceAtLeast(3).dp))
            )
            // 左下 AI 气泡
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 2.dp)
                    .size(width = 24.dp, height = 10.dp)
                    .clip(
                        if (cover.bubbleTail) RoundedCornerShape(2.dp, 6.dp, 6.dp, 6.dp)
                        else RoundedCornerShape(5.dp)
                    )
                    .background(cover.bubbleAi)
                    .border(
                        0.7.dp,
                        cover.bubbleAiLine,
                        if (cover.bubbleTail) RoundedCornerShape(2.dp, 6.dp, 6.dp, 6.dp)
                        else RoundedCornerShape(5.dp)
                    )
            )
            // 右下用户气泡
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 11.dp)
                    .size(width = 22.dp, height = 10.dp)
                    .clip(
                        if (cover.bubbleTail) RoundedCornerShape(6.dp, 6.dp, 2.dp, 6.dp)
                        else RoundedCornerShape(5.dp)
                    )
                    .background(cover.Gold)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    style.label,
                    modifier = Modifier.weight(1f, fill = false),
                    style = TextStyle(
                        fontFamily = if (style == UiStyle.Jing) Display else Body,
                        fontSize = 16.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = Ink.Text
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (active) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.Gold.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "使用中",
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "$count 套 · ${style.caption}",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Ink.SurfaceHi.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "›",
                modifier = Modifier.graphicsLayer { rotationZ = rot },
                style = TextStyle(
                    fontFamily = Display,
                    fontSize = 18.sp,
                    color = if (expanded) Ink.Gold else Ink.TextFaint
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ThemeRow(p: Palette, active: Boolean, onPick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 6.dp)
            .pressScale(press)
            .clip(shape)
            .background(p.Bg)
            .border(
                if (active) 1.5.dp else 1.dp,
                if (active) p.Gold else Ink.LineSoft,
                shape
            )
            .clickable(interactionSource = press, indication = null) { onPick() }
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 色板小样：底色、卡片、强调色、主文本、辅色圆点
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(p.Surface)
                .border(1.dp, p.Line, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 20.dp, height = 3.5.dp).clip(CircleShape).background(p.Gold))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(width = 14.dp, height = 3.dp).clip(CircleShape).background(p.Text.copy(alpha = 0.75f)))
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(4.dp).clip(CircleShape).background(p.Sage))
                    Box(Modifier.size(4.dp).clip(CircleShape).background(p.Blue))
                    Box(Modifier.size(4.dp).clip(CircleShape).background(p.Rose))
                }
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.name,
                style = TextStyle(fontFamily = Body, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = p.Text)
            )
            Spacer(Modifier.height(2.dp))
            Text(p.caption, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = p.TextFaint))
        }
        if (active) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(p.Gold),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.OnGold))
            }
        }
    }
}
