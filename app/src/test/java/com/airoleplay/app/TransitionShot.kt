package com.airoleplay.app

import android.app.Application
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.airoleplay.app.ui.JingApp
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 记录路由切换的中途帧，确认模糊+淡出叠加时不会黑屏或错位。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xhdpi")
class TransitionShot {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun midTransitionFrame() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        rule.mainClock.autoAdvance = false

        rule.setContent {
            JingTheme {
                val vm = remember { AppViewModel(app, quiet = true) }
                JingApp(vm = vm)
            }
        }

        // 先让首页稳定下来
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()

        rule.onAllNodes(hasText("世界") and hasClickAction()).onFirst().performClick()

        // 过渡总时长 420ms，取 140ms 附近：旧页半透明+开始糊，新页刚从模糊里浮出
        rule.mainClock.advanceTimeBy(140)
        rule.onRoot().captureRoboImage("build/shots/16-transition-mid.png")

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/17-transition-end.png")
    }
}
