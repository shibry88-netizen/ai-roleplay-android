package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.CharacterEditScreen
import com.airoleplay.app.ui.screens.SettingsScreen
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
}
