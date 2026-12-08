package com.airoleplay.app

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.PredictiveBackLayer
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 返回手势的三条底线。
 *
 * 1. 注册了返回层的页面，系统返回必须真的出栈，不是只播动画；
 * 2. 设置子页先回主页，不能一滑就把设置整个关掉；
 * 3. 根页面不注册回调，返回交给系统退出，避免「按了没反应」。
 *
 * 手势的跟手位移在 Robolectric 里截不出中间帧，这里只钉行为。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class BackGestureTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var dispatcher: OnBackPressedDispatcher

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        // 不填密钥，避免进设置页时自动拉模型打到真实网络。
        model.saveConfig(model.store.config.value.copy(key = "", base = "https://example.invalid/v1"))
        model.saveImageConfig(model.store.imageConfig.value.copy(key = "", reuseChatApi = true))
        return model
    }

    private fun back() {
        rule.runOnUiThread { dispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun backLayerPopsInsteadOfOnlyAnimating() {
        var depth by mutableStateOf(2)
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            JingTheme {
                PredictiveBackLayer(
                    enabled = depth > 1,
                    title = "第 ${depth - 1} 页",
                    onBack = { depth -= 1 }
                ) {
                    Text("第 $depth 页")
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("第 2 页").assertExists()

        back()
        rule.onNodeWithText("第 1 页").assertExists()

        // 只剩一页时不再注册回调，返回交给系统
        assertEquals(1, depth)
    }

    @Test
    fun settingsSubPageGoesHomeBeforeLeavingSettings() {
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            JingTheme { SettingsScreen(vm()) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("对话与生成").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("模型、密钥与生成参数").assertExists()

        back()
        // 回到设置主页，不是退出设置
        rule.onNodeWithText("记忆与上下文").assertExists()
        rule.onNodeWithText("模型、密钥与生成参数").assertDoesNotExist()
    }

    @Test
    fun rootPageLeavesBackToSystem() {
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            JingTheme {
                PredictiveBackLayer(enabled = false, title = "境", onBack = {}) {
                    Text("首页")
                }
            }
        }
        rule.waitForIdle()
        // 根页面不挂回调，系统才会把返回当成「退出 App」；
        // 挂一个空回调会让返回完全没反应。
        assertFalse(dispatcher.hasEnabledCallbacks())
    }
}
