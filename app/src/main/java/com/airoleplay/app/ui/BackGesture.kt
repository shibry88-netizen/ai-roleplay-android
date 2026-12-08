package com.airoleplay.app.ui

import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
 */
@Composable
fun PredictiveBackLayer(
    enabled: Boolean,
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var gesturing by remember { mutableStateOf(false) }
    // Android 13 只会在手指抬起时给一个 1.0；照着它画会让页面闪一下再退。
    val live = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    PredictiveBackHandler(enabled = enabled) { events ->
        gesturing = true
        try {
            events.collect { event: BackEventCompat ->
                if (live) progress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            onBack()
            // 退场转场大约 420ms，等它跑完再把位移收回 0，
            // 否则旧页会先弹回屏幕中间再淡出，看着像闪回。
            scope.launch {
                delay(420)
                if (!gesturing) progress.snapTo(0f)
            }
        } catch (cancel: CancellationException) {
            scope.launch {
                progress.animateTo(0f, tween(240, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
            }
            throw cancel
        } finally {
            gesturing = false
        }
    }

    BackSwipeFrame(progress.value, title, content)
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
    Box(Modifier.fillMaxSize()) {
        if (progress > 0.002f) {
            BackPeekPage(title, progress)
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (progress > 0.002f) {
                        // 跟手走 52%：系统给的 progress 到 1 时手指大约只在屏幕里
                        // 走了三分之一，映射到一半屏宽，底下那张纸才露得出标题。
                        translationX = size.width * 0.52f * progress
                        shape = RoundedCornerShape(30.dp * progress)
                        clip = true
                        shadowElevation = 14.dp.toPx() * progress
                        ambientShadowColor = Color.Black
                        spotShadowColor = Color.Black
                    }
                }
        ) {
            content()
            if (progress > 0.002f) {
                // 手指压住的那一页要暗一点，层次才分得开
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.12f * progress))
                )
            }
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
private fun BackPeekPage(title: String, progress: Float) {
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
            // 宽度随手指推进一点点收窄，静止的假页也有呼吸感。
            repeat(4) { i ->
                Box(
                    Modifier
                        .fillMaxWidth((0.78f - i * 0.11f) * (0.9f + 0.1f * progress))
                        .height(9.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Ink.Line.copy(alpha = 0.55f))
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
