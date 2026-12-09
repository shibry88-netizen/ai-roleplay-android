package com.airoleplay.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.Palette
import com.airoleplay.app.ui.theme.UiStyle
import com.airoleplay.app.ui.theme.coverOf
import com.airoleplay.app.ui.theme.palettesOf

/**
 * 外观：先选风格，再选这套风格下的配色。
 *
 * 两层是有必要的：五个风格代表五种形状语汇（圆角、有没有描边、气泡带不带角），
 * 同一风格下再分深浅。摊平成一个十六行的长列表，用户只会看到一堆色块，
 * 看不出「Miuix 和 Material 到底差在哪」。
 *
 * 点风格卡只展开列表，不跳页；点配色立刻生效，不做「预览 + 确认」——
 * 颜色这种东西，看到才知道喜不喜欢。
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    // 默认展开当前正在用的那一族，用户一进来就能看到自己现在选的是哪套
    var open by remember { mutableStateOf<UiStyle?>(Ink.style) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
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

/**
 * 风格卡。
 *
 * 左边一小块「形状样张」：用该风格真实的圆角画两个方块，
 * 圆角差别一眼能看出来——这比写「圆角 24dp」有用得多。
 */
@Composable
private fun StyleCard(style: UiStyle, active: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val cover = coverOf(style)
    val count = palettesOf(style).size
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (active) 18.dp else 16.dp))
            .background(if (active) Ink.SurfaceMax else Ink.Surface)
            .border(
                1.dp,
                if (active) Ink.Gold.copy(alpha = 0.55f) else Ink.Line,
                RoundedCornerShape(if (active) 18.dp else 16.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 形状样张：用封面配色的真圆角，画「一张卡 + 一个气泡」
        Box(
            Modifier
                .size(width = 54.dp, height = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(cover.Bg),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(width = 38.dp, height = 24.dp)
                    .clip(RoundedCornerShape(cover.radiusCard.dp / 2))
                    .background(cover.Surface)
                    .border(1.dp, cover.Line, RoundedCornerShape(cover.radiusCard.dp / 2))
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 7.dp, bottom = 6.dp)
                    .size(width = 16.dp, height = 8.dp)
                    .clip(
                        if (cover.bubbleTail) RoundedCornerShape(6.dp, 6.dp, 2.dp, 6.dp)
                        else RoundedCornerShape(4.dp)
                    )
                    .background(cover.Gold)
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    style.label,
                    // fill = false：名字短的时候不占满整行，徽标才能紧跟在名字后面
                    modifier = Modifier.weight(1f, fill = false),
                    style = TextStyle(
                        fontFamily = if (style == UiStyle.Jing) Display else Body,
                        fontSize = 15.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = Ink.Text
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (active) {
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "使用中",
                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.Gold),
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            // 「几套」原来单独占一列，窄屏 + 大字号时会把说明文字挤成一条，
            // 还跟右边的箭头叠在一起。并进说明行，两行以内自动折。
            Text(
                "$count 套 · ${style.caption}",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) {
            Text(
                if (expanded) "︿" else "›",
                style = TextStyle(
                    fontFamily = if (expanded) Body else Display,
                    fontSize = if (expanded) 14.sp else 18.sp,
                    color = Ink.TextFaint
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ThemeRow(p: Palette, active: Boolean, onPick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(p.Bg)
            .border(
                1.dp,
                if (active) p.Gold else Ink.LineSoft,
                RoundedCornerShape(15.dp)
            )
            .clickable { onPick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 小样：底、卡、强调、正文，一眼看出这套色的性格
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.Surface)
                .border(1.dp, p.Line, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 18.dp, height = 3.dp).clip(CircleShape).background(p.Gold))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(width = 13.dp, height = 3.dp).clip(CircleShape).background(p.Text.copy(alpha = 0.7f)))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(width = 9.dp, height = 3.dp).clip(CircleShape).background(p.TextFaint))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = p.Text))
            Text(p.caption, style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = p.TextFaint))
        }
        if (active) {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(p.Gold),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", style = TextStyle(fontSize = 10.sp, color = p.OnGold))
            }
        }
    }
}
