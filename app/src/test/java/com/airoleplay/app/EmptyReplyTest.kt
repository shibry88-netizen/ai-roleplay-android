package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 「吞回复」的三条出口，每条都必须留下痕迹。
 *
 * 用户看到的表象是「token 扣了、界面什么都没有」。真正的原因有四种：
 * 模型没吐字、只吐了状态块、写到一半断了、进程被系统回收。
 * 以前前两种在 commit 里静默 return，第三种把半截全扔了 —— 三种都是「吞」。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class EmptyReplyTest {

    private lateinit var vm: AppViewModel
    private lateinit var chatId: String

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
        chatId = vm.startChat("c_livia", "莉薇娅")
        vm.store.upsertChat(
            vm.store.chat(chatId)!!.copy(
                messages = listOf(ChatMessage(id = "u1", role = "user", text = "在吗", ts = 1))
            )
        )
    }

    private fun last() = vm.store.chat(chatId)!!.messages.last()

    @Test
    fun `模型一个字没回时留一条可重试的说明`() {
        val ok = vm.commit(chatId, "在吗", "", isGroup = false)

        assertFalse("空回复不算提交成功", ok)
        assertTrue("必须有提示", last().text.contains("一个字都没返回"))
        assertTrue("提示要能点重试", last().failed)
    }

    @Test
    fun `只有状态块没有正文时也要说一声`() {
        val ok = vm.commit(chatId, "在吗", "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>", isGroup = false)

        assertFalse(ok)
        assertTrue(last().text.contains("状态数据"))
        assertTrue(last().failed)
    }

    @Test
    fun `提示气泡不进下一轮上下文`() {
        vm.commit(chatId, "在吗", "", isGroup = false)

        val history = vm.buildHistory(vm.store.chat(chatId)!!.messages)

        assertFalse("系统提示不该喂回模型", history.any { it.second.contains("一个字都没返回") })
    }

    @Test
    fun `中断的半截回复要标出来并进上下文`() {
        val ok = vm.commit(chatId, "在吗", "她把杯子放下，抬眼看你。", isGroup = false, partial = true)

        assertTrue(ok)
        assertTrue("半截要留标记", last().partial)
        assertFalse("半截不是错误，不该显示成失败", last().failed)
        val history = vm.buildHistory(vm.store.chat(chatId)!!.messages)
        assertTrue("写出来的剧情不能丢", history.any { it.second.contains("把杯子放下") })
    }

    @Test
    fun `进程被杀后草稿能接回会话`() {
        vm.store.saveDraft(chatId, "她抬起头，眼眶有点红。")

        vm.openChat(chatId)

        val m = last()
        assertTrue("接回来的要标成中断", m.partial)
        assertTrue(m.text.contains("眼眶有点红"))
        assertEquals("接完就该清掉草稿", "", vm.store.readDraft(chatId))
    }

    @Test
    fun `已经正常回复过的会话不接旧草稿`() {
        vm.store.upsertChat(
            vm.store.chat(chatId)!!.copy(
                messages = vm.store.chat(chatId)!!.messages +
                    ChatMessage(id = "a1", role = "ai", text = "在的。", ts = 2)
            )
        )
        vm.store.saveDraft(chatId, "上一轮的残渣")

        vm.openChat(chatId)

        assertEquals("在的。", last().text)
        assertFalse(last().partial)
        assertEquals("残渣要清掉，不能留着下次再插", "", vm.store.readDraft(chatId))
    }
}
