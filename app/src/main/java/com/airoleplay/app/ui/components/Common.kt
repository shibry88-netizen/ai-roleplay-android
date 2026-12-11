package com.airoleplay.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.airoleplay.app.data.CharState
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.UiStyle
import java.io.File

val Accents: List<List<Color>> = listOf(
    listOf(Color(0xFF1F283A), Color(0xFF6B85AD)),
    listOf(Color(0xFF2C2217), Color(0xFF947240)),
    listOf(Color(0xFF192821), Color(0xFF5D876D)),
    listOf(Color(0xFF2D1E1B), Color(0xFF9E6859)),
    listOf(Color(0xFF261C2E), Color(0xFF8C709B))
)

fun accentOf(index: Int): List<Color> = Accents[index.mod(Accents.size)]

@Composable
fun Backdrop(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Ink.BgGlow,
                    0.38f to Ink.Bg,
                    1f to Ink.Bg
                )
            )
    ) {
        // 细腻双光源氛围层：左上主光晕 + 右下微弱回光，提升层次感而不喧宾夺主
        Canvas(Modifier.fillMaxSize()) {
            val topRadius = size.width * 1.15f
            val topCenter = Offset(size.width * 0.08f, size.height * 0.04f)
            val topAlpha = if (Ink.style == UiStyle.Glass) 0.34f else (Ink.glow * 1.15f).coerceAtMost(0.24f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Ink.Gold.copy(alpha = topAlpha), Color.Transparent),
                    center = topCenter,
                    radius = topRadius
                ),
                radius = topRadius,
                center = topCenter
            )

            val bottomRadius = size.width * 0.92f
            val bottomCenter = Offset(size.width * 0.96f, size.height * 0.86f)
            val bottomAlpha = if (Ink.style == UiStyle.Glass) 0.22f else (Ink.glow * 0.45f).coerceAtMost(0.08f)
            val bottomTint = if (Ink.style == UiStyle.Glass) Ink.Rose else Ink.Blue
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(bottomTint.copy(alpha = bottomAlpha), Color.Transparent),
                    center = bottomCenter,
                    radius = bottomRadius
                ),
                radius = bottomRadius,
                center = bottomCenter
            )
        }
        content()
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    color: Color = Ink.Surface,
    corner: Int = -1,
    borderColor: Color = Ink.Line,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    // corner < 0 表示「跟主题走」：显式传值的调用点保持原样
    val radius = if (corner >= 0) corner else Ink.radiusCard
    val shape = RoundedCornerShape(radius.dp)
    val press = remember { MutableInteractionSource() }
    val showBorder = Ink.style != UiStyle.Miuix || borderColor != Ink.Line
    val sheenAlpha = when {
        Ink.style == UiStyle.Glass -> 0.16f
        Ink.isDark -> 0.06f
        else -> 0.35f
    }

    val base = modifier
        .pressScale(press)
        .clip(shape)
        .background(color)
        .background(
            Brush.verticalGradient(
                0f to Ink.Glass.copy(alpha = sheenAlpha),
                0.35f to Color.Transparent,
                1f to Color.Transparent
            )
        )
        .then(if (showBorder) Modifier.border(1.dp, borderColor, shape) else Modifier)
        .let {
            when {
                onClick != null && onLongClick != null ->
                    it.combinedClickable(
                        interactionSource = press,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                onClick != null -> it.clickable(
                    interactionSource = press,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClick = onClick
                )
                else -> it
            }
        }
    Box(base) { content() }
}

/** 真正的虚线圆角卡片，用于「新建角色 / 新建世界」等轻入口。 */
@Composable
fun DashedCard(
    modifier: Modifier = Modifier,
    corner: Int = -1,
    borderColor: Color = Ink.Line,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val radius = (if (corner >= 0) corner else Ink.radiusCard).dp
    val shape = RoundedCornerShape(radius)
    val press = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(press)
            .clip(shape)
            .background(Ink.Surface.copy(alpha = 0.45f))
            .clickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
    ) {
        Canvas(Modifier.matchParentSize()) {
            val r = radius.toPx()
            drawRoundRect(
                color = borderColor,
                cornerRadius = CornerRadius(r, r),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                )
            )
        }
        content()
    }
}

@Composable
fun Label(text: String, color: Color = Ink.TextFaint, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = TextStyle(
            fontFamily = Body,
            fontSize = 10.sp,
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip
    )
}

@Composable
fun SectionTitle(title: String, caption: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 3.dp, height = 15.dp)
                        .clip(CircleShape)
                        .background(Ink.Gold.copy(alpha = 0.8f))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = TextStyle(
                        fontFamily = Display,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink.Text
                    )
                )
            }
            if (caption != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    caption,
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint),
                    modifier = Modifier.padding(start = 11.dp)
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun Avatar(
    emoji: String,
    avatar: String?,
    accent: Int,
    size: Int,
    modifier: Modifier = Modifier
) {
    val colors = accentOf(accent)
    Box(
        modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(colors))
            .border(1.dp, Ink.Glass.copy(alpha = if (Ink.isDark) 0.24f else 0.14f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!avatar.isNullOrBlank() && File(avatar).exists()) {
            AsyncImage(
                model = File(avatar),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(emoji, fontSize = (size * 0.42f).sp)
        }
    }
}

@Composable
fun Portrait(
    emoji: String,
    avatar: String?,
    accent: Int,
    modifier: Modifier = Modifier,
    corner: Int = 22,
    emojiSize: Int = 44
) {
    val colors = accentOf(accent)
    val shape = RoundedCornerShape(corner.dp)
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .then(
                if (corner > 0) Modifier.border(1.dp, Ink.Glass.copy(alpha = 0.22f), shape)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!avatar.isNullOrBlank() && File(avatar).exists()) {
            AsyncImage(
                model = File(avatar),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            if (emojiSize >= 72) {
                Box(
                    Modifier
                        .size((emojiSize * 2.0f).dp)
                        .background(
                            Brush.radialGradient(
                                listOf(Ink.Gold.copy(alpha = 0.26f), Color.Transparent)
                            )
                        )
                )
                Box(
                    Modifier
                        .size((emojiSize * 1.65f).dp)
                        .border(1.dp, Color(0x24FFFFFF), CircleShape)
                )
                Box(
                    Modifier
                        .size((emojiSize * 1.18f).dp)
                        .border(1.dp, Color(0x18FFFFFF), CircleShape)
                )
            }
            Text(emoji, fontSize = emojiSize.sp)
        }
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val press = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) Ink.Gold else Ink.Surface.copy(alpha = 0.65f),
        animationSpec = tween(Motion.FAST, easing = Motion.Enter),
        label = "pill-bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) Ink.Gold else Ink.Line,
        animationSpec = tween(Motion.FAST, easing = Motion.Enter),
        label = "pill-border"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Ink.OnGold else Ink.TextDim,
        animationSpec = tween(Motion.FAST, easing = Motion.Enter),
        label = "pill-fg"
    )
    Box(
        modifier
            .pressScale(press, pressedScale = 0.95f)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 7.5.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg
            )
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Ink.radiusButton.dp)
    Box(
        modifier
            .heightIn(min = 50.dp)
            .fillMaxWidth()
            .pressScale(press, pressedScale = 0.97f)
            .clip(shape)
            .background(if (enabled) Ink.Gold else Ink.SurfaceMax)
            .then(
                if (enabled) Modifier.background(
                    Brush.verticalGradient(
                        0f to Ink.GoldBright.copy(alpha = 0.28f),
                        0.55f to Color.Transparent,
                        1f to Ink.GoldDeep.copy(alpha = 0.16f)
                    )
                ) else Modifier
            )
            .clickable(
                enabled = enabled,
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Ink.OnGold else Ink.TextFaint,
                letterSpacing = 0.8.sp
            )
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Ink.radiusButton.dp)
    Box(
        modifier
            .heightIn(min = 50.dp)
            .fillMaxWidth()
            .pressScale(press, pressedScale = 0.97f)
            .clip(shape)
            .background(Ink.Surface.copy(alpha = 0.72f))
            .border(1.dp, Ink.Line, shape)
            .clickable(
                interactionSource = press,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Ink.Text,
                letterSpacing = 0.8.sp
            )
        )
    }
}

@Composable
fun JingField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = false,
    minHeight: Int = 52,
    keyboardType: KeyboardType = KeyboardType.Text,
    hint: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) Ink.Gold.copy(alpha = 0.68f) else Ink.LineSoft,
        animationSpec = tween(Motion.FAST),
        label = "field-border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (focused) Ink.SurfaceMax.copy(alpha = 0.65f) else Ink.SurfaceHi,
        animationSpec = tween(Motion.FAST),
        label = "field-bg"
    )
    val shape = RoundedCornerShape(Ink.radiusField.dp)

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(label, color = if (focused) Ink.Gold else Ink.TextFaint)
            if (hint != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    hint,
                    style = TextStyle(fontSize = 10.sp, color = Ink.TextFaint, fontFamily = Body),
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(bgColor)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.TextFaint))
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                textStyle = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, lineHeight = 21.sp),
                cursorBrush = SolidColor(Ink.Gold),
                singleLine = singleLine,
                minLines = if (singleLine) 1 else (minHeight / 22).coerceAtLeast(1),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

@Composable
fun StateBars(state: CharState, modifier: Modifier = Modifier, showScene: Boolean = true) {
    Column(modifier) {
        StatRow("心情", "m", state.m, Ink.Gold)
        Spacer(Modifier.height(11.dp))
        StatRow("依赖度", "d", state.d, Color(0xFFB58C68))
        Spacer(Modifier.height(11.dp))
        StatRow("开发度", "de", state.de, Color(0xFFA282A8))
        Spacer(Modifier.height(11.dp))
        StatRow("羞耻度", "shame", state.shame, Color(0xFF88A0BD))
        if (showScene && state.scene.isNotBlank()) {
            Spacer(Modifier.height(13.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Ink.SurfaceHi.copy(alpha = 0.7f))
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(
                    "◈ ${state.scene}",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim)
                )
            }
        }
    }
}

@Composable
private fun StatRow(name: String, code: String, value: Int, tint: Color) {
    val fraction by animateFloatAsState(
        targetValue = (value / 100f).coerceIn(0f, 1f),
        animationSpec = tween(Motion.SLOW, easing = Motion.Enter),
        label = "stat-$code"
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            code,
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, letterSpacing = 0.5.sp),
            modifier = Modifier.width(42.dp)
        )
        Text(
            name,
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim, fontWeight = FontWeight.Medium),
            modifier = Modifier.width(52.dp)
        )
        Box(
            Modifier
                .weight(1f)
                .height(5.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Ink.SurfaceMax)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(tint.copy(alpha = 0.72f), tint)
                        )
                    )
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            value.toString(),
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.width(28.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun DeltaText(value: Int, suffix: String = "") {
    val color = when {
        value > 0 -> Ink.Sage
        value < 0 -> Ink.Rose
        else -> Ink.TextFaint
    }
    val sign = if (value > 0) "+$value" else value.toString()
    if (value == 0) {
        Text(
            sign + suffix,
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = color, fontWeight = FontWeight.Medium)
        )
    } else {
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.14f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(
                sign + suffix,
                style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = color, fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

/**
 * 气泡形状。
 *
 * 「境」：自己右下收窄、对方左上收窄，像一张被翻起的纸角。
 * 其余风格（Material / iMessage / 玻璃）四角同圆——它们的语汇里气泡是胶囊，不是纸片。
 */
fun bubbleShape(isUser: Boolean): RoundedCornerShape {
    val r = Ink.radiusBubble
    if (!Ink.bubbleTail) return RoundedCornerShape(r.dp)
    return if (isUser) RoundedCornerShape(r.dp, r.dp, (r / 3).dp, r.dp)
    else RoundedCornerShape((r / 4).dp, r.dp, r.dp, r.dp)
}

@Composable
fun EmptyState(title: String, desc: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 52.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Ink.Surface)
                .border(1.dp, Ink.Line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("◌", style = TextStyle(fontSize = 28.sp, color = Ink.Gold.copy(alpha = 0.8f)))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
        Spacer(Modifier.height(6.dp))
        Text(
            desc,
            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint, lineHeight = 19.sp),
            textAlign = TextAlign.Center
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            val press = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .pressScale(press, pressedScale = 0.95f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Ink.Gold.copy(alpha = 0.12f))
                    .border(1.dp, Ink.Gold.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = press,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = onAction
                    )
                    .padding(horizontal = 20.dp, vertical = 9.dp)
            ) {
                Text(
                    action,
                    style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold, fontWeight = FontWeight.Medium)
                )
            }
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            val press = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(38.dp)
                    .pressScale(press, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .background(Ink.Surface.copy(alpha = 0.85f))
                    .border(1.dp, Ink.Line, CircleShape)
                    .clickable(
                        interactionSource = press,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = onBack
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("‹", style = TextStyle(fontSize = 23.sp, color = Ink.Text, fontFamily = Display))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = TextStyle(
                    fontFamily = Display,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink.Text
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(
                    subtitle,
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun HLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
}
