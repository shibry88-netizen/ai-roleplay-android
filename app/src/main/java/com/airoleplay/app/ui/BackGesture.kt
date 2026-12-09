package com.airoleplay.app.ui

import android.os.Build
import android.os.SystemClock
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 手势停住多久算「系统把事件流丢在半路」。
 *
 * 手指贴着屏幕不动时系统本来就不发进度事件，所以这个值不能太短——
 * 太短会把「按住想一想」误判成卡死。450ms 是个折中：按住超过半秒不动的人很少，
 * 而误判的代价只是画面弹回原位，手指再动还会继续跟手。
 */
internal const val BACK_STALL_MS = 450L

/** 看门狗的检查间隔。只需要比 [BACK_STALL_MS] 细一个量级。 */
internal const val BACK_WATCHDOG_TICK_MS = 110L

/**
 * 手势进度的收尾规则。
 *
 * 抽成不依赖组合的普通类，是为了能单测「任何路径都不许停在半途」——
 * 卡住从来不是动画慢，而是某条路径忘了把进度收回去。
 */
internal class BackSwipeState {
    val progress = mutableFloatStateOf(0f)

    /** 是否有一次手势正在收事件。看门狗与兜底回弹都靠它判断该不该动进度。 */
    var active by mutableStateOf(false)
        private set

    private var lastEventAt = 0L

    fun begin() {
        active = true
        lastEventAt = 0L
    }

    /**
     * 收到一个进度事件。
     *
     * [live] 为 false（Android 13 及以下）时拿不到连续进度，只给一个起手位：
     * 96ms 的滑出才有出发点，否则页面是「原地消失」，比没有动画更突兀。
     */
    fun onProgress(value: Float, live: Boolean, now: Long) {
        lastEventAt = now
        progress.floatValue = when {
            live -> value.coerceIn(0f, 1f)
            progress.floatValue == 0f -> 0.14f
            else -> progress.floatValue
        }
    }

    fun end() {
        active = false
    }

    /**
     * 系统是不是把这次手势丢在半路了：有手势在收事件、进度还停在半途，
     * 却已经 [BACK_STALL_MS] 没有任何新事件——既不完成也不取消。
     */
    fun stalled(now: Long): Boolean =
        active && progress.floatValue > 0f && lastEventAt != 0L && now - lastEventAt >= BACK_STALL_MS
}

/**
 * 系统返回手势的跟手层。
 *
 * Android 14 起系统会把手指从屏幕边缘往里的拖动进度（0..1）逐帧喂过来，
 * 这里把它落到「当前页右移 + 缩圆角 + 背后露出上一页」上；松手完成就 pop，
 * 中途放弃就弹回原位。Android 13 及以下拿不到连续进度，只当作普通返回键用，
 * 页面仍然能滑，只是没有跟手预览。
 *
 * 只包一层、不接管页面内部的分支：聊天页要不要先停生成、设置子页要不要先回主页，
 * 都由调用方在 onBack 里决定，避免这里再长出一套返回规则。
 *
 * ## 为什么进度用 FloatState 而不是一路传 Float
 *
 * 手势每帧都会变一次进度。只要在 composable 的参数里传 Float，整棵子树每帧重组
 * 一次、`graphicsLayer{}` 的 lambda 每帧重建一次，聊天页那种长列表就会掉帧——
 * 用户说的「卡卡的」多半是这里。现在进度是 [FloatState]，只有
 * [androidx.compose.ui.graphics.graphicsLayer] 的绘制回调读它：读到的变化只让
 * 这一个渲染节点重新提交属性，不重组、不重新测量。
 *
 * 松手后的滑出与回弹同理：用 `animate` 手工写 float，而不是 `Animatable.snapTo`。
 * 后者每帧都要抢互斥锁、排一次协程调度，手指快的时候事件会排队，画面就一顿一顿。
 *
 * ## 为什么要有看门狗
 *
 * 「停在半途」有三条来路，全部要堵住：
 *
 * 1. **系统把事件流丢在半路**。部分定制系统（MIUI / HyperOS 上出现过）在手指抬起后
 *    既不调 `onBackCancelled` 也不调 `onBackInvoked`，事件流就这么挂着，进度永远停在
 *    最后一个值——用户看到的就是「滑到一半卡住，底下那层纸还在」。看门狗发现
 *    [BACK_STALL_MS] 没有新事件，就把画面收回去；**不杀事件流**，手指若还在动会重新跟手，
 *    松手照样能返回。
 * 2. **手势被取消**（`setIsEnabled(false)`、或系统开始下一次手势时取消上一次实例）。
 *    这条路径抛 [CancellationException]，交给下面的兜底回弹。
 * 3. **onBack 自己抛异常**。页面已经滑出屏幕却没出栈，会像黑屏，直接把进度清零。
 *
 * 兜底只有一处：[LaunchedEffect] 盯着 [BackSwipeState.active]——只要没有手势在收事件，
 * 进度就不该停在半途。这样不管哪条路径漏了收尾，都会被拉回原位。
 */
@Composable
fun PredictiveBackLayer(
    enabled: Boolean,
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val state = remember { BackSwipeState() }
    // Android 13 只在手指抬起时给一个 1.0；照着它画会让页面闪一下再退。
    val live = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    PredictiveBackHandler(enabled = enabled) { events ->
        state.begin()
        try {
            coroutineScope {
                // 看门狗：只收画面，不动事件流。取消事件流会让这次手势彻底失效，
                // 手指明明还在屏幕上，松手却不返回——比卡住更糟。
                val watchdog = launch {
                    while (isActive) {
                        delay(BACK_WATCHDOG_TICK_MS)
                        if (state.stalled(SystemClock.uptimeMillis())) {
                            animate(
                                initialValue = state.progress.floatValue,
                                targetValue = 0f,
                                animationSpec = tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
                            ) { v, _ -> state.progress.floatValue = v }
                        }
                    }
                }
                events.collect { event: BackEventCompat ->
                    state.onProgress(event.progress, live, SystemClock.uptimeMillis())
                }
                watchdog.cancel()
            }
            // 松手完成：先让页面顺着惯性整块滑出屏幕，再真的出栈。
            // 少了这一步，换页那一帧会把已经移开一半的旧页拉回原位再淡出，
            // 看起来是一次闪回；滑到 1.9 时页面已经全在屏幕外，撤掉不会有痕迹。
            animate(
                initialValue = state.progress.floatValue,
                targetValue = 1.9f,
                animationSpec = tween(96, easing = LinearOutSlowInEasing)
            ) { v, _ -> state.progress.floatValue = v }
            onBack()
            state.progress.floatValue = 0f
        } catch (cancel: CancellationException) {
            // 手势被取消：这里什么都不做，交给下面的兜底回弹。
            // 在已取消的协程里再 launch 是白费劲，LaunchedEffect 那条路不依赖这个协程。
            throw cancel
        } catch (t: Throwable) {
            // onBack 抛异常时页面已经滑出屏幕，不清零就像黑屏。
            state.progress.floatValue = 0f
            throw t
        } finally {
            state.end()
        }
    }

    // 兜底回弹：只要没有手势在收事件，进度就不该停在半途。
    // 用 active 当 key，天然带「代数」——新手势一开始就把上一次的回弹掐掉，
    // 不会把刚开始的手势拽回原位。
    LaunchedEffect(state.active) {
        if (!state.active && state.progress.floatValue > 0f) {
            animate(
                initialValue = state.progress.floatValue,
                targetValue = 0f,
                animationSpec = tween(240, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
            ) { v, _ -> state.progress.floatValue = v }
        }
    }

    BackSwipeFrame(state.progress, title, content)
}

/**
 * 手势跟手的纯绘制层。抽出来是为了能在测试里直接喂一个 0.45 的进度截图，
 * 不用真的在 Robolectric 里伪造一串触摸事件。
 */
@Composable
fun BackSwipeFrame(
    progress: Float,
    title: String,
    content: @Composable () -> Unit
) {
    // 静态截图用：值不会变，但仍然走同一条绘制路径，截出来的就是真实效果
    val fixed = remember(progress) { mutableFloatStateOf(progress) }
    BackSwipeFrame(fixed, title, content)
}

@Composable
private fun BackSwipeFrame(
    progress: FloatState,
    title: String,
    content: @Composable () -> Unit
) {
    // 只在「开始拖 / 松手回到 0」这两个时刻各重组一次。
    // 直接写 progress.value > 0.004f 会让整页每帧重组，等于白做优化。
    val dragging by remember { derivedStateOf { progress.floatValue > 0.004f } }
    val corner = remember { RoundedCornerShape(30.dp) }
    val edgeShade = remember { 22.dp }

    Box(Modifier.fillMaxSize()) {
        if (dragging) {
            BackPeekPage(title, progress)
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.floatValue
                    if (p > 0.002f) {
                        // 跟手走 52%：系统给的 progress 到 1 时手指大约只在屏幕里
                        // 走了三分之一，映射到一半屏宽，底下那张纸才露得出标题。
                        translationX = size.width * 0.52f * p
                        shape = corner
                        clip = true
                    }
                }
                // 左边缘一条渐隐暗边，代替真实 elevation 阴影。
                // 全屏图层第一次开 14dp 阴影要现场栅格化一次，那一帧就是「手感一顿」的源头。
                .drawWithContent {
                    drawContent()
                    val p = progress.floatValue
                    if (p > 0.002f) {
                        val w = edgeShade.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.16f * p), Color.Transparent),
                                startX = 0f,
                                endX = w
                            ),
                            topLeft = Offset.Zero,
                            size = Size(w, size.height)
                        )
                    }
                }
        ) {
            content()
            // 压暗层常驻，靠绘制阶段的 alpha 变化；加进来又拿掉会多两次组合。
            // 放在页面内部，暗色才跟着页面一起被裁剪——盖在整屏上会把底下露出的
            // 上一页也压暗，那层纸就白露了。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.12f * progress.floatValue }
                    .background(Color.Black)
            )
        }
    }
}

/**
 * 手势底下露出的「上一页」。
 *
 * 不渲染真实页面：上一页可能正在跑网络请求或持有输入框焦点，手势过程中重建一次
 * 既慢又会打断它。这里只画纸面、标题和几条骨架，手指下的观感足够。
 */
@Composable
private fun BackPeekPage(title: String, progress: FloatState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.Bg)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Ink.Surface)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                title,
                style = TextStyle(fontFamily = Display, fontSize = 26.sp, color = Ink.Text),
                maxLines = 1
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "松手返回",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
            )
            Spacer(Modifier.height(22.dp))
            // 骨架条：告诉眼睛「后面还有一页」，但不假装是具体内容。
            // 呼吸感用 scaleX 在绘制阶段做，不碰 fillMaxWidth——
            // 否则每帧都要把四条重新测量一遍，正是上一版卡顿的一部分。
            repeat(4) { i ->
                Box(
                    Modifier
                        .fillMaxWidth(0.78f - i * 0.11f)
                        .height(9.dp)
                        .graphicsLayer {
                            scaleX = 0.9f + 0.1f * progress.floatValue
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(5.dp))
                        .background(Ink.Line.copy(alpha = 0.55f))
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
