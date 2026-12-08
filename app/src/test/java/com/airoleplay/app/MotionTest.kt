package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 折叠块的行为断言。
 *
 * 动效本身在 Robolectric 里截不出中间帧，但「收起时内容不在树上、点开后在」是可以断言的，
 * 而这正是折叠最容易写错的地方：条件渲染写反了，页面看着正常，点开却是空的。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class MotionTest {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        // 前面的用例可能往 SharedPreferences 里留了密钥与地址。带着它进设置页，
        // 页面会自动拉四份模型列表，请求挂住主线程，Espresso 就等不到 idle。
        model.saveConfig(model.store.config.value.copy(key = "", base = "https://example.invalid/v1"))
        model.saveImageConfig(model.store.imageConfig.value.copy(key = "", reuseChatApi = true))
        return model
    }

    @Test
    fun frontMatterIsCollapsedUntilTapped() {
        rule.setContent { JingTheme { SettingsScreen(vm(), initialTab = 5) } }
        rule.waitForIdle()

        // 收起时只有标题行，上传按钮不该在
        rule.onNodeWithText("设定与规则").assertExists()
        rule.onAllNodesWithText("选择文件").assertCountEquals(0)

        rule.onNodeWithText("设定与规则").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("选择文件").assertExists()

        // 再点一次收回去
        rule.onNodeWithText("设定与规则").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("选择文件").assertCountEquals(0)
    }

    @Test
    fun stateEngineExplanationIsCollapsed() {
        rule.setContent { JingTheme { SettingsScreen(vm(), initialTab = 5) } }
        rule.waitForIdle()

        // 它在首屏下面，得先滚进来再点：屏幕外的节点点不到
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("状态是怎么算的"))
        rule.waitForIdle()
        rule.onNodeWithText("状态是怎么算的").assertExists()
        rule.onAllNodesWithText("四项是本轮增量", substring = true).assertCountEquals(0)

        rule.onNodeWithText("状态是怎么算的").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("四项是本轮增量", substring = true).assertExists()
    }

    @Test
    fun promptStepsStayBehindTheirOwnFold() {
        rule.setContent { JingTheme { SettingsScreen(vm(), initialTab = 6) } }
        rule.waitForIdle()

        // 六步说明默认收起，二级的「上一次提示词」也不该顺带露出来
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("六步拼装顺序"))
        rule.waitForIdle()
        rule.onNodeWithText("六步拼装顺序").assertExists()
        rule.onAllNodesWithText("电影感 / 写实", substring = true).assertCountEquals(0)
        rule.onNodeWithText("上一次实际发出的提示词").assertExists()
    }

    @Test
    fun settingsEntriesAreStillReachable() {
        // 折叠不能顺手把入口藏了
        rule.setContent { JingTheme { SettingsScreen(vm()) } }
        rule.waitForIdle()
        val found = listOf("我的形象", "对话与生成", "外观").all { label ->
            rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("三个入口都应可见", found)
    }
}
