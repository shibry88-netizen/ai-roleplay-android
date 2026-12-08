package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 设置页改版后的导航与版本号。
 *
 * 五件事必须钉死：
 * 1. 主页是入口列表，表单不平铺；
 * 2. 每个子页只装自己的东西，不再出现「一页翻三屏」；
 * 3. 记忆、出图从「API 设置」里拆出来后，旧页不能再残留；
 * 4. 关于收进折叠块，版本号仍读构建产物；
 * 5. 进出子页后回到主页，不会卡在中间态。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class SettingsNavTest {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        // 不填密钥，避免进设置时自动拉模型打到真实网络。
        // 刻意不碰 store.data：全量跑时前面测试留下的 ViewModel 还挂着自动同步的收集器，
        // 这里一改数据就会把它们全部唤醒，主线程一直有任务，Espresso 等不到 idle。
        model.saveConfig(model.store.config.value.copy(key = "", base = "https://example.invalid/v1"))
        return model
    }

    @Test
    fun mainPageIsEntryListWithRealVersion() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        rule.onNodeWithText("对话与生成").assertExists()
        rule.onNodeWithText("我的形象").assertExists()
        rule.onNodeWithText("记忆与上下文").assertExists()
        rule.onNodeWithText("出图与画面").assertExists()
        rule.onNodeWithText("外观").assertExists()
        rule.onNodeWithText("备份与迁移").assertExists()

        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("关于与诊断"))
        rule.waitForIdle()
        rule.onNodeWithText("关于与诊断").performClick()
        rule.waitForIdle()
        list.performScrollToNode(hasText("版本"))
        rule.waitForIdle()
        rule.onNodeWithText("境 ${BuildConfig.VERSION_NAME} · 原生 Kotlin").assertExists()
        rule.onAllNodesWithText("境 3.9.0 · 原生 Kotlin").assertCountEquals(0)
    }

    @Test
    fun profileHasItsOwnPageAndBack() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        // 主页不该再平铺形象表单
        rule.onAllNodesWithText("她怎么称呼你").assertCountEquals(0)

        rule.onNodeWithText("我的形象").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("她怎么称呼你").assertExists()
        rule.onNodeWithText("前置文档").assertDoesNotExist()

        rule.onNodeWithText("‹ 返回").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("对话与生成").assertExists()
        rule.onNodeWithText("她怎么称呼你").assertDoesNotExist()
    }

    @Test
    fun chatPageHoldsChatAndGenerationOnly() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        rule.onNodeWithText("对话与生成").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("对话模型").assertExists()
        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("生成"))
        rule.waitForIdle()
        rule.onNodeWithText("温度").assertExists()
        // 出图整块已经搬到独立子页
        rule.onAllNodesWithText("接口与模型").assertCountEquals(0)
        rule.onAllNodesWithText("出图方式").assertCountEquals(0)
    }

    @Test
    fun memoryPageHoldsPreDocAndSummary() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        rule.onNodeWithText("记忆与上下文").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("前置文档").assertExists()
        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("核心记忆"))
        rule.waitForIdle()
        rule.onNodeWithText("启用核心记忆").assertExists()
        list.performScrollToNode(hasText("状态引擎"))
        rule.waitForIdle()
        rule.onNodeWithText("状态是怎么算的").assertExists()
        // 对话模型不在这页
        rule.onAllNodesWithText("API Key").assertCountEquals(0)
    }

    @Test
    fun imagePageHoldsImageInterface() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        rule.onNodeWithText("出图与画面").performClick()
        rule.waitForIdle()

        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("接口与模型"))
        rule.waitForIdle()
        rule.onNodeWithText("出图方式").assertExists()
        list.performScrollToNode(hasText("提示词怎么拼"))
        rule.waitForIdle()
        rule.onNodeWithText("六步拼装顺序").assertExists()
        // 前置文档不在这页
        rule.onAllNodesWithText("前置文档").assertCountEquals(0)
    }
}
