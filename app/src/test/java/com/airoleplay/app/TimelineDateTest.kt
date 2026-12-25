package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.KeyEvent
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.domain.Summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * 日期知识化：消息 / 事件簿 / 历史都带上游戏日，模型才看得出「这段发生在第几天」。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class TimelineDateTest {

    private lateinit var vm: AppViewModel
    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    private fun chat(): String = vm.startChat("c_livia", "莉薇娅")

    @Test
    fun messagesCarryGameDayAndHistoryGetsDateStamps() {
        val chatId = chat()
        vm.setCalendarStart(chatId, anchor)
        // 直接提交两轮模型输出：第 1 天与第 3 天
        assertTrue(vm.commit(chatId, "你好", "<state>{\"t\":0}</state>\n你好呀。", false))
        vm.setClock(chatId, 3, 9 * 60)
        assertTrue(vm.commit(chatId, "早", "<state>{\"t\":0}</state>\n早。", false))

        // 只取刚提交的两条 AI 回复（新会话可能自带开场白）
        val msgs = vm.store.chat(chatId)!!.messages.takeLast(2)
        assertEquals(1, msgs[0].day)
        assertEquals(3, msgs[1].day)

        val history = vm.buildHistory(msgs, anchor)
        assertTrue(history[0].second.startsWith("〔2024-12-21 周六 · 第 1 天〕"))
        assertTrue(history[1].second.startsWith("〔2024-12-23 周一 · 第 3 天〕"))
        // 同一天连续消息不重复打标
        val sameDay = msgs + msgs.last().copy(id = "m_same")
        val h2 = vm.buildHistory(sameDay, anchor)
        assertFalse(h2[2].second.contains("〔"))
    }

    @Test
    fun eventBookRecordsDayAndInjectsDatePrefix() {
        val chatId = chat()
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.setCalendarStart(chatId, anchor)
        vm.setClock(chatId, 4, 10 * 60)
        vm.addKeyEvent("c_livia", "她答应周末去看海")

        val ev = vm.store.save(saveId)!!.keyEvents.last()
        assertEquals(4, ev.day)

        val block = Summary.eventsBlock(vm.store.save(saveId)!!.keyEvents, 400, anchor)
        assertTrue(block.contains("- [2024-12-24 周二 · 第 4 天] 她答应周末去看海"))

        // 老事件没有 day：不加前缀，保持旧格式
        val legacy = Summary.eventsBlock(listOf(KeyEvent(id = "a", text = "旧事件")), 400)
        assertTrue(legacy.contains("- 旧事件"))
        assertFalse(legacy.contains("["))
    }

    @Test
    fun memoryLinesCarryDateStamp() {
        val p = Prompt.build(
            name = "莉薇娅", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(),
            memories = listOf(
                MemoryNode(id = "a", ownerId = "o", chatId = "c", text = "你说「买过票」", day = 3, ts = 1),
                MemoryNode(id = "b", ownerId = "o", chatId = "c", text = "旧记忆没有日期", day = 0, ts = 2)
            ),
            isGroup = false, clockDay = 10, calendarStart = anchor
        )
        assertTrue("启用日历时带完整日期戳", p.contains("- 2024-12-23 周一 · 第 3 天｜你说「买过票」"))
        assertTrue("旧记忆 day=0 不加前缀", p.contains("- 旧记忆没有日期"))
        assertFalse(p.contains("- 第 0 天｜"))

        val plain = Prompt.build(
            name = "莉薇娅", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(),
            memories = listOf(MemoryNode(id = "a", ownerId = "o", chatId = "c", text = "你说「买过票」", day = 3, ts = 1)),
            isGroup = false, clockDay = 10, calendarStart = null
        )
        assertTrue("未启用日历时按第 N 天打标", plain.contains("- 第 3 天｜你说「买过票」"))
    }
}
