package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.KeyEvent
import com.airoleplay.app.domain.Summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 事件簿。
 *
 * 核心记忆越写越概括，「那天到底谁先走」「她答应过什么」会被磨成一句summary。
 * 事件簿把这些话原样留住，固定条数、整条注入、不参与折叠。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class KeyEventsTest {

    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    private fun save(): String {
        val id = vm.startChat("c_livia", "莉薇娅")
        return vm.store.chat(id)!!.saveId!!
    }

    // ---------- 解析 ----------

    @Test
    fun splitEventsTakesTheEventSectionOut() {
        val raw = """
            她住在临海的旧楼里，靠给人修表过活。

            ## 关键事件
            - 她把伞给了你，自己淋雨回去
            - 你答应周六陪她去看海
        """.trimIndent()

        val (body, events) = Summary.splitEvents(raw)

        assertFalse("正文里不该留下事件标题", body.contains("关键事件"))
        assertTrue(body.startsWith("她住在临海"))
        assertEquals(2, events.size)
        assertEquals("她把伞给了你，自己淋雨回去", events[0])
    }

    @Test
    fun splitEventsAcceptsTheOtherHeading() {
        val raw = "正文。\n\n## 事件簿\n- 她丢了钥匙\n"
        val (body, events) = Summary.splitEvents(raw)

        assertEquals("正文。", body)
        assertEquals(listOf("她丢了钥匙"), events)
    }

    @Test
    fun noEventSectionKeepsEverythingAsBody() {
        val raw = "只是一段叙述，没有事件节。"
        val (body, events) = Summary.splitEvents(raw)

        assertEquals(raw, body)
        assertTrue(events.isEmpty())
    }

    @Test
    fun modelOutputtingOnlyEventsDoesNotWipeTheCore() {
        // 模型偷懒只写了事件节：不能因此把核心记忆清空
        val raw = "## 关键事件\n- 她走了\n"
        val (body, events) = Summary.splitEvents(raw)

        assertEquals(raw.trim(), body)
        assertTrue(events.isEmpty())
    }

    // ---------- 合并 ----------

    @Test
    fun mergeKeepsManualEvents() {
        val old = listOf(
            KeyEvent(id = "a", text = "她答应过陪我看海", ts = 1, manual = true),
            KeyEvent(id = "b", text = "旧的一条自动事件", ts = 2, manual = false)
        )
        val merged = Summary.mergeEvents(old, listOf("新的一条自动事件"), now = 10)

        assertTrue("手动加的不能被冲掉", merged.any { it.text == "她答应过陪我看海" && it.manual })
        assertTrue("自动的整批换新", merged.any { it.text == "新的一条自动事件" })
        assertFalse("上一批自动事件已经进正文，不再重复留", merged.any { it.text == "旧的一条自动事件" })
    }

    @Test
    fun mergeFallsBackWhenModelGivesNothing() {
        val old = listOf(KeyEvent(id = "b", text = "旧的一条", ts = 2))
        val merged = Summary.mergeEvents(old, emptyList(), now = 10)

        assertEquals("模型这次没给事件，不能把事件簿清空", 1, merged.size)
        assertEquals("旧的一条", merged[0].text)
    }

    @Test
    fun mergeDoesNotDuplicateManualText() {
        val old = listOf(KeyEvent(id = "a", text = "她答应过陪我看海", ts = 1, manual = true))
        val merged = Summary.mergeEvents(old, listOf("她答应过陪我看海"), now = 10)

        assertEquals(1, merged.size)
        assertTrue(merged[0].manual)
    }

    @Test
    fun mergeCapsAtTheLimit() {
        val old = (1..20).map { KeyEvent(id = "e$it", text = "事件 $it", ts = it.toLong(), manual = true) }
        val merged = Summary.mergeEvents(old, listOf("新事件"), now = 10)

        assertEquals(Summary.EVENTS_MAX, merged.size)
    }

    // ---------- 注入 ----------

    @Test
    fun eventsBlockFormatsAsAList() {
        val block = Summary.eventsBlock(
            listOf(KeyEvent(id = "a", text = "她走了"), KeyEvent(id = "b", text = "你留下了")),
            budgetChars = 400
        )

        assertTrue(block.startsWith("## 关键事件"))
        assertTrue(block.contains("- 她走了"))
        assertTrue(block.contains("- 你留下了"))
    }

    @Test
    fun eventsBlockDropsTailWhenOutOfBudget() {
        val events = (1..16).map { KeyEvent(id = "e$it", text = "这是一条比较长的事件描述 $it") }
        val block = Summary.eventsBlock(events, budgetChars = 100)

        // 头几条留下，后面的丢掉，但一定不能超预算
        assertTrue(block.length <= 100)
        assertTrue(block.contains("事件描述 1"))
        assertFalse(block.contains("事件描述 16"))
    }

    @Test
    fun emptyEventsProduceNothing() {
        assertEquals("", Summary.eventsBlock(emptyList(), 400))
    }

    // ---------- 存储 ----------

    @Test
    fun manualEventIsStoredAndDeletable() {
        val sid = save()
        vm.addKeyEvent("c_livia", "她答应周六陪你去海边")

        val events = vm.store.save(sid)!!.keyEvents
        assertEquals(1, events.size)
        assertTrue(events[0].manual)

        vm.deleteKeyEvent("c_livia", events[0].id)
        assertTrue(vm.store.save(sid)!!.keyEvents.isEmpty())
    }

    @Test
    fun manualEventsStopAtTheLimit() {
        vm.startChat("c_livia", "莉薇娅")
        repeat(Summary.EVENTS_MAX + 3) { vm.addKeyEvent("c_livia", "事件 $it") }

        assertEquals(Summary.EVENTS_MAX, vm.saveForOwner("c_livia")!!.keyEvents.size)
    }

    @Test
    fun clearingMemoriesAlsoClearsEvents() {
        val sid = save()
        vm.addKeyEvent("c_livia", "她答应周六陪你去海边")
        assertEquals(1, vm.store.save(sid)!!.keyEvents.size)

        vm.clearMemoryFor("c_livia")

        assertTrue("清空记忆时事件簿也要清，否则她还会记得", vm.store.save(sid)!!.keyEvents.isEmpty())
    }

    @Test
    fun injectedCharsIncludeEvents() {
        vm.startChat("c_livia", "莉薇娅")
        val before = vm.coreInjectedChars("c_livia")
        vm.addKeyEvent("c_livia", "她答应周六陪你去海边")

        assertTrue(
            "记忆页显示的注入量必须算上事件簿，否则会少报",
            vm.coreInjectedChars("c_livia") > before
        )
    }

    @Test
    fun mergeKeepsDayOfEventsThatSurviveRewrite() {
        val old = listOf(
            KeyEvent(id = "a", text = "她答应过陪我看海", ts = 1, day = 2),
            KeyEvent(id = "b", text = "你们去了医院", ts = 2, day = 5)
        )

        val merged = Summary.mergeEvents(old, listOf("她答应过陪我看海。", "新的一条事件"), now = 10, day = 9)

        assertEquals("文字没变的旧事件要保留原来的日期", 2, merged.first { it.text.startsWith("她答应过") }.day)
        assertEquals("真正新出现的事件才记当前游戏日", 9, merged.first { it.text == "新的一条事件" }.day)
        assertFalse("模型改写过的事件不能冒充旧条目", merged.any { it.text == "你们去了医院" })
    }

    @Test
    fun mergeFallbackKeepsOriginalDays() {
        val old = listOf(KeyEvent(id = "b", text = "旧的一条", ts = 2, day = 3))

        val merged = Summary.mergeEvents(old, emptyList(), now = 10, day = 9)

        assertEquals(3, merged[0].day)
    }
}
