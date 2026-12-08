package com.airoleplay.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Ink

/**
 * 全应用的动效常量。
 *
 * 「境」的调性是安静、慢半拍，所以曲线统一走「快起慢收」（ease-out 强），
 * 时长比 Material 默认长约 20%：快了像工具，慢了才像场景在呼吸。
 */
object Motion {
    /** 收起、退场。短，但不能断。 */
    const val FAST = 170

    /** 常规位移 / 淡入。 */
    const val BASE = 260

    /** 大块版面变化（折叠、页面），收尾要留得住。 */
    const val SLOW = 380

    val Enter = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val Exit = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
}

/**
 * 统一的弹窗壳。
 *
 * Compose 的 Dialog 默认是「窗口一显示就整块出现」，没有展开过程；十几个弹窗各写一遍
 * 进出场既啰嗦又容易不一致。这里把「遮罩渐暗 + 卡片从 0.94 弹到 1 + 轻微上浮」收在一处，
 * 视觉上接近 Material 的 Container Transform——源头是同一块屏幕，只是没有跨页面共享元素。
 *
 * 关闭时先播完退场再真正销毁：调用方的 onDismiss 会被延后到动画结束，
 * 否则 Dialog 一移除，退场那一帧根本看不到。
 */
@Composable
fun JingDialog(
    onDismiss: () -> Unit,
    scrim: Color = Color.Black.copy(alpha = 0.72f),
    horizontalPadding: Dp = 18.dp,
    verticalPadding: Dp = 60.dp,
    dismissOnTapOutside: Boolean = true,
    content: @Composable (close: () -> Unit) -> Unit
) {
    var closing by remember { mutableStateOf(false) }
    val currentDismiss by rememberUpdatedState(onDismiss)

    // 用 Animatable 而不是 animateFloatAsState：后者首次组合直接把目标值当初始值，
    // 1f 就是 1f，根本没有「从 0 展开」这一帧，弹窗会硬邦邦地跳出来。
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        )
    }

    LaunchedEffect(closing) {
        if (closing) {
            progress.animateTo(0f, tween(Motion.FAST, easing = Motion.Exit))
            currentDismiss()
        }
    }

    val close: () -> Unit = { if (!closing) closing = true }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        val p = progress.value
        Box(
            Modifier
                .fillMaxSize()
                .background(scrim.copy(alpha = scrim.alpha * p))
                .then(
                    if (dismissOnTapOutside) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = close
                    ) else Modifier
                )
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.graphicsLayer {
                    alpha = p
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * 26.dp.toPx()
                }
            ) {
                content(close)
            }
        }
    }
}

/**
 * 可折叠区块。设置页里那些「一看就懂、但占半屏」的说明全部收在这里。
 *
 * 高度用 expandVertically / shrinkVertically 做，不用 animateContentSize：
 * 后者在内容里有输入框时会跟着键盘抖动，前者只认展开/收起两个端点，稳。
 */
@Composable
fun ExpandableSection(
    title: String,
    subtitle: String? = null,
    defaultOpen: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var open by rememberSaveable(title) { mutableStateOf(defaultOpen) }
    val chevron by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "chevron"
    )

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(14.dp))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.let {
                it()
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text)
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint),
                        maxLines = if (open) 2 else 1
                    )
                }
            }
            trailing?.let {
                it()
                Spacer(Modifier.width(8.dp))
            }
            ChevronArrow(rotation = chevron)
        }

        AnimatedVisibility(
            visible = open,
            enter = expandVertically(tween(Motion.SLOW, easing = Motion.Enter)) +
                fadeIn(tween(Motion.BASE, delayMillis = 40)),
            exit = shrinkVertically(tween(Motion.BASE, easing = Motion.Exit)) +
                fadeOut(tween(Motion.FAST))
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                content = content
            )
        }
    }
}

/** 折叠箭头。旋转比换图标更像「翻过来」，也不会在切换时闪一下。 */
@Composable
private fun ChevronArrow(rotation: Float) {
    Canvas(
        Modifier
            .size(14.dp)
            .graphicsLayer { rotationZ = rotation }
    ) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.2f, h * 0.38f)
            lineTo(w * 0.5f, h * 0.66f)
            lineTo(w * 0.8f, h * 0.38f)
        }
        drawPath(
            path,
            color = Ink.Gold,
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * 按压回弹。卡片、按钮、列表项按下时缩一点，松手弹回去。
 *
 * 用 spring 的低阻尼而不是 tween：手指按住不动时，弹簧会先过冲再稳下来，
 * 像真的按到了实体。tween 只会线性缩到目标值，按起来是「软」的。
 */
@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.975f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "press-scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 列表项依次入场。
 *
 * 不用 AnimatedVisibility：它在「还没显示」时高度是 0，第一帧到第二帧会突然撑开，
 * 排在后面的卡片会跳一下。这里改成 alpha + 位移，位置一直占着，只是先透明。
 *
 * 只在前 9 项上错开（再多用户也数不过来，只会觉得卡）。状态存 rememberSaveable，
 * LazyColumn 回收后滚回来不会重播。
 */
@Composable
fun StaggerIn(
    index: Int,
    stepMillis: Int = 45,
    content: @Composable () -> Unit
) {
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (index in 1..8) kotlinx.coroutines.delay((index * stepMillis).toLong())
        shown = true
    }
    val p by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (shown) Motion.SLOW else 0, easing = Motion.Enter),
        label = "stagger"
    )
    Box(
        Modifier.graphicsLayer {
            alpha = p
            translationY = (1f - p) * 18.dp.toPx()
        }
    ) {
        content()
    }
}

/** 一像素分隔线的展开 / 收起，配合 ExpandableSection 里的分组用。 */
@Composable
fun MotionDivider(visible: Boolean = true) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Ink.LineSoft)
        )
    }
}
