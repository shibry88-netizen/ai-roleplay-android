package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Fact
import com.airoleplay.app.ui.screens.FactSection
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 事实卡走一遍真实链路：编辑页增删 → 弹窗校验 → 落库 → 存档快照。
 *
 * 只测 Prompt 不够。真正会出事的是「弹窗拦不拦得住重复键」「保存后列表刷不刷新」
 * 「存档快照带不带事实卡」——这三处任意一处漏了，界面上都是「填了没用」。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class FactFlowTest {

    @get:Rule
    val rule = createComposeRule()

    @Before
    fun theme() {
        Ink.apply(Palettes.first { it.key == "mojin" })
    }

    /** 渲染编辑区，返回一个能读到「最后一次 onChange 传了什么」的盒子。 */
    private fun mount(initial: List<Fact>): MutableList<List<Fact>> {
        val changes = mutableListOf<List<Fact>>()
        rule.setContent {
            JingTheme {
                var facts by remember { mutableStateOf(initial) }
                Box(Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)) {
                    FactSection(facts) {
                        facts = it
                        changes += it
                    }
                }
            }
        }
        rule.waitForIdle()
        return changes
    }

    @Test
    fun emptyStateExplainsWhatItIsFor() {
        mount(emptyList())
        rule.onNodeWithText("事实卡").assertIsDisplayed()
        rule.onNodeWithText("＋ 添加事实").assertIsDisplayed()
        rule.onNodeWithText("还没有事实。加一条之后，她每轮都能看到，不会再叫错你的名字。").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/shots/70-fact-empty.png")
    }

    @Test
    fun addingAFactThroughTheDialog() {
        val changes = mount(listOf(Fact("称呼", "阿澈")))
        rule.onNodeWithText("＋ 添加事实").performClick()
        rule.waitForIdle()

        // 弹窗里两个输入框：键、值
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("喜好")
        fields[1].performTextInput("雨天、黑咖啡")
        rule.waitForIdle()
        rule.onNodeWithText("保存").performClick()
        rule.waitForIdle()

        assertEquals("应该回传两条", 2, changes.last().size)
        assertEquals("喜好", changes.last()[1].key)
        assertEquals("雨天、黑咖啡", changes.last()[1].value)
        // 列表刷新了：刚加的那条能在界面上看到
        rule.onNodeWithText("喜好").assertExists()
    }

    @Test
    fun duplicateKeyIsRejectedWithAMessage() {
        val changes = mount(listOf(Fact("称呼", "阿澈")))
        rule.onNodeWithText("＋ 添加事实").performClick()
        rule.waitForIdle()

        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("称呼")
        fields[1].performTextInput("李先生")
        rule.waitForIdle()
        rule.onNodeWithText("保存").performClick()
        rule.waitForIdle()

        // 拦住了：不回传，并且给出能看懂的提示
        assertTrue("重复键不该被写进去", changes.isEmpty())
        rule.onNodeWithText("键「称呼」已经有一条了").assertIsDisplayed()
    }

    @Test
    fun blankKeyIsRejected() {
        val changes = mount(emptyList())
        rule.onNodeWithText("＋ 添加事实").performClick()
        rule.waitForIdle()

        rule.onAllNodes(hasSetTextAction())[1].performTextInput("只有值")
        rule.waitForIdle()
        rule.onNodeWithText("保存").performClick()
        rule.waitForIdle()

        assertTrue("空键不该被写进去", changes.isEmpty())
        rule.onNodeWithText("键不能为空").assertIsDisplayed()
    }

    @Test
    fun editingReplacesInPlaceInsteadOfAppending() {
        val changes = mount(listOf(Fact("称呼", "阿澈"), Fact("禁忌", "不要提她母亲")))
        rule.onNodeWithText("阿澈").performClick()
        rule.waitForIdle()

        // 键框已有内容，这里只改值
        rule.onAllNodes(hasSetTextAction())[1].performTextClearance()
        rule.onAllNodes(hasSetTextAction())[1].performTextInput("小澈")
        rule.waitForIdle()
        rule.onNodeWithText("保存").performClick()
        rule.waitForIdle()

        // 改完还是两条，没有多出第三条
        assertEquals(2, changes.last().size)
        assertEquals("称呼", changes.last()[0].key)
        assertEquals("小澈", changes.last()[0].value)
    }

    @Test
    fun fullListDisablesAdding() {
        val eight = (1..Fact.MAX).map { Fact("键$it", "值$it") }
        mount(eight)
        // 八条加标题说明已经超出一屏，这一行在屏幕外，所以只断言存在；
        // 「点了会不会弹窗」才是这个用例真正要守的东西。
        rule.onNodeWithText("已到 ${Fact.MAX} 条上限").assertExists()
        rule.onNodeWithText("已到 ${Fact.MAX} 条上限").performClick()
        rule.waitForIdle()
        // 满了就不该弹出输入框：弹窗里会有两个可输入节点
        assertTrue("满了就不该再出现添加入口", rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        rule.onRoot().captureRoboImage("build/shots/71-fact-full.png")
    }

    /**
     * 脏数据也要能显示：旧存档里可能留着空键、重复键。
     * 界面上看到的必须和真正进提示词的一致，否则用户会以为某条事实还在。
     */
    @Test
    fun dirtyDataIsCleanedBeforeDisplay() {
        mount(
            listOf(
                Fact("", "没键的"),
                Fact("称呼", "阿澈"),
                Fact("称呼", "重复的"),
                Fact("  喜好  ", "  雨天  ")
            )
        )
        rule.onNodeWithText("没键的").assertDoesNotExist()
        rule.onNodeWithText("重复的").assertDoesNotExist()
        rule.onNodeWithText("阿澈").assertIsDisplayed()
        rule.onNodeWithText("雨天").assertIsDisplayed()
    }

    /** 事实卡跟着存档快照走：回溯旧存档时，称呼和约定也要回到当时的样子。 */
    @Test
    fun saveSnapshotCarriesFacts() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>(), quiet = true)
        vm.store.upsertCharacter(
            Character(
                id = "c_fact_test", name = "测试角色", builtIn = false,
                facts = listOf(Fact("称呼", "阿澈"), Fact("约定", "下周去看海"))
            )
        )
        val chatId = vm.startChat("c_fact_test", "测试角色")
        val save = vm.store.save(vm.store.chat(chatId)!!.saveId)!!
        val snapshot = save.character("c_fact_test")!!
        assertEquals(2, snapshot.facts.size)
        assertEquals("阿澈", snapshot.facts.first { it.key == "称呼" }.value)
    }
}
