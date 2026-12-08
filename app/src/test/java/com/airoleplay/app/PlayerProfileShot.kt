package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 设置页「我的形象」区块的版式回归，填满内容时四个字段都应完整可见。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class PlayerProfileShot {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun filledProfile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        model.saveProfile(
            PlayerProfile(
                name = "阿澈",
                appearance = "黑发，细框眼镜，常穿深色卫衣",
                persona = "慢热，说话简短，不太会拒绝别人",
                note = "刚下夜班，别让我主动道歉"
            )
        )

        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/71-player-profile.png")
    }
}
