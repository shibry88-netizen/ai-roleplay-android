package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.MemoryNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 对话控制权：编辑、隐藏、分叉、回溯。
 *
 * 这四件事的共同点是「删掉不是唯一选项」。删一轮，上下文就断，模型会突然跳戏；
 * 允许改、允许藏、允许另开一条线，用户才敢把一段长期剧情投进来。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MessageControlTest {

    private lateinit var vm: AppViewModel

    /** 开场白可能有、可能没有（内置角色的 greeting 为空时不注入），断言都按它算。 */
    private var lead = 0

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    /** 直接塞一段对话，绕开网络：这里只验数据层与 prompt 拼装。 */
    private fun seed(): String {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val chat = vm.store.chat(chatId)!!
        lead = chat.messages.size
        val msgs = listOf(
            ChatMessage(id = "m1", role = "user", text = "你的眼睛是什么颜色", ts = 1),
            ChatMessage(id = "m2", role = "ai", text = "是灰色的。", speakerName = "莉薇娅", ts = 2),
            ChatMessage(id = "m3", role = "user", text = "不对，是蓝色", ts = 3),
            ChatMessage(id = "m4", role = "ai", text = "……好吧，是蓝色。", speakerName = "莉薇娅", ts = 4)
        )
        vm.store.upsertChat(chat.copy(messages = chat.messages + msgs))
        return chatId
    }

    @Test
    fun editingRewritesTextAndMarksIt() {
        val chatId = seed()

        vm.editMessage(chatId, "m2", "是蓝色的。")

        val edited = vm.store.chat(chatId)!!.messages.first { it.id == "m2" }
        assertEquals("是蓝色的。", edited.text)
        assertTrue("改过的消息要留痕", edited.edited)
    }

    @Test
    fun editedTextIsWhatTheModelSeesNext() {
        val chatId = seed()
        vm.editMessage(chatId, "m2", "是蓝色的。")

        val history = vm.buildHistory(vm.store.chat(chatId)!!.messages)

        assertTrue("下一轮历史里必须是改后的文本", history.any { it.second.contains("是蓝色的") })
        assertFalse("旧文本不该再出现", history.any { it.second.contains("是灰色的") })
    }

    @Test
    fun emptyEditIsIgnored() {
        val chatId = seed()

        vm.editMessage(chatId, "m2", "   ")

        val m = vm.store.chat(chatId)!!.messages.first { it.id == "m2" }
        assertEquals("是灰色的。", m.text)
        assertFalse(m.edited)
    }

    @Test
    fun hiddenMessageStaysOnScreenButLeavesPrompt() {
        val chatId = seed()

        vm.toggleHidden(chatId, "m2")

        val chat = vm.store.chat(chatId)!!
        assertTrue("界面上还要看得到", chat.messages.any { it.id == "m2" && it.hidden })
        val history = vm.buildHistory(chat.messages)
        assertFalse("模型不能再看见这一轮", history.any { it.second.contains("是灰色的") })
        assertEquals(lead + 3, history.size)
    }

    @Test
    fun unhideBringsItBack() {
        val chatId = seed()
        vm.toggleHidden(chatId, "m2")
        vm.toggleHidden(chatId, "m2")

        val chat = vm.store.chat(chatId)!!
        assertFalse(chat.messages.first { it.id == "m2" }.hidden)
        assertEquals(lead + 4, vm.buildHistory(chat.messages).size)
    }

    @Test
    fun hiddenMessagesDoNotEatTheHistoryWindow() {
        val chatId = seed()
        // 藏掉 30 条，再看窗口里还剩多少条真消息
        val chat = vm.store.chat(chatId)!!
        val noise = (1..30).map { ChatMessage(id = "x$it", role = "user", text = "废话 $it", ts = 100L + it) }
        vm.store.upsertChat(chat.copy(messages = chat.messages + noise))
        (1..30).forEach { vm.toggleHidden(chatId, "x$it") }

        val history = vm.buildHistory(vm.store.chat(chatId)!!.messages)

        // 24 条窗口全被真消息占着，没有一条被藏起来的东西挤掉
        assertEquals(lead + 4, history.size)
    }

    @Test
    fun forkCopiesPrefixAndKeepsOriginal() {
        val chatId = seed()

        val branchId = vm.forkChat(chatId, "m2")

        val original = vm.store.chat(chatId)!!
        val branch = vm.store.chat(branchId)!!
        assertEquals("原会话必须原样保留", lead + 4, original.messages.size)
        // 开场白 + 复制到 m2 为止
        assertEquals(lead + 2, branch.messages.size)
        assertEquals(chatId, branch.parentId)
        assertEquals(lead + 2, branch.forkAt)
        assertTrue(branch.messages.any { it.text == "是灰色的。" })
        assertFalse("切点之后的不该带过来", branch.messages.any { it.text.contains("蓝色") })
    }

    @Test
    fun forkGetsItsOwnSaveSoProgressCannotLeak() {
        val chatId = seed()
        val oldSave = vm.store.chat(chatId)!!.saveId!!

        val branchId = vm.forkChat(chatId, "m2")

        val newSave = vm.store.chat(branchId)!!.saveId!!
        assertNotEquals("分支要有自己的存档，否则两条线会互相改写进度", oldSave, newSave)
        vm.store.updateSaveState(newSave, vm.store.save(newSave)!!.state.copy(m = 99))
        assertNotEquals(99, vm.store.save(oldSave)!!.state.m)
    }

    @Test
    fun forkCarriesPinnedMemoriesOnly() {
        val chatId = seed()
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.store.addMemory(MemoryNode(id = "n1", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "她答应过陪我去看海", ts = 1, pinned = true))
        vm.store.addMemory(MemoryNode(id = "n2", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "今天吵了一架", ts = 2))

        val branchId = vm.forkChat(chatId, "m2")

        val branchSave = vm.store.chat(branchId)!!.saveId!!
        val carried = vm.store.data.value.memories.filter { it.saveId == branchSave }
        assertEquals("钉住的事实要跟到新世界线", 1, carried.size)
        assertTrue(carried.first().pinned)
        assertEquals("普通记忆属于原来那条线", 0, vm.store.data.value.memories.count { it.saveId == branchSave && !it.pinned })
    }

    @Test
    fun rewindDropsEverythingAfter() {
        val chatId = seed()

        vm.rewindTo(chatId, "m2")

        val chat = vm.store.chat(chatId)!!
        assertEquals(lead + 2, chat.messages.size)
        assertTrue(chat.messages.any { it.id == "m2" })
        assertNull(chat.messages.firstOrNull { it.id == "m4" })
    }

    @Test
    fun rewindOnLastMessageChangesNothing() {
        val chatId = seed()
        val before = vm.store.chat(chatId)!!.messages.size

        vm.rewindTo(chatId, "m4")

        assertEquals(before, vm.store.chat(chatId)!!.messages.size)
    }
}
