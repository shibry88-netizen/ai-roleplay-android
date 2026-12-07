package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 出图设置页新增的「云端 / 本地」二选一。
 *
 * 只截图不写像素断言：要看的是切到本地后地址、步数、测试按钮有没有被挤出去，
 * 以及切回云端时原来的字段是不是原样还在。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class SettingsLocalShot {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        val c = Character(
            id = "c_shot_local",
            name = "九条雪乃",
            tagline = "财阀千金 · 表面高傲",
            desc = "财阀独女，嘴上不饶人，其实很容易害羞",
            appearance = "黑色长发，灰蓝色眼睛，身形纤细",
            scenario = "雪夜，车站前的长椅"
        )
        vm.store.upsertCharacter(c)
        vm.startChat(c.id, c.name)
        return vm
    }

    @Test
    fun cloudThenLocalBackend() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 1) } }
        rule.waitForIdle()

        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("出图方式"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/86-image-cloud.png")

        rule.onNodeWithText("本地 LocalDream").performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/87-image-local.png")

        // 切回云端：原来的模型名、画幅、精细度必须还在，不能因为分支渲染丢掉
        rule.onNodeWithText("云端接口").performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/88-image-cloud-again.png")
    }

    /**
     * 翻译开关展开后的排版。
     *
     * 关的时候只有一行；打开后多出「复用对话模型」与三个输入框，最容易把
     * 下面的内容挤出去或让输入框重叠，所以两种状态都留一张。
     */
    @Test
    fun translateSection() {
        val model = vm()
        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 1) } }
        rule.waitForIdle()

        rule.onNodeWithText("本地 LocalDream").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasText("出图前用 AI 翻译成英文"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/89-image-translate-off.png")

        rule.onNodeWithText("出图前用 AI 翻译成英文").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasText("复用对话模型"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/90-image-translate-on.png")

        // 关掉复用：三个输入框全部展开，最容易挤爆的一屏
        rule.onNodeWithText("复用对话模型").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst()
            .performScrollToNode(hasText("翻译密钥"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/91-image-translate-custom.png")
    }
}
