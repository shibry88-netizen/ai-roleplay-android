package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.unit.dp
import com.airoleplay.app.ui.screens.CharacterEditScreen
import com.airoleplay.app.ui.screens.ImageModelCard
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class FeatureShot {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel =
        AppViewModel(ApplicationProvider.getApplicationContext<Application>())

    @Test
    fun characterAppearance() {
        val model = vm()
        rule.setContent {
            JingTheme { CharacterEditScreen(model, "c_livia", null, {}, {}) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("外貌特征").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/18-character-appearance.png")
    }

    @Test
    fun characterSupplement() {
        val model = vm()
        val origin = model.store.character("c_livia")!!
        model.store.upsertCharacter(
            origin.copy(supplement = "她其实怕水，别写她游泳。\n生气的时候会改用方言，句子变短。")
        )
        try {
            rule.setContent {
                JingTheme { CharacterEditScreen(model, "c_livia", null, {}, {}) }
            }
            rule.waitForIdle()
            // 滚到输入框里的正文，保证标题、提示和框体同屏
            rule.onNodeWithText("她其实怕水", substring = true).performScrollTo()
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("build/shots/53-character-supplement.png")
        } finally {
            // 别把测试内容留在内置角色里，后面的流程测试会读到它
            model.store.upsertCharacter(origin)
        }
    }

    @Test
    fun settingsImageTab() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()
        rule.onNodeWithText("生图模型").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("画面风格").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/19-settings-image.png")
    }

    @Test
    fun imageModelPicker() {
        val models = listOf(
            "gpt-image-1", "dall-e-3", "flux-1.1-pro", "sd3.5-large",
            "seedream-3.0", "kolors-2.0", "qwen-image", "cogview-4",
            "gpt-4o", "gpt-4o-mini", "claude-sonnet-4-5", "deepseek-chat",
            "gemini-2.5-pro", "glm-4-plus", "qwen-max", "llama-3.1-70b"
        )
        rule.setContent {
            JingTheme {
                Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(horizontal = 18.dp, vertical = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ImageModelCard(
                        models = models,
                        current = "gpt-image-1",
                        isImage = { looksLikeImageModel(it) },
                        onPick = {},
                        onReload = {},
                        onDismiss = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/21-image-picker.png")
    }
}
