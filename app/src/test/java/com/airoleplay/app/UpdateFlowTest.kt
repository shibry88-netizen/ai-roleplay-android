package com.airoleplay.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.Announcement
import com.airoleplay.app.net.UpdateInfo
import com.airoleplay.app.ui.JingApp
import com.airoleplay.app.ui.screens.UpdateDialog
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 启动弹窗的时序。
 *
 * 用户看到的是「更新提示闪一下就没」：更新先回来、公告后回来，
 * 更新弹窗被公告顶掉。两条用例钉住修复后的行为：
 * 1. 更新弹窗自己必须稳，不会一出现就关；
 * 2. 公告优先时更新不能丢，关掉公告还得能看到更新。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class UpdateFlowTest {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return AppViewModel(app, quiet = true)
    }

    /** ViewModel 里的状态是 private set，测试直接改 backing state。 */
    private fun setState(model: AppViewModel, name: String, value: Any?) {
        val field = AppViewModel::class.java.getDeclaredField("$name\$delegate")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (field.get(model) as MutableState<Any?>).value = value
    }

    @Test
    fun updateDialogStaysUntilUserActs() {
        val model = vm()
        rule.setContent {
            JingTheme { UpdateDialog(model, UpdateInfo(version = "9.9.9", notes = "这次修了返回手势")) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("有新版本").assertExists()

        // 给足时间：如果会自己消失，多半在一两帧内就没了
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithText("有新版本").assertExists()
        rule.onNodeWithText("稍后").assertExists()
        rule.onNodeWithText("立即更新").assertExists()
    }

    @Test
    fun announceFirstThenUpdateStillThere() {
        val model = vm()
        setState(model, "update", UpdateInfo(version = "9.9.9", notes = "更新说明"))
        setState(
            model, "announcements",
            listOf(Announcement(id = 1, title = "维护公告", body = "今晚十点维护"))
        )

        rule.setContent { JingTheme { JingApp(model) } }
        rule.waitForIdle()

        // 公告在前，更新不该抢
        rule.onNodeWithText("今晚十点维护").assertExists()
        rule.onAllNodesWithText("有新版本").assertCountEquals(0)

        // 关掉公告，更新还在，不会跟着一起没
        rule.onNodeWithText("知道了").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("有新版本").assertExists()
    }

    @Test
    fun hideUpdateDoesNotRememberLater() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("jing_update", Context.MODE_PRIVATE).edit().clear().commit()

        val model = vm()
        setState(model, "update", UpdateInfo(version = "9.9.9", notes = "更新说明"))

        model.hideUpdate()
        // 只是这次收起，不写 dismissed；下次启动仍会提示
        assertNull(model.update)
        assertEquals(
            "",
            app.getSharedPreferences("jing_update", Context.MODE_PRIVATE)
                .getString("dismissed", "").orEmpty()
        )
    }
}
