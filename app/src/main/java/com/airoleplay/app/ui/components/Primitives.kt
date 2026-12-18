package com.airoleplay.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 统一分段控制器：替代散落的切换胶囊，视觉层级更清晰。
 */
@Composable
fun JingSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    dense: Boolean = false
) {
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val press = remember { MutableInteractionSource() }
            val bg by animateColorAsState(
                targetValue = if (selected) Ink.Gold else Color.Transparent,
                animationSpec = tween(Motion.FAST, easing = Motion.Enter),
                label = "seg-bg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) Ink.OnGold else Ink.TextDim,
                animationSpec = tween(Motion.FAST, easing = Motion.Enter),
                label = "seg-fg"
            )
            Box(
                (if (fillWidth) Modifier.weight(1f) else Modifier)
                    .pressScale(press, pressedScale = 0.95f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
                    .clickable(interactionSource = press, indication = null) { onSelect(idx) }
                    .padding(horizontal = if (dense) 8.dp else 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = if (dense) 11.5.sp else 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 统一搜索框：带聚焦金边与一键清空按钮。
 */
@Composable
fun JingSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(
        targetValue = if (focused) Ink.Gold.copy(alpha = 0.6f) else Ink.LineSoft,
        animationSpec = tween(Motion.FAST),
        label = "search-border"
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Ink.radiusField.dp))
            .background(Ink.Surface)
            .border(1.dp, border, RoundedCornerShape(Ink.radiusField.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⌕", style = TextStyle(fontSize = 15.sp, color = if (focused) Ink.Gold else Ink.TextFaint))
        Spacer(Modifier.width(9.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    placeholder,
                    style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.TextFaint)
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text),
                cursorBrush = SolidColor(Ink.Gold),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Ink.SurfaceMax)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Text("×", style = TextStyle(fontSize = 12.sp, color = Ink.TextDim))
            }
        }
    }
}

/**
 * 逻辑分组容器：带顶部小标题与统一圆角卡片，适合设置页、详情页与表单分组。
 */
@Composable
fun JingGroupCard(
    title: String? = null,
    caption: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Label(title, Ink.GoldDeep)
                if (!caption.isNullOrBlank()) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        caption,
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/**
 * 信息提示卡：左侧带细金条，适合功能说明与引导。
 */
@Composable
fun JingInfoBanner(
    title: String? = null,
    body: String,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier.fillMaxWidth(),
        color = Ink.Surface.copy(alpha = 0.78f),
        borderColor = Ink.LineSoft
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .width(3.dp)
                    .height(if (title != null) 34.dp else 22.dp)
                    .clip(CircleShape)
                    .background(Ink.Gold.copy(alpha = 0.75f))
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                if (!title.isNullOrBlank()) {
                    Label(title, Ink.Gold)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    body,
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 18.5.sp)
                )
            }
        }
    }
}

/**
 * 紧凑指标卡，用于记忆页、状态概览等顶栏统计带。
 */
@Composable
fun JingMetricTile(
    label: String,
    value: String,
    accent: Color = Ink.Gold,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            value,
            style = TextStyle(fontFamily = Display, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = accent),
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
