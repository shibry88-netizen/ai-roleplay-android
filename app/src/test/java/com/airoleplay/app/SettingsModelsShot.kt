package com.airoleplay.app

import android.app.Application
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ModelOption
import com.airoleplay.app.ui.screens.SettingsScreen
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
class SettingsModelsShot {

    @get:Rule
    val rule = createComposeRule()

    private fun presetModels(model: AppViewModel, list: List<ModelOption>) {
        val f = AppViewModel::class.java.getDeclaredField("modelCache\$delegate")
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (f.get(model) as MutableState<List<ModelOption>>).value = list
    }

    private fun manyModels(): List<ModelOption> = buildList {
        add(ModelOption("claude-sonnet-4-5", "claude-sonnet-4-5", "200K", false))
        add(ModelOption("gpt-4o-mini", "gpt-4o-mini", "128K", false))
        add(ModelOption("deepseek-v3", "deepseek-v3", "64K", false))
        add(ModelOption("o3-mini", "o3-mini", "128K", true))
        for (i in 1..76) {
            add(ModelOption("vendor-provider/model-preview-$i", "x", if (i % 4 == 0) "32K" else "—", i % 9 == 0))
        }
    }

    @Test
    fun collapsedModelBar() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        presetModels(model, manyModels())

        // 对话模型现在在「API 设置」子页里
        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 1) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/11b-settings-models-collapsed.png")
    }

    @Test
    fun expandedModelList() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        presetModels(model, manyModels())

        // 对话模型现在在「API 设置」子页里
        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 1) } }
        rule.waitForIdle()

        // 模型库条现在被「我的形象」区块推到视口外，节点尚未组合；
        // performScrollTo 找不到未组合的节点，必须用 LazyList 的 performScrollToNode 先滚过去
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("展开全部"))
        rule.waitForIdle()
        rule.onNodeWithText("展开全部").performClick()
        rule.waitForIdle()

        // 顶部多了账号卡，模型区被推下去；先滚到列表区再断言，否则节点还没组合
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("claude-sonnet-4-5"))
        rule.waitForIdle()
        rule.onNodeWithText("claude-sonnet-4-5").assertExists()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/12-settings-models.png")

        // 滚到最后一个模型，确认末行圆角与 80 项下的虚拟化滚动
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("vendor-provider/model-preview-76"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/13-settings-models-end.png")

        // 选中即收起。收起后「展开全部」可能被滚出视口，先滚回去再断言。
        rule.onNodeWithText("vendor-provider/model-preview-76").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("展开全部"))
        rule.waitForIdle()
        rule.onNodeWithText("展开全部").assertExists()
    }
}
