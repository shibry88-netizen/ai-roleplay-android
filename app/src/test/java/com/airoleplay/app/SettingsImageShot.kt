package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 出图页的两处改动：提示词步骤多了「这一幕 / 构图」，
 * 以及当前角色没填外貌时的那条提醒。
 *
 * 只截图不写像素断言——要看的是这一块有没有被挤出去、文字有没有被截断。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class SettingsImageShot {

    @get:Rule
    val rule = createComposeRule()

    private fun modelWithoutAppearance(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val c = Character(
            id = "c_shot_no_look",
            name = "九条雪乃",
            tagline = "财阀千金 · 表面高傲",
            desc = "财阀独女，嘴上不饶人，其实很容易害羞",
            appearance = "",
            scenario = "雪夜，车站前的长椅"
        )
        vm.store.upsertCharacter(c)
        vm.startChat(c.id, c.name)
        return vm
    }

    @Test
    fun imageTabPromptsAndMissingAppearanceHint() {
        val model = modelWithoutAppearance()

        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 6) } }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("提示词怎么拼"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/85-settings-image-hint.png")
    }
}
