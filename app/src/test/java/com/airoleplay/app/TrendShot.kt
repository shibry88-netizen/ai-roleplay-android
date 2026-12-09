package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.screens.TrendDialog
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 3.26.0 的界面留档：趋势面板（有数据 / 空态）与聊天页新增的入口。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class TrendShot {

    @get:Rule
    val rule = createComposeRule()

    @Before
    fun theme() {
        Ink.apply(Palettes.first { it.key == "mojin" })
    }

    private val alert = StatDef(key = "alert", name = "警戒", min = 0, max = 50, start = 10)
    private val trust = StatDef(key = "trust", name = "信任", min = 0, max = 100, start = 20)

    private fun messages(): List<ChatMessage> {
        val out = ArrayList<ChatMessage>()
        val mood = listOf(38, 44, 40, 52, 58, 55, 63, 70, 67, 74, 80, 76)
        val desire = listOf(20, 22, 25, 24, 31, 36, 34, 42, 48, 47, 55, 60)
        val shame = listOf(55, 50, 52, 45, 40, 38, 33, 30, 28, 22, 18, 15)
        mood.forEachIndexed { i, m ->
            out += ChatMessage(id = "u$i", role = "user", text = "第 ${i + 1} 轮", ts = i * 10L)
            out += ChatMessage(
                id = "a$i", role = "ai", text = "……",
                card = StateCard(
                    m = m, d = 24 + i * 2, de = desire[i], shame = shame[i],
                    dm = 3, dd = 1, dde = 2, dshame = -2,
                    vars = mapOf("alert" to (40 - i * 2).coerceAtLeast(5), "trust" to (18 + i * 5))
                ),
                ts = i * 10L + 1
            )
        }
        return out
    }

    @Test
    fun trendWithData() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(16.dp)) {
                    TrendDialog(messages = messages(), stats = listOf(alert, trust), onClose = {})
                }
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("build/shots/72-trend.png")
    }

    @Test
    fun trendEmpty() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(16.dp)) {
                    TrendDialog(messages = emptyList(), stats = emptyList(), onClose = {})
                }
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("build/shots/73-trend-empty.png")
    }

    @Test
    fun chatWithAssistAndTrend() = captureChat("build/shots/74-chat-assist.png")

    /** 320dp 窄屏：顶栏四个胶囊会不会把标题挤没。 */
    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h640dp-xhdpi")
    fun chatNarrow() = captureChat("build/shots/75-chat-320.png")

    private fun captureChat(out: String) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val chat = vm.store.chat(chatId)!!
        vm.store.upsertChat(
            chat.copy(
                messages = listOf(
                    ChatMessage(id = "t1", role = "user", text = "今晚还走那条航线吗？", ts = 1),
                    ChatMessage(
                        id = "t2", role = "ai",
                        text = "她把风衣下摆拢了一下，没回头。\n\n「照旧。你要是怕，就别跟。」",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 2,
                        card = StateCard(m = 62, d = 35, de = 22, shame = 30, dm = 4, dd = 3, dde = 2, dshame = -1)
                    )
                )
            )
        )
        rule.setContent { JingTheme { ChatScreen(vm, chatId, {}, {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(out)
    }
}
