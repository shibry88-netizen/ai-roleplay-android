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
 * 三件事必须钉死：
 * 1. 主页是入口列表（我的形象 / API 设置），不再把表单平铺出来；
 * 2. 两个子页能进能回，API 设置里确实装着对话模型、生成和生图接口；
 * 3. 「关于」里的版本号读构建产物，不再写死 3.9.0。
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

        rule.onNodeWithText("我的形象").assertExists()
        rule.onNodeWithText("API 设置").assertExists()
        rule.onNodeWithText("外观").assertExists()

        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("版本"))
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
        rule.onNodeWithText("API 设置").assertExists()
        rule.onNodeWithText("她怎么称呼你").assertDoesNotExist()
    }

    @Test
    fun apiPageHoldsChatImageAndGeneration() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model) } }
        rule.waitForIdle()

        rule.onNodeWithText("API 设置").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("对话模型").assertExists()
        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("生成"))
        rule.waitForIdle()
        rule.onNodeWithText("温度").assertExists()
        list.performScrollToNode(hasText("接口与模型"))
        rule.waitForIdle()
        rule.onNodeWithText("出图方式").assertExists()
        // 前置文档不在这一页
        rule.onAllNodesWithText("前置文档").assertCountEquals(0)
    }
}
