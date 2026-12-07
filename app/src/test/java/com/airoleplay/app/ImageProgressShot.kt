package com.airoleplay.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.ui.screens.DevelopingRow
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 显影行的两种状态。
 *
 * 只截图不写像素断言：要看的是进度条、步数、百分比在窄屏上有没有挤在一起，
 * 以及没有进度事件时能不能退回原来的呼吸圆点。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class ImageProgressShot {

    @get:Rule
    val rule = createComposeRule()

    private val who = Character(id = "c1", name = "朱玉莹", emoji = "🌸")

    @Test
    fun sampling() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxWidth().background(Ink.Bg).padding(14.dp)) {
                    DevelopingRow(who, null, hint = "", step = 7, total = 20)
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/92-image-progress.png")
    }

    @Test
    fun loadingModel() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxWidth().background(Ink.Bg).padding(14.dp)) {
                    DevelopingRow(who, null, hint = "正在加载 Qwen-Image 2.1…", step = 0, total = 0)
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/93-image-loading.png")
    }
}
