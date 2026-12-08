package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.MemoryNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 隐藏与回溯不能只改气泡。
 *
 * 对话文本只是「模型看到的世界」的一半；另一半是对话记忆（每轮注入）和她的心里话
 * （整段注入）。只删气泡、不清这两样，就会出现「界面上没有了，模型还记得」——
 * 用户藏起来的恰恰是最不想让模型接着写的那一段。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HideTraceTest {

    private lateinit var vm: AppViewModel
    private var lead = 0

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    private fun seed(): String {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val chat = vm.store.chat(chatId)!!
        lead = chat.messages.size
        val msgs = listOf(
            ChatMessage(id = "m1", role = "user", text = "你的眼睛是什么颜色", ts = 1),
            ChatMessage(id = "m2", role = "ai", text = "是灰色的。", speakerName = "莉薇娅", ts = 2),
            ChatMessage(id = "m3", role = "user", text = "不对，是蓝色", ts = 3),
            ChatMessage(id = "m4", role = "ai", text = "……好吧，是蓝色。", speakerName = "莉薇娅", ts = 4),
            ChatMessage(id = "m5", role = "user", text = "那你自己喜欢哪个颜色", ts = 5),
            ChatMessage(id = "m6", role = "ai", text = "蓝色。", speakerName = "莉薇娅", ts = 6)
        )
        vm.store.upsertChat(chat.copy(messages = chat.messages + msgs))
        return chatId
    }

    private fun saveIdOf(chatId: String) = vm.store.chat(chatId)!!.saveId

    private fun remember(chatId: String, text: String, sources: List<String> = emptyList()) {
        val chat = vm.store.chat(chatId)!!
        vm.store.addMemory(
            MemoryNode(
                id = "mem_probe_${text.hashCode()}",
                ownerId = chat.ownerId,
                chatId = chatId,
                saveId = chat.saveId,
                text = text,
                ts = 100,
                sourceIds = sources
            )
        )
    }

    @Test
    fun hidingAiMessageDropsItsMemory() {
        val chatId = seed()
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。", listOf("m3", "m4"))

        vm.toggleHidden(chatId, "m4")

        assertTrue("被藏起来的那一轮不能还留在记忆里", vm.store.data.value.memories.isEmpty())
    }

    @Test
    fun hidingKeepsMemoryOfOtherTurns() {
        val chatId = seed()
        remember(chatId, "第 1 轮：你说「你的眼睛是什么颜色」；她回应「是灰色的」。", listOf("m1", "m2"))

        vm.toggleHidden(chatId, "m4")

        assertEquals("只清这一轮的，别把别的也带走", 1, vm.store.data.value.memories.size)
    }

    @Test
    fun unhidingDoesNotResurrectMemory() {
        val chatId = seed()
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。", listOf("m3", "m4"))
        vm.toggleHidden(chatId, "m4")

        vm.toggleHidden(chatId, "m4")

        assertFalse(vm.store.chat(chatId)!!.messages.first { it.id == "m4" }.hidden)
        assertTrue("记忆已经清掉就回不来了，界面上要说明", vm.store.data.value.memories.isEmpty())
    }

    @Test
    fun hidingClearsHerThought() {
        val chatId = seed()
        val sid = saveIdOf(chatId)!!
        vm.store.updateSaveState(sid, CharState(thought = "他好像看穿了我在隐瞒什么。"))

        vm.toggleHidden(chatId, "m4")

        assertEquals(
            "心里话会整段进下一轮 prompt，必须一起清",
            "",
            vm.store.save(sid)!!.state.thought
        )
    }

    @Test
    fun hidingUserMessageAlsoDropsItsMemory() {
        val chatId = seed()
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。", listOf("m3", "m4"))

        vm.toggleHidden(chatId, "m3")

        assertTrue(vm.store.data.value.memories.isEmpty())
    }

    @Test
    fun rewindDropsMemoriesOfDiscardedTurns() {
        val chatId = seed()
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。", listOf("m3", "m4"))
        remember(chatId, "第 1 轮：你说「你的眼睛是什么颜色」；她回应「是灰色的」。", listOf("m1", "m2"))

        vm.rewindTo(chatId, "m3")

        val left = vm.store.data.value.memories
        assertEquals("被丢弃的 m4 对应的记忆要删，m1/m2 的留着", 1, left.size)
        assertTrue(left.first().sourceIds.contains("m1"))
    }

    @Test
    fun rewindClearsHerThought() {
        val chatId = seed()
        val sid = saveIdOf(chatId)!!
        vm.store.updateSaveState(sid, CharState(thought = "他刚才那句话让我有点慌。"))

        vm.rewindTo(chatId, "m3")

        assertEquals("", vm.store.save(sid)!!.state.thought)
    }

    @Test
    fun rewindDropsOldMemoryWithoutSourceIds() {
        val chatId = seed()
        // 老版本存下来的记忆没有 sourceIds，只能靠正文片段认
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。")

        vm.rewindTo(chatId, "m3")

        assertTrue("没有 sourceIds 也要能清掉", vm.store.data.value.memories.isEmpty())
    }

    @Test
    fun rewindThatHitsSummaryRebuildsIt() {
        val chatId = seed()
        val sid = saveIdOf(chatId)!!
        remember(chatId, "第 2 轮：你说「不对，是蓝色」；她回应「……好吧，是蓝色」。", listOf("m3", "m4"))
        vm.store.updateSaveSummary(sid, "你们争论过她眼睛的颜色。", 1)

        vm.rewindTo(chatId, "m3")

        val save = vm.store.save(sid)!!
        assertEquals("摘要里写了被丢弃的事，只能整段作废", "", save.summary)
        assertEquals(0, save.summarizedCount)
    }

    @Test
    fun forkSkipsHiddenMessages() {
        val chatId = seed()
        vm.toggleHidden(chatId, "m4")
        vm.toggleHidden(chatId, "m5")

        val branchId = vm.forkChat(chatId, "m6")
        val branch = vm.store.chat(branchId)!!

        assertEquals("隐藏的两条不该跟到分支里", lead + 4, branch.messages.size)
        assertTrue("分支里不能再有隐藏气泡", branch.messages.none { it.hidden })
        assertNull(branch.messages.firstOrNull { it.text.contains("好吧，是蓝色") })
        assertFalse(
            "模型看不到",
            vm.buildHistory(branch.messages).any { it.second.contains("好吧，是蓝色") }
        )
    }

    @Test
    fun forkDropsSummaryWhenHiddenExisted() {
        val chatId = seed()
        val sid = saveIdOf(chatId)!!
        vm.store.updateSaveSummary(sid, "你们争论过她眼睛的颜色。", 0)
        vm.toggleHidden(chatId, "m4")

        val branchId = vm.forkChat(chatId, "m6")

        assertEquals(
            "摘要里可能写了被藏起来的事，分支要从零记",
            "",
            vm.store.save(vm.store.chat(branchId)!!.saveId)!!.summary
        )
    }

    @Test
    fun forkKeepsSummaryWithoutHidden() {
        val chatId = seed()
        val sid = saveIdOf(chatId)!!
        vm.store.updateSaveSummary(sid, "你们争论过她眼睛的颜色。", 0)
        vm.store.updateSaveState(sid, CharState(thought = "他好像看穿了我在隐瞒什么。"))

        val branchId = vm.forkChat(chatId, "m6")
        val branchSave = vm.store.save(vm.store.chat(branchId)!!.saveId)!!

        assertEquals("没藏东西就照常带走", "你们争论过她眼睛的颜色。", branchSave.summary)
        assertEquals("心里话是上一轮残留，分叉时一律清", "", branchSave.state.thought)
    }
}
