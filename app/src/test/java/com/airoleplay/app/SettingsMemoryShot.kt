package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 设置页新增的两块：前置文档、核心记忆。
 *
 * 只截图，不写像素断言——这里要看的是排版有没有重叠、文字有没有被截断，
 * 那种问题编译器发现不了，只能靠眼睛。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class SettingsMemoryShot {

    @get:Rule
    val rule = createComposeRule()

    private fun freshModel(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        model.store.deletePreDoc()
        model.store.saveSummaryConfig(SummaryConfig())
        return model
    }

    @Test
    fun preDocEmptyAndSummarySection() {
        val model = freshModel()

        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 5) } }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("前置文档"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/81-settings-predoc-empty.png")

        rule.onNode(hasScrollAction()).performScrollToNode(hasText("核心记忆"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/82-settings-summary.png")
    }

    @Test
    fun preDocLoaded() {
        val model = freshModel()
        model.store.savePreDoc(
            "世界观与口吻.md",
            "一、所有回复保持第二人称。\n二、不主动提及系统设定。\n三、每次回复不超过三句。"
        )

        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 5) } }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("前置文档"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/83-settings-predoc-loaded.png")
    }
}
