package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.unit.dp
import com.airoleplay.app.ui.screens.CharacterEditScreen
import com.airoleplay.app.ui.screens.ImageModelCard
import com.airoleplay.app.ui.screens.AnnounceDialog
import com.airoleplay.app.ui.screens.SavePickerDialog
import com.airoleplay.app.ui.screens.SaveScopeDialog
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.UpdateDialog
import com.airoleplay.app.ui.theme.Ink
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
class FeatureShot {

    @get:Rule
    val rule = createComposeRule()

    private fun vm(): AppViewModel =
        AppViewModel(ApplicationProvider.getApplicationContext<Application>(), quiet = true)

    @Test
    fun characterAppearance() {
        val model = vm()
        rule.setContent {
            JingTheme { CharacterEditScreen(model, "c_livia", null, {}, {}) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("外貌特征").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/18-character-appearance.png")
    }

    @Test
    fun characterSupplement() {
        val model = vm()
        val origin = model.store.character("c_livia")!!
        model.store.upsertCharacter(
            origin.copy(supplement = "她其实怕水，别写她游泳。\n生气的时候会改用方言，句子变短。")
        )
        try {
            rule.setContent {
                JingTheme { CharacterEditScreen(model, "c_livia", null, {}, {}) }
            }
            rule.waitForIdle()
            // 滚到输入框里的正文，保证标题、提示和框体同屏
            rule.onNodeWithText("她其实怕水", substring = true).performScrollTo()
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("build/shots/53-character-supplement.png")
        } finally {
            // 别把测试内容留在内置角色里，后面的流程测试会读到它
            model.store.upsertCharacter(origin)
        }
    }

    /** 存档选择弹窗：继续某一份，还是从全新模板开始。 */
    @Test
    fun savePicker() {
        val model = vm()
        model.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
        val a = model.startChat("c_livia", "莉薇娅")
        model.store.updateSaveState(model.store.chat(a)!!.saveId!!, model.store.save(model.store.chat(a)!!.saveId)!!.state.copy(m = 72, scene = "星港 · 观星台"))
        model.startChat("c_livia", "莉薇娅")
        val saves = model.store.savesOf("c_livia")
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp), Alignment.Center) {
                    SavePickerDialog(model, "c_livia", "莉薇娅", saves, {}, {})
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/61-save-picker.png")
    }

    /** 保存设定时的写入范围选择。 */
    @Test
    fun saveScope() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp), Alignment.Center) {
                    SaveScopeDialog("莉薇娅", 2, {}, {})
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/62-save-scope.png")
    }

    /** 更新提示弹窗。 */
    @Test
    fun updateDialog() {
        val model = vm()
        val info = com.airoleplay.app.net.UpdateInfo(
            version = "3.6.0", build = 37, tag = "v3.6.0-build37",
            title = "境 3.6.0 原生版",
            notes = "3.6.0：模板与存档彻底分离——模板只存人物设定，游玩进度单独存在存档里；云端也按这两类分开存放。",
            apkName = "jing-3.6.0-37.apk", apkSize = 7864875,
            urls = listOf("https://github.com/x")
        )
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp), Alignment.Center) {
                    UpdateDialog(model, info)
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/63-update.png")
    }

    /** 云公告弹窗。 */
    @Test
    fun announceDialog() {
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp), Alignment.Center) {
                    AnnounceDialog(
                        listOf(
                            com.airoleplay.app.net.Announcement(1, "服务器维护通知", "今晚 2 点到 4 点会短暂中断，请提前保存。", "info", false, 0, 0),
                            com.airoleplay.app.net.Announcement(2, "模板与存档已分离", "升级后旧进度会自动搬进存档，模板恢复为初始状态。", "warn", true, 0, 0)
                        ),
                        {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/64-announce.png")
    }

    @Test
    fun settingsImageTab() {
        val model = vm()
        // 标签页已经换成「API 设置」子页，生图设置就在里面
        rule.setContent { JingTheme { SettingsScreen(model, initialTab = 1) } }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("画面风格"))
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/19-settings-image.png")
    }

    @Test
    fun imageModelPicker() {
        val models = listOf(
            "gpt-image-1", "dall-e-3", "flux-1.1-pro", "sd3.5-large",
            "seedream-3.0", "kolors-2.0", "qwen-image", "cogview-4",
            "gpt-4o", "gpt-4o-mini", "claude-sonnet-4-5", "deepseek-chat",
            "gemini-2.5-pro", "glm-4-plus", "qwen-max", "llama-3.1-70b"
        )
        rule.setContent {
            JingTheme {
                Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(horizontal = 18.dp, vertical = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ImageModelCard(
                        models = models,
                        current = "gpt-image-1",
                        isImage = { looksLikeImageModel(it) },
                        onPick = {},
                        onReload = {},
                        onDismiss = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/21-image-picker.png")
    }
}
