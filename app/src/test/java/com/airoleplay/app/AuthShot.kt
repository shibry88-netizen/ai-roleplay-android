package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.AuthScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 3.2.0 账号页：登录 / 注册两个标签，注册第一步是发确认信。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class AuthShot {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/$name")
    }

    @Test
    fun loginTab() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) { AuthScreen(vm = vm, onBack = {}, onDone = {}) }
            }
        }
        shot("30-auth-login.png")
    }

    @Test
    fun registerTab() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) { AuthScreen(vm = vm, onBack = {}, onDone = {}) }
            }
        }
        rule.onNodeWithText("注册").performClick()
        shot("30b-auth-register.png")
    }
}
