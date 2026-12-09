package com.airoleplay.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.domain.Trend
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 状态趋势：把每条回复自带的状态卡按时间串起来。
 *
 * 只读本地已有数据，不发请求 —— 打开就立刻有图，也不花一分钱 token。
 * 默认只显示最近 20 轮：几十轮压在一张 300dp 宽的图上，变化会被压成一条直线。
 */
@Composable
fun TrendDialog(
    messages: List<ChatMessage>,
    stats: List<StatDef>,
    onClose: () -> Unit
) {
    var window by remember { mutableIntStateOf(Trend.WINDOW_RECENT) }
    val all = remember(messages, stats, window) { Trend.series(messages, stats, window) }
    // 默认开内置四项；自定义数值默认关，避免一进来就是七条线
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selected = remember(all, picked) {
        val valid = picked.filter { key -> all.any { it.key == key } }.toSet()
        if (valid.isEmpty()) all.filter { !it.custom }.map { it.key }.take(4).toSet() else valid
    }

    JingDialog(onDismiss = onClose) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("状态趋势", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.weight(1f))
                Text(
                    "关闭",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { close() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "数据来自每轮回复后的状态卡，只存在这台手机上。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
            )

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WindowChip("最近 20 轮", window == Trend.WINDOW_RECENT) { window = Trend.WINDOW_RECENT }
                WindowChip("最近 50 轮", window == Trend.WINDOW_MID) { window = Trend.WINDOW_MID }
                WindowChip("全部", window == Trend.WINDOW_ALL) { window = Trend.WINDOW_ALL }
            }

            Spacer(Modifier.height(14.dp))
            if (all.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Ink.Surface)
                        .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "还没有状态数据\n和她聊两轮，这里就会出现第一条曲线",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextFaint, lineHeight = 18.sp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else {
                TrendChart(
                    series = all.filter { it.key in selected },
                    turns = all.firstOrNull()?.turns.orEmpty()
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    all.forEach { s ->
                        val on = s.key in selected
                        LegendRow(
                            series = s,
                            color = seriesColor(s),
                            selected = on,
                            onClick = {
                                val next = if (on) selected - s.key else selected + s.key
                                // 至少留一条：全关掉图就空了，用户会以为坏了
                                if (next.isNotEmpty()) picked = next
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun WindowChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Ink.Gold.copy(alpha = 0.14f) else Ink.Surface)
            .border(1.dp, if (active) Ink.Gold.copy(alpha = 0.45f) else Ink.LineSoft, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 10.5.sp,
                color = if (active) Ink.Gold else Ink.TextDim
            )
        )
    }
}

@Composable
private fun TrendChart(
    series: List<Trend.Series>,
    turns: List<Int>
) {
    val grid = Ink.LineSoft
    // 颜色在组合期算好：Canvas 的绘制 lambda 不是 @Composable，不能在里面读主题
    val colors = series.associate { it.key to seriesColor(it) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(156.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        val w = size.width
        val h = size.height
        // 三条横线：0 / 50 / 100。不写刻度字，图例里有当前值
        listOf(0f, 0.5f, 1f).forEach { f ->
            val y = h * f
            drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        if (turns.size < 2) {
            // 只有一个点：画成一个圆点，别画一条不存在的线
            series.forEach { s ->
                val v = s.points.firstOrNull { it != null } ?: return@forEach
                drawCircle(color = colors[s.key] ?: grid, radius = 4.dp.toPx(), center = Offset(w / 2f, h * (1f - Trend.norm(s, v))))
            }
            return@Canvas
        }
        val step = w / (turns.size - 1).toFloat()
        series.forEach { s ->
            val path = Path()
            var started = false
            s.points.forEachIndexed { i, v ->
                if (v == null) {
                    started = false
                    return@forEachIndexed
                }
                val x = step * i
                val y = h * (1f - Trend.norm(s, v))
                if (!started) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                color = colors[s.key] ?: grid,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // 末端点：一眼看出「现在在哪」
            val lastIndex = s.points.indexOfLast { it != null }
            if (lastIndex >= 0) {
                val v = s.points[lastIndex] ?: return@forEach
                drawCircle(
                    color = colors[s.key] ?: grid,
                    radius = 3.dp.toPx(),
                    center = Offset(step * lastIndex, h * (1f - Trend.norm(s, v)))
                )
            }
        }
    }
}

@Composable
private fun LegendRow(series: Trend.Series, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (selected) 9.dp else 7.dp)
                .clip(CircleShape)
                .background(if (selected) color else Ink.Line)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            series.name,
            style = TextStyle(
                fontFamily = Body, fontSize = 12.sp,
                color = if (selected) Ink.Text else Ink.TextFaint
            )
        )
        Spacer(Modifier.weight(1f))
        Text(
            series.current?.let { it.toInt().toString() } ?: "—",
            style = TextStyle(
                fontFamily = Body, fontSize = 12.sp,
                color = if (selected) Ink.Text else Ink.TextFaint
            )
        )
        Spacer(Modifier.width(8.dp))
        val d = series.change
        Text(
            Trend.deltaText(d),
            style = TextStyle(
                fontFamily = Body, fontSize = 10.5.sp,
                color = when {
                    !selected -> Ink.TextFaint
                    d == null || d == 0f -> Ink.TextFaint
                    d > 0 -> Ink.Gold
                    else -> Ink.Blue
                }
            )
        )
    }
}

/** 内置四项沿用角色卡/状态条的配色，自定义数值按顺序循环。 */
@Composable
internal fun seriesColor(s: Trend.Series): Color = when (s.key) {
    "m" -> Ink.Gold
    "d" -> Color(0xFFB08B6A)
    "de" -> Color(0xFF9A7E9E)
    "shame" -> Color(0xFF8C9EB5)
    else -> {
        val list = listOf(Ink.Gold, Ink.Sage, Ink.Blue, Ink.Rose)
        val idx = (s.key.hashCode() and 0x7fffffff) % list.size
        list[idx]
    }
}
