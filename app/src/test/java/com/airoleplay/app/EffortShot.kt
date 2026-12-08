package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xhdpi")
class EffortShot {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun reasoningModelShowsEffortPicker() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        vm.saveConfig(vm.store.config.value.copy(model = "gpt-5", reasoningEffort = "low"))

        // 生成参数在「API 设置」子页
        rule.setContent { JingTheme { SettingsScreen(vm, initialTab = 1) } }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("思考强度"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/14-effort-enabled.png")
    }

    @Test
    fun plainModelDisablesEffort() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        vm.saveConfig(vm.store.config.value.copy(model = "gpt-4o-mini", reasoningEffort = "auto"))

        // 生成参数在「API 设置」子页
        rule.setContent { JingTheme { SettingsScreen(vm, initialTab = 1) } }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("思考强度"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/15-effort-disabled.png")
    }
}
