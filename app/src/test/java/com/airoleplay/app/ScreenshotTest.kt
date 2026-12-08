package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.newId
import com.airoleplay.app.ui.screens.HomeScreen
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
class ScreenshotTest {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return AppViewModel(app, quiet = true)
    }

    @Test
    fun home() {
        val model = vm()
        rule.setContent {
            JingTheme {
                HomeScreen(model, {}, {}, {}, {}, {}, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/01-home.png")
    }

    @Test
    fun chat() {
        val model = vm()
        val chatId = model.startChat("c_livia", "莉薇娅")
        val chat = model.store.chat(chatId)!!
        val withMore = chat.copy(
            messages = chat.messages + listOf(
                ChatMessage(id = newId(), role = "user", text = "今天有点累，能不能陪我说说话？", ts = System.currentTimeMillis()),
                ChatMessage(
                    id = newId(), role = "ai",
                    text = "*她把风衣的领口拢紧，往旁边挪了半个位置。*\n「坐吧。反正航线还要等四十分钟。」\n她没有看你，只是把控制台的灯调暗了一格。",
                    speakerId = "c_livia", speakerName = "莉薇娅",
                    card = StateCard(61, 27, 13, 45, dm = 3, dd = 3, dde = 1, dshame = -1, reason = "你露出了疲惫，她选择留下", scene = "星港 · 观星台"),
                    ts = System.currentTimeMillis()
                )
            )
        )
        model.store.upsertChat(withMore)
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.ChatScreen(model, chatId, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/02-chat.png")
    }

    @Test
    fun characterDetail() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.CharacterScreen(model, "c_livia", {}, {}, {}, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/03-character.png")
    }

    @Test
    fun characterEdit() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.CharacterEditScreen(model, "c_livia", null, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/04-edit.png")
    }

    @Test
    fun settings() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.SettingsScreen(model)
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/05-settings.png")
    }

    @Test
    fun worlds() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.WorldsScreen(model, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/06-worlds.png")
    }

    @Test
    fun chats() {
        val model = vm()
        val id = model.startChat("c_shenye", "沈夜")
        model.store.chat(id)?.let { c ->
            model.store.upsertChat(
                c.copy(
                    messages = c.messages + ChatMessage(
                        id = newId(), role = "user",
                        text = "外面雨好大，我能在这里待一会儿吗？", ts = System.currentTimeMillis()
                    )
                )
            )
        }
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.ChatsScreen(model, {}, { _, _ -> })
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/07-chats.png")
    }

    @Test
    fun group() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.GroupScreen(model, "g_nightboat", {}, {}, {}, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/08-group.png")
    }

    @Test
    fun worldEdit() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.WorldEditScreen(model, "w_fogport", {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/09-worldedit.png")
    }

    @Test
    fun memory() {
        val model = vm()
        val chatId = model.startChat("c_livia", "莉薇娅")
        model.store.addMemory(
            com.airoleplay.app.data.MemoryNode(
                id = newId(), ownerId = "c_livia", chatId = chatId,
                text = "第 1 次交谈：你说「今天有点累」；她回应「坐下。别站着说话。」。（[m]64 [d]27 [de]13 [shame]45）",
                ts = System.currentTimeMillis()
            )
        )
        model.store.addMemory(
            com.airoleplay.app.data.MemoryNode(
                id = newId(), ownerId = "c_livia", chatId = chatId,
                text = "第 2 次交谈：你说「你脸上的疤是怎么来的」；她回应「航线事故。别问了。」。（[m]58 [d]25 [de]13 [shame]52）",
                ts = System.currentTimeMillis() - 60000
            )
        )
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.MemoryScreen(model, "c_livia", "莉薇娅", {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/10-memory.png")
    }

    @Test
    fun editLower() {
        val model = vm()
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.CharacterEditScreen(model, "c_livia", null, {}, {})
            }
        }
        repeat(4) {
            rule.onRoot().performTouchInput { swipeUp() }
            rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage("build/shots/11-edit-lower.png")
    }
}
