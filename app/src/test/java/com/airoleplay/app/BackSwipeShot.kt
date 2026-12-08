package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.ui.BackSwipeFrame
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 返回手势滑到一半时的样子。
 *
 * 系统的手势本身在 Robolectric 里喂不进去，但「跟手层画得对不对」是可以截的：
 * 当前页右移、左上右下收圆角、底下露出上一页的纸面与标题。这张图就是那条路径的验收。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class BackSwipeShot {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun halfwayBackSwipe() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val chat = vm.store.chat(chatId)!!
        vm.store.upsertChat(
            chat.copy(
                messages = listOf(
                    ChatMessage(id = "b1", role = "user", text = "今晚还走那条航线吗？", ts = 1),
                    ChatMessage(
                        id = "b2", role = "ai",
                        text = "她把风衣下摆拢了一下，没回头。\n\n「照旧。你要是怕，就别跟。」",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 2
                    )
                )
            )
        )

        rule.setContent {
            JingTheme {
                BackSwipeFrame(0.42f, "莉薇娅") {
                    ChatScreen(vm, chatId, onBack = {}, onMemory = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/25-back-swipe.png")
    }
}
