package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.StatDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 自定义数值走一遍真实链路：开局快照 → 模型回写 → 落库 → 手动微调。
 *
 * 只测 Prompt.apply 不够。真正会出事的是「存档里的快照带不带 stats」「commit 传不传」
 * 「手动加减写不写回存档」——这三处任意一处漏了，界面上都是数字不动。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class StatFlowTest {

    private lateinit var vm: AppViewModel

    private val affinity = StatDef(
        key = "affinity", name = "好感", start = 20, pace = 4,
        bands = listOf("冷淡", "客气", "亲近", "依恋")
    )

    @Before
    fun setUp() {
        vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>(), quiet = true)
        val c = Character(
            id = "c_stat_test", name = "测试角色", builtIn = false,
            stats = listOf(affinity)
        )
        vm.store.upsertCharacter(c)
    }

    @Test
    fun saveSnapshotsStatDefinitions() {
        val chatId = vm.startChat("c_stat_test", "测试角色")
        val chat = vm.store.chat(chatId)!!
        val save = vm.store.save(chat.saveId)!!
        // 定义跟着存档走：之后改模板不该影响这一局
        assertEquals("affinity", save.character("c_stat_test")?.stats?.firstOrNull()?.key)
    }

    @Test
    fun commitAppliesModelDeltas() {
        val chatId = vm.startChat("c_stat_test", "测试角色")
        val raw = """<state>{"m":1,"d":0,"de":0,"shame":0,"v":{"affinity":9,"made_up":5}}</state>她点了点头。"""
        val ok = vm.commit(chatId, "我回来了", raw, isGroup = false)
        val save = vm.store.save(vm.store.chat(chatId)!!.saveId)!!
        org.junit.Assert.assertTrue(ok)
        // pace=4，模型给 9 只走 4；编造的键不许落库
        assertEquals(24, save.state.vars["affinity"])
        assertEquals(setOf("affinity"), save.state.vars.keys)
    }

    @Test
    fun manualStepClampsAndPersists() {
        val chatId = vm.startChat("c_stat_test", "测试角色")
        vm.adjustVar(chatId, "affinity", 1)
        assertEquals(21, vm.store.save(vm.store.chat(chatId)!!.saveId)!!.state.vars["affinity"])
        vm.adjustVar(chatId, "affinity", 99)
        // 手动也受 pace 约束，不能一次点满
        assertEquals(25, vm.store.save(vm.store.chat(chatId)!!.saveId)!!.state.vars["affinity"])
        // 没定义的键直接无视，不产生新条目
        vm.adjustVar(chatId, "nope", 1)
        assertNull(vm.store.save(vm.store.chat(chatId)!!.saveId)!!.state.vars["nope"])
    }
}
