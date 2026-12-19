package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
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

    /**
     * 状态卡上的自定义数值行。
     *
     * 内置四项是固定的四个，自定义数值必须另起一行；这一行只在角色卡定义了
     * 自定义数值、且状态卡里有对应快照时才出现。
     */
    @Test
    fun stateCardShowsCustomStats() {
        val model = vm()
        val chatId = model.startChat("c_livia", "莉薇娅")
        val chat = model.store.chat(chatId)!!
        val char = model.store.character("c_livia")!!
        model.store.upsertCharacter(
            char.copy(
                stats = listOf(
                    com.airoleplay.app.data.StatDef(key = "trust", name = "信任", start = 20, pace = 4),
                    com.airoleplay.app.data.StatDef(key = "alert", name = "警戒", start = 10, pace = 2)
                )
            )
        )
        val withCard = chat.copy(
            messages = chat.messages + ChatMessage(
                id = newId(), role = "ai",
                text = "*她把那杯水推到你面前。*\n「喝吧。」",
                speakerId = "c_livia", speakerName = "莉薇娅",
                card = StateCard(
                    61, 27, 13, 45, dm = 3, dd = 3, dde = 1, dshame = -1,
                    reason = "你露出了疲惫，她选择留下", scene = "星港 · 观星台",
                    vars = mapOf("trust" to 26, "alert" to 8),
                    dvars = mapOf("trust" to 6, "alert" to -2)
                ),
                ts = System.currentTimeMillis()
            )
        )
        model.store.upsertChat(withCard)
        rule.setContent {
            JingTheme {
                com.airoleplay.app.ui.screens.ChatScreen(model, chatId, {}, {})
            }
        }
        rule.waitForIdle()
        // 自定义数值的名字与数值都要在
        rule.onAllNodesWithText("信任").assertCountEquals(1)
        rule.onAllNodesWithText("警戒").assertCountEquals(1)
        rule.onRoot().captureRoboImage("build/shots/03-chat-custom-stats.png")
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

    /** 多角色状态卡：双人 / 群聊 / 玩法里每个在场角色各一张，人数越多卡越多。 */
    @Test
    fun groupStateCardsPerMember() {
        val model = vm()
        val chatId = model.startChat("g_nightboat", "夜航船")
        val chat = model.store.chat(chatId)!!
        val cards = listOf(
            StateCard(
                65, 27, 13, 45, dm = 3, dd = 1, dde = 0, dshame = -1,
                reason = "你递来干毛巾", thought = "雨真大。", ownerId = "c_livia", ownerName = "莉薇娅"
            ),
            StateCard(
                42, 18, 9, 38, dm = -2, dd = 0, dde = 0, dshame = 1,
                reason = "被打断了话", thought = "水快开了。", ownerId = "c_shenye", ownerName = "沈夜"
            ),
            StateCard(
                55, 15, 8, 40, reason = "本轮未开口", scene = "夜航船 · 客舱",
                ownerId = "c_alan", ownerName = "阿岚"
            )
        )
        val withMore = chat.copy(
            messages = chat.messages + listOf(
                ChatMessage(id = newId(), role = "user", text = "外面雨太大了，先躲一会儿。", ts = System.currentTimeMillis()),
                ChatMessage(
                    id = newId(), role = "ai",
                    text = "*把外套递过来*「先进来。」",
                    speakerId = "c_livia", speakerName = "莉薇娅",
                    ts = System.currentTimeMillis()
                ),
                ChatMessage(
                    id = newId(), role = "ai",
                    text = "「热水在炉子上。」",
                    speakerId = "c_shenye", speakerName = "沈夜",
                    card = cards[1], cards = cards,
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
        rule.onAllNodesWithText("莉薇娅 · 状态变化").assertCountEquals(1)
        rule.onAllNodesWithText("沈夜 · 状态变化").assertCountEquals(1)
        rule.onAllNodesWithText("阿岚 · 状态变化").assertCountEquals(1)
        rule.onRoot().captureRoboImage("build/shots/63-group-state-cards.png")
    }
}
