package com.airoleplay.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.airoleplay.app.data.CharState
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import java.io.File

val Accents: List<List<Color>> = listOf(
    listOf(Color(0xFF232A3A), Color(0xFF6F86A8)),
    listOf(Color(0xFF2A2118), Color(0xFF8A6B3C)),
    listOf(Color(0xFF1B2721), Color(0xFF63856F)),
    listOf(Color(0xFF2A1F1B), Color(0xFF96685A)),
    listOf(Color(0xFF261E2C), Color(0xFF876F94))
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
                    0.42f to Ink.Bg,
                    1f to Ink.Bg
                )
            )
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Ink.Gold.copy(alpha = Ink.glow), Color(0x00000000)),
                        center = Offset(0f, 0f),
                        radius = 900f
                    )
                )
        )
        // 玻璃风格靠「底色里有东西」才透得出来。两团低饱和光斑压在底层，
        // 半透明的卡片与气泡才会有厚度；其余风格不画，保持原来的纯净渐变。
        if (Ink.style == com.airoleplay.app.ui.theme.UiStyle.Glass) {
            Canvas(Modifier.fillMaxSize()) {
                val r1 = size.width * 1.15f
                val c1 = Offset(size.width * 0.12f, size.height * 0.08f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Ink.Gold.copy(alpha = 0.34f), Color(0x00000000)),
                        center = c1, radius = r1
                    ),
                    radius = r1, center = c1
                )
                val r2 = size.width * 0.95f
                val c2 = Offset(size.width * 0.96f, size.height * 0.82f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Ink.Rose.copy(alpha = 0.22f), Color(0x00000000)),
                        center = c2, radius = r2
                    ),
                    radius = r2, center = c2
                )
            }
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
    // corner < 0 表示「跟主题走」：显式传值的调用点（首页大卡、角色头像位）保持原样
    val shape = RoundedCornerShape((if (corner >= 0) corner else Ink.radiusCard).dp)
    // 能点的卡片按下时缩一点。纯展示的卡片没有 clickable，press 永远是 false，不会动
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val base = modifier
        .pressScale(press)
        .clip(shape)
        .background(color)
        .border(1.dp, borderColor, shape)
        .let {
            when {
                // 有长按才用 combinedClickable：普通点击的 ripple 与语义不变，长按方只是多一个手势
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

@Composable
fun Label(text: String, color: Color = Ink.TextFaint, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = TextStyle(
            fontFamily = Body,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Medium,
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
            Text(title, style = TextStyle(fontFamily = Display, fontSize = 19.sp, color = Ink.Text))
            if (caption != null) {
                Spacer(Modifier.height(2.dp))
                Text(caption, style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint))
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
            .background(Brush.linearGradient(colors)),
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
    Box(
        modifier
            .clip(RoundedCornerShape(corner.dp))
            .background(Brush.linearGradient(colors)),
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
                        .size((emojiSize * 1.9f).dp)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0x33D7B57C), Color(0x00D7B57C))
                            )
                        )
                )
                Box(
                    Modifier
                        .size((emojiSize * 1.6f).dp)
                        .border(1.dp, Color(0x1FFFFFFF), CircleShape)
                )
                Box(
                    Modifier
                        .size((emojiSize * 1.15f).dp)
                        .border(1.dp, Color(0x14FFFFFF), CircleShape)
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
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold else Color.Transparent)
            .border(1.dp, if (selected) Ink.Gold else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Ink.OnGold else Ink.TextDim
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
    Box(
        modifier
            .heightIn(min = 50.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ink.radiusButton.dp))
            .background(if (enabled) Ink.Gold else Ink.SurfaceMax)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Ink.OnGold else Ink.TextFaint,
                letterSpacing = 1.sp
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
    Box(
        modifier
            .heightIn(min = 50.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ink.radiusButton.dp))
            .border(1.dp, Ink.Line, RoundedCornerShape(Ink.radiusButton.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, letterSpacing = 1.sp)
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
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(label)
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
                .clip(RoundedCornerShape(Ink.radiusField.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(Ink.radiusField.dp))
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
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun StateBars(state: CharState, modifier: Modifier = Modifier, showScene: Boolean = true) {
    Column(modifier) {
        StatRow("心情", "m", state.m, Ink.Gold)
        Spacer(Modifier.height(10.dp))
        StatRow("依赖度", "d", state.d, Color(0xFFB08B6A))
        Spacer(Modifier.height(10.dp))
        StatRow("开发度", "de", state.de, Color(0xFF9A7E9E))
        Spacer(Modifier.height(10.dp))
        StatRow("羞耻度", "shame", state.shame, Color(0xFF8C9EB5))
        if (showScene && state.scene.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "◈ ${state.scene}",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
            )
        }
    }
}

@Composable
private fun StatRow(name: String, code: String, value: Int, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            code,
            style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, letterSpacing = 0.5.sp),
            modifier = Modifier.width(42.dp)
        )
        Text(
            name,
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
            modifier = Modifier.width(52.dp)
        )
        Box(
            Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Ink.SurfaceMax)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(value / 100f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(tint)
            )
        }
        Text(
            value.toString(),
            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text, fontWeight = FontWeight.Medium),
            modifier = Modifier.width(30.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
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
    Text(sign + suffix, style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = color, fontWeight = FontWeight.Medium))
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
        Modifier.fillMaxWidth().padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("◌", style = TextStyle(fontSize = 30.sp, color = Ink.TextFaint))
        Spacer(Modifier.height(14.dp))
        Text(title, style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.TextDim))
        Spacer(Modifier.height(6.dp))
        Text(desc, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(action, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Gold))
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
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .border(1.dp, Ink.Line, CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Text("‹", style = TextStyle(fontSize = 24.sp, color = Ink.Text, fontFamily = Display))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.Text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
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
