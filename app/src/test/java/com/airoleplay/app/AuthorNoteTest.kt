package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 作者注释。
 *
 * 它只在发送时临时拼进 prompt：不写进消息列表、不改人设、不改状态。
 * 「接下来这几轮别推进剧情」这种指令，只能靠它 —— 改设定会污染整局。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class AuthorNoteTest {

    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    /** 造一个已经有 [rounds] 轮玩家发言的会话。 */
    private fun chat(note: String, every: Int, at: Int, rounds: Int): ChatSession {
        val msgs = (1..rounds).flatMap { i ->
            listOf(
                ChatMessage(id = "u$i", role = "user", text = "第 $i 句", ts = i * 2L),
                ChatMessage(id = "a$i", role = "ai", text = "回应 $i", ts = i * 2L + 1)
            )
        }
        return ChatSession(
            id = "c", ownerId = "o", ownerName = "莉薇娅", title = "t",
            messages = msgs, authorNote = note, authorNoteEvery = every, authorNoteAt = at
        )
    }

    // ---------- 命中规律 ----------

    @Test
    fun onlyOnceHitsExactlyTheNextRound() {
        val c = chat("这几轮别推进剧情", every = 0, at = 3, rounds = 3)
        // 设完注释还没说话：不命中
        assertNull(vm.authorNoteFor(c, 3))
        // 下一轮：命中
        assertNotNull(vm.authorNoteFor(c, 4))
        // 再下一轮：已经过期
        assertNull(vm.authorNoteFor(c, 5))
    }

    @Test
    fun everyNRoundsRepeatsOnSchedule() {
        val c = chat("每句话不超过 15 字", every = 3, at = 0, rounds = 0)
        assertNotNull("第 1 轮就生效", vm.authorNoteFor(c, 1))
        assertNull(vm.authorNoteFor(c, 2))
        assertNull(vm.authorNoteFor(c, 3))
        assertNotNull(vm.authorNoteFor(c, 4))
        assertNull(vm.authorNoteFor(c, 5))
        assertNull(vm.authorNoteFor(c, 6))
        assertNotNull(vm.authorNoteFor(c, 7))
    }

    @Test
    fun everyRoundAlwaysHits() {
        val c = chat("不要用「仿佛」", every = 1, at = 0, rounds = 0)
        assertNotNull(vm.authorNoteFor(c, 1))
        assertNotNull(vm.authorNoteFor(c, 2))
        assertNotNull(vm.authorNoteFor(c, 9))
    }

    @Test
    fun blankNoteNeverHits() {
        val c = chat("   ", every = 1, at = 0, rounds = 0)
        assertNull(vm.authorNoteFor(c, 1))
    }

    @Test
    fun noteWrittenAheadDoesNotLeakBackwards() {
        // 起点在第 5 轮，第 3 轮的历史里当然不该出现
        val c = chat("别推进剧情", every = 1, at = 5, rounds = 3)
        assertNull(vm.authorNoteFor(c, 3))
        assertNull(vm.authorNoteFor(c, 5))
        assertNotNull(vm.authorNoteFor(c, 6))
    }

    @Test
    fun injectedTextTellsTheModelNotToRepeatIt() {
        val c = chat("她这轮不会说话", every = 0, at = 0, rounds = 0)
        val text = vm.authorNoteFor(c, 1)!!
        assertTrue(text.contains("她这轮不会说话"))
        assertTrue("必须写明不要复述，否则模型会当台词念出来", text.contains("不要复述"))
    }

    // ---------- 存储 ----------

    @Test
    fun setNoteRecordsTheCurrentRound() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.setAuthorNote(chatId, "这几轮别推进剧情", 0)

        val c = vm.store.chat(chatId)!!
        assertEquals("这几轮别推进剧情", c.authorNote)
        assertEquals(0, c.authorNoteAt)
        assertEquals(0, c.authorNoteEvery)
    }

    @Test
    fun setNoteTrimsAndCaps() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.setAuthorNote(chatId, "  " + "长".repeat(900) + "  ", 2)

        val c = vm.store.chat(chatId)!!
        assertEquals(600, c.authorNote.length)
        assertFalse("首尾空白要去掉", c.authorNote.startsWith(" "))
    }

    @Test
    fun noteDoesNotEnterMessageHistory() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val before = vm.store.chat(chatId)!!.messages.size
        vm.setAuthorNote(chatId, "别推进剧情", 1)

        val c = vm.store.chat(chatId)!!
        assertEquals("注释不能变成一条消息", before, c.messages.size)
        assertFalse(c.messages.any { it.text.contains("别推进剧情") })
    }

    @Test
    fun clearingNoteStopsItAtOnce() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.setAuthorNote(chatId, "别推进剧情", 1)
        vm.setAuthorNote(chatId, "", 0)

        assertTrue(vm.store.chat(chatId)!!.authorNote.isEmpty())
    }

    // ---------- 分叉 ----------

    @Test
    fun forkCarriesTheNoteAndResetsItsStart() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val c = vm.store.chat(chatId)!!
        vm.store.upsertChat(
            c.copy(
                messages = c.messages + listOf(
                    ChatMessage(id = "u1", role = "user", text = "你好", ts = 1),
                    ChatMessage(id = "a1", role = "ai", text = "嗯。", ts = 2)
                )
            )
        )
        vm.setAuthorNote(chatId, "别推进剧情", 3)

        val branch = vm.store.chat(vm.forkChat(chatId, "a1"))!!

        assertEquals("别推进剧情", branch.authorNote)
        assertEquals(3, branch.authorNoteEvery)
        // 分支里已经有一轮玩家发言，起点跟着落到 1，否则「每 3 轮」要等很久才生效
        assertEquals(1, branch.authorNoteAt)
        assertNotNull(vm.authorNoteFor(branch, 2))
    }
}
