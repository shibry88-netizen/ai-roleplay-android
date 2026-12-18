package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.TemplateCreateScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 新建模板页：第一屏先选 单人 / 双人 / 玩法，再进入对应提示词表单。
 *
 * 单人沿用现有角色编辑页 / SillyTavern 角色卡的字段；双人每边一套角色设定加关系；
 * 玩法在主角之外必须有任务目标。这里锁住入口选项与三种表单的核心字段都在。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class TemplateCreateTest {

    @get:Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun vm() = AppViewModel(app, quiet = true)

    @Test
    fun chooserShowsThreeKindsAndSingleFormHasPromptFields() {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("单人模板").assertExists()
        rule.onNodeWithText("双人模板").assertExists()
        rule.onNodeWithText("玩法模板").assertExists()
        rule.onRoot().captureRoboImage("build/shots/54-template-create.png")

        rule.onNodeWithText("单人模板").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("角色描述").assertExists()
        rule.onNodeWithText("性格").assertExists()
        rule.onNodeWithText("开场白").assertExists()
        rule.onNodeWithText("补充设定").assertExists()
        rule.onNodeWithText("发布到云端").assertExists()
        rule.onRoot().captureRoboImage("build/shots/55-template-create-single.png")
    }

    @Test
    fun duoFormHasTwoCharactersAndRelation() {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, initialKind = "duo", onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("新建双人模板").assertExists()
        rule.onNodeWithText("两人的关系").assertExists()
        rule.onNodeWithText("角色 A 提示词").assertExists()
        rule.onNodeWithText("角色 B").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("角色 B 提示词").assertExists()
        rule.onNodeWithText("角色描述").assertExists()
        rule.onNodeWithText("＋ 添加状态机").assertDoesNotExist()
        rule.onRoot().captureRoboImage("build/shots/56-template-create-duo.png")
    }

    @Test
    fun gameplayFormHasCharacterPromptAndTask() {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, initialKind = "gameplay", onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("新建玩法模板").assertExists()
        rule.onNodeWithText("主角提示词").assertExists()
        rule.onNodeWithText("任务目标").assertExists()
        rule.onNodeWithText("规则 / 失败条件").assertExists()
        rule.onNodeWithText("发布到云端").assertExists()
        rule.onRoot().captureRoboImage("build/shots/57-template-create-gameplay.png")
    }

    /** 玩法模板可以加配角与循序渐进阶段：先认识主角，再按阶段解锁后续角色。 */
    @Test
    fun gameplayFormSupportsExtraCastAndStages() {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, initialKind = "gameplay", onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("循序渐进（分阶段登场）").performScrollTo().assertExists()
        rule.onNodeWithText("＋ 添加配角").assertExists()
        rule.onNodeWithText("＋ 添加阶段").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("第 1 阶段").assertExists()
        rule.onNodeWithText("阶段目标").assertExists()
        rule.onNodeWithText("阶段标题").assertExists()
        rule.onNodeWithText("本阶段最多轮数").assertExists()
        rule.onRoot().captureRoboImage("build/shots/58-template-create-gameplay-stages.png")
    }

    /** 单人模板与玩法模板有状态机编辑区：添加后可配置驱动数值与各阶段行为。 */
    @Test
    fun singleFormSupportsStateMachine() {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, initialKind = "single", onBack = {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("＋ 添加状态机").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("状态机名称").performScrollTo().assertExists()
        rule.onNodeWithText("驱动数值名称").assertExists()
        rule.onNodeWithText("状态 1").assertExists()
        rule.onAllNodesWithText("行为方式（必填）").onFirst().performScrollTo().assertExists()
        rule.onAllNodesWithText("进入条件 / 剧情提示").onFirst().assertExists()
        rule.onNodeWithText("＋ 添加状态").assertExists()
        rule.onRoot().captureRoboImage("build/shots/59-template-create-state-machine.png")
    }
}
