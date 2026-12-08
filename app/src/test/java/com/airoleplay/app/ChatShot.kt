package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 聊天页的生图入口：输入栏左侧的按钮。只验证「看得见、点得着」，
 * 真出图要联网，交给 ImageClientTest 用 MockWebServer 覆盖。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class ChatShot {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun imageButtonInComposer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val chatId = vm.startChat("c_livia", "莉薇娅")
        // 塞两条普通对话，让排版有内容，同时确认图片气泡不会抢占普通气泡
        val store = vm.store
        val chat = store.chat(chatId)!!
        store.upsertChat(
            chat.copy(
                messages = listOf(
                    ChatMessage(id = "t1", role = "user", text = "今晚还走那条航线吗？", ts = 1),
                    ChatMessage(
                        id = "t2", role = "ai",
                        text = "她把风衣下摆拢了一下，没回头。\n\n「照旧。你要是怕，就别跟。」",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 2
                    ),
                    ChatMessage(id = "t3", role = "user", text = "我不怕。我只是想看看你开船的样子。", ts = 3),
                    ChatMessage(
                        id = "t4", role = "ai",
                        text = "「……那就站我右手边。」她侧过身，把舵轮让出半个身位，「别说话。」\n\n引擎低低地震起来，舷窗外是整片没有灯的夜。",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 4
                    ),
                    ChatMessage(id = "t5", role = "user", text = "你左手那道疤，是那次迫降留下的？", ts = 5),
                    ChatMessage(
                        id = "t6", role = "ai",
                        text = "她顿了一下，指尖在舵轮上敲了两下。\n\n「问得挺准。」",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 6
                    )
                )
            )
        )
        rule.setContent {
            JingTheme { ChatScreen(vm, chatId, {}, {}) }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/20-chat-composer.png")
    }
}
