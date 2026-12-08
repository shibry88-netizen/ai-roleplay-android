package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.ThemeScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 五种风格的观感对照。
 *
 * 光有配色不够——真正让人一眼认出「这是 Miuix / 这是 iMessage」的是形状：
 * 圆角多大、气泡带不带角、按钮是不是胶囊。所以这里把同一页聊天在四种新风格下
 * 各截一张，和「境」放在一起看，圆角与气泡的差异应当肉眼可辨。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class ThemeShot {

    @get:Rule
    val rule = createComposeRule()

    private fun palette(key: String) = Palettes.first { it.key == key }

    /** 一份固定的聊天样本，五种风格共用，差异只会来自主题本身。 */
    private fun chatContent(p: com.airoleplay.app.ui.theme.Palette): @androidx.compose.runtime.Composable () -> Unit = {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val chatId = vm.startChat("c_livia", "莉薇娅")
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
                        text = "「……那就站我右手边。」她侧过身，把舵轮让出半个身位，「别说话。」",
                        speakerId = "c_livia", speakerName = "莉薇娅", ts = 4
                    )
                )
            )
        )
        JingTheme { ChatScreen(vm, chatId, {}, {}) }
    }

    private fun shoot(key: String, file: String) {
        val p = palette(key)
        Ink.apply(p)
        rule.setContent(chatContent(p))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(file)
    }

    @Test
    fun miuixStyle() = shoot("miuix_light", "build/shots/24-theme-miuix.png")

    @Test
    fun materialStyle() = shoot("material_light", "build/shots/24-theme-material.png")

    @Test
    fun imessageStyle() = shoot("imessage_light", "build/shots/24-theme-imessage.png")

    @Test
    fun glassStyle() = shoot("glass_dark", "build/shots/24-theme-glass.png")

    /** 设置页在 Miuix 下：验证新入口列表在大圆角、无边框的形状语汇里不散架。 */
    @Test
    fun settingsInMiuix() {
        Ink.apply(palette("miuix_light"))
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        vm.saveConfig(vm.store.config.value.copy(key = "", base = "https://example.invalid/v1"))
        rule.setContent { JingTheme { SettingsScreen(vm) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/24-settings-miuix.png")
    }

    /** 主题页本身：五个风格卡 + 展开当前风格的配色。 */
    @Test
    fun themeScreenShowsFiveStyles() {
        Ink.apply(palette("mojin"))
        rule.setContent { JingTheme { ThemeScreen(onBack = {}) } }
        rule.waitForIdle()

        // LazyColumn 只渲染可见项，后面的风格要滚过去才在语义树里
        val list = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst()
        listOf("境", "Miuix", "Material", "iMessage", "液态玻璃").forEach {
            list.performScrollToNode(androidx.compose.ui.test.hasText(it))
            rule.waitForIdle()
            rule.onNodeWithText(it).assertExists()
        }
        assertEquals("五个风格族", 5, Palettes.map { it.style }.distinct().size)
        assertTrue("配色数量不能少于原来的 8 套", Palettes.size >= 8)

        // 展开玻璃风格，让截图里能看到二级配色
        rule.onNodeWithText("液态玻璃").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("玻璃 · 夜玻").assertExists()
        // 截图回到顶部：五张风格卡同屏才看得出差别
        list.performScrollToNode(androidx.compose.ui.test.hasText("境"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/24-theme-screen.png")
    }
}
