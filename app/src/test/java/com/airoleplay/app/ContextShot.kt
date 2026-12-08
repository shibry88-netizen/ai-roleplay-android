package com.airoleplay.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.domain.ContextMeter
import com.airoleplay.app.ui.screens.ContextDialog
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 预算面板：截图 + 关键文案在位。
 *
 * 数字是算出来的，「字」和「%」有没有排对、十来个分段会不会撑爆弹窗，
 * 只有画出来才知道。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class ContextShot {

    @get:Rule
    val rule = createComposeRule()

    private val system = buildString {
        appendLine("你正在参与一场沉浸式中文角色扮演。不得跳出角色。")
        appendLine("【角色描述】")
        appendLine("她住在海边，话不多，习惯在夜里出海。".repeat(6))
        appendLine("【角色设定】")
        appendLine("姓名：莉薇娅")
        appendLine("外貌：银发，左手有一道旧疤。".repeat(3))
        appendLine("性格：冷淡，但对熟人话多。".repeat(3))
        appendLine("【玩家设定】")
        appendLine("称呼：阿澈")
        appendLine("【当前状态值】")
        appendLine("[m] 心情 62 —— 还算平静")
        appendLine("[d] 依赖度 41 —— 有点在意")
        appendLine("【世界模板】")
        appendLine("《雾港》常年有雾的港口城市，船比车多。")
        appendLine("【核心记忆】")
        appendLine("你们认识三个月，她答应过带你去外海看鲸。".repeat(4))
        appendLine("【对话记忆】")
        appendLine("- 她答应过陪我去看海")
        appendLine("- 上周她第一次叫了我的名字")
        appendLine("【表演要求】")
        appendLine("1. 用动作代替抒情。")
        appendLine("【输出格式】")
        appendLine("第一行必须是状态块。")
    }

    @Test
    fun contextDialog() {
        val report = ContextMeter.measure(
            chatId = "c_livia",
            model = "gpt-4o",
            contextTokens = 128_000,
            system = system,
            history = (1..18).map {
                if (it % 2 == 0) {
                    "assistant" to "她把风衣下摆拢了一下，没回头。「照旧。」".repeat(3)
                } else {
                    "user" to "今晚还走那条航线吗？"
                }
            },
            historyDropped = 4,
            userText = "你左手那道疤，是那次迫降留下的？",
            noteText = "这几轮不要推进剧情，只写她的反应和一个动作。",
            memoryCount = 9,
            pinnedCount = 2,
            coreChars = 1_500,
            coreBudget = 25_600
        )

        rule.setContent {
            JingTheme { ContextDialog(report) {} }
        }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        rule.onNodeWithText("这一轮发了什么").assertIsDisplayed()
        rule.onNodeWithText("人设与设定").assertIsDisplayed()
        rule.onNodeWithText("历史对话").assertIsDisplayed()
        // 弹窗自带一个 window root，onRoot() 会命中两个；取有尺寸的那个
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/22-context-budget.png")
    }

    @Test
    fun contextDialogNearLimit() {
        val long = "她把风衣下摆拢了一下，没回头，舷窗外是整片没有灯的夜。".repeat(40)
        val report = ContextMeter.measure(
            chatId = "c_livia",
            model = "qwen-8k",
            contextTokens = 8192,
            system = system,
            history = (1..24).map { if (it % 2 == 0) "assistant" to long else "user" to "今晚还走那条航线吗？" },
            historyDropped = 12,
            userText = "你左手那道疤，是那次迫降留下的？",
            noteText = "这几轮不要推进剧情，只写她的反应和一个动作。",
            memoryCount = 12,
            pinnedCount = 4,
            coreChars = 1_600,
            coreBudget = 1_638
        )

        rule.setContent {
            JingTheme { ContextDialog(report) {} }
        }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        rule.onNodeWithText("接近上限", substring = true).assertExists()
        // 这行在可滚动区的末尾，树里有就行，不要求此刻在屏幕上
        rule.onNodeWithText("核心记忆已顶到本轮预算", substring = true).assertExists()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/23-context-budget-full.png")
    }
}
