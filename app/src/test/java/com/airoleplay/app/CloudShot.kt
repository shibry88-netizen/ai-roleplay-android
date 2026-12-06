package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.screens.AuthScreen
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.screens.ThemeScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 3.1.0 新增页面的截图：登录、云端、模板、主题。
 * 只为看排版，不校验交互。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class CloudShot {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun auth() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app)
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    AuthScreen(vm = vm, onBack = {}, onDone = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/30-auth.png")
    }

    @Test
    fun settingsCloud() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app)
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    SettingsScreen(vm = vm, initialTab = 2)
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/31-settings-cloud.png")
    }

    @Test
    fun templates() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app)
        val demo = listOf(
            TemplateItem(1, "引航员莉薇娅", "夜航船上的旧识，话少，手稳", "剧情", 128, "", "白露", 0),
            TemplateItem(2, "旧书店的沈夜", "下雨天会把书搬到窗边晒", "日常", 64, "", "白露", 0),
            TemplateItem(3, "机械师艾伦", "满手机油，笑起来有酒窝", "科幻", 41, "", "白露", 0)
        )
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    TemplatesScreen(vm = vm, onOpenCharacter = {}, preview = demo)
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/32-templates.png")
    }

    @Test
    fun themes() {
        Ink.apply(app, Palettes[4])
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    ThemeScreen(onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/33-theme-light.png")
        Ink.apply(app, Palettes[0])
    }

    @Test
    fun lightHome() {
        // 浅色主题下首页是否还读得清
        Ink.apply(app, Palettes[4])
        val vm = AppViewModel(app)
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    com.airoleplay.app.ui.screens.HomeScreen(
                        vm = vm,
                        onOpenCharacter = {}, onOpenGroup = {}, onOpenChat = {},
                        onOpenWorlds = {}, onOpenSettings = {}, onNewCharacter = {}, onNewGroup = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/34-home-light.png")
        Ink.apply(app, Palettes[0])
    }
}
