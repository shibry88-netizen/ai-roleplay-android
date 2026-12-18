package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.ui.screens.UploadTemplateSheet
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 发布为模板表单：截图 + 选角色联动。
 *
 * 3.2.0 之前点第二个角色，标题和简介还停在上一个角色上，
 * 发布出来看着像「默认第一个」，这里锁一下行为。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class UploadSheetShot {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun seed(vm: AppViewModel) {
        listOf(
            Character(
                id = "c_demo_a", name = "朱玉莹",
                tagline = "朱玉莹是我的亲妹妹，俏皮，外冷内热",
                desc = "她总在放学后等我回家，嘴上嫌弃，手里却拎着两杯奶茶。",
                accent = 0, createdAt = 1L, builtIn = false
            ),
            Character(
                id = "c_demo_b", name = "柳如烟",
                tagline = "我的同班同学，在魔都大学读大二，校花",
                desc = "图书馆靠窗的位置常能看到她，笔记本上写满了看不懂的公式。",
                accent = 1, createdAt = 2L, builtIn = false
            )
        ).forEach { vm.store.upsertCharacter(it) }
    }

    @Test
    fun sheet() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        seed(vm)
        rule.setContent {
            JingTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Ink.Bg)
                        .padding(20.dp)
                ) {
                    UploadTemplateSheet(vm = vm, onDismiss = {}, onResult = { _, _ -> })
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/40-upload-sheet.png")
    }

    /** 双人页签：三个选项都在，切过去能看到「两人的关系」输入框。 */
    @Test
    fun duoTabShowsRelationField() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        seed(vm)
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)) {
                    UploadTemplateSheet(vm = vm, onDismiss = {}, onResult = { _, _ -> })
                }
            }
        }
        rule.waitForIdle()

        // 五个类型选项都在
        rule.onNodeWithText("单人模板").assertExists()
        rule.onNodeWithText("双人模板").assertExists()
        rule.onNodeWithText("玩法模板").assertExists()
        rule.onNodeWithText("群聊模板").assertExists()
        rule.onNodeWithText("技能").assertExists()

        rule.onNodeWithText("双人模板").performClick()
        rule.waitForIdle()

        // 切过去之后是双人表单：能挑两个角色，关系必填
        rule.onNodeWithText("两人的关系").assertExists()
        rule.onNodeWithText("点一个当第一个").assertExists()
        rule.onRoot().captureRoboImage("build/shots/42-upload-duo.png")

        // 选两个角色，提示要跟着变
        rule.onNodeWithText("朱玉莹").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("再点一个当第二个").assertExists()
        rule.onNodeWithText("柳如烟").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("已选好两个，顺序就是每轮开口的顺序").assertExists()
    }

    /** 玩法/群聊页签：各自有对应字段，不混到别的表单里。 */
    @Test
    fun gameplayAndGroupTabsShowOwnFields() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        seed(vm)
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)) {
                    UploadTemplateSheet(vm = vm, onDismiss = {}, onResult = { _, _ -> })
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("玩法模板").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("任务目标").assertExists()
        rule.onNodeWithText("规则 / 失败条件").assertExists()

        rule.onNodeWithText("群聊模板").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("群聊简介").assertExists()
        rule.onNodeWithText("已选 0 个，至少再选 3 个").assertExists()
    }

    /** 点第二个角色，标题与简介要跟着换，不能再是第一个的。 */
    @Test
    fun pickingSecondCharacterUpdatesFields() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, quiet = true)
        seed(vm)
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg)) {
                    UploadTemplateSheet(vm = vm, onDismiss = {}, onResult = { _, _ -> })
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("选择角色 · 已选 朱玉莹").assertExists()
        rule.onNodeWithText("柳如烟").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("选择角色 · 已选 柳如烟").assertExists()
        // 列表项一处、简介输入框一处，说明标题与简介都跟着换了
        rule.onAllNodesWithText("我的同班同学，在魔都大学读大二，校花").assertCountEquals(2)
        rule.onRoot().captureRoboImage("build/shots/41-upload-sheet-picked.png")
    }
}
