package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.MemoryPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 置顶记忆。
 *
 * 记忆池会被「最近 6 条」淘汰、会被折叠进核心记忆，而摘要一定会丢细节。
 * 「她答应过陪我去看海」这种事只能钉住 —— 钉住的每轮必带、不占召回名额、不进摘要。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MemoryPinTest {

    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    private fun mem(i: Int, text: String, pinned: Boolean = false) = MemoryNode(
        id = "m$i", ownerId = "o", chatId = "c", text = text, ts = i.toLong(), pinned = pinned
    )

    private fun filler(i: Int) = mem(i, "第 ${i * 6} 轮：你说「今天天气不错」；她回应「嗯，适合出门」。")

    @Test
    fun pinnedMemorySurvivesTheWindow() {
        // 60 条无关记忆，第 2 条被钉住 —— 按「最近 6 条 + 相关度」它一定被挤出去
        val all = (1..60).map { if (it == 2) mem(it, "她答应过陪我去看海", pinned = true) else filler(it) }

        val picked = MemoryPick.pick(all, "完全无关的一句话")

        assertTrue("钉住的必须每轮都在", picked.any { it.id == "m2" })
    }

    @Test
    fun pinnedDoesNotConsumeTheRecallQuota() {
        val all = (1..60).map { if (it == 2) mem(it, "她答应过陪我去看海", pinned = true) else filler(it) }

        val picked = MemoryPick.pick(all, "今天天气")

        // 12 条名额全给普通记忆，钉住的 1 条是额外带的
        assertEquals(MemoryPick.MAX + 1, picked.size)
    }

    @Test
    fun pinnedIsCappedSoItCannotSwallowTheContext() {
        val all = (1..40).map { mem(it, "钉住的事 $it", pinned = true) }

        val picked = MemoryPick.pick(all, "随便")

        assertTrue(
            "钉住的上限是 ${MemoryPick.MAX_PINNED} 条，超出部分按时间取最近的",
            picked.size <= MemoryPick.MAX_PINNED + MemoryPick.MAX
        )
    }

    @Test
    fun pinnedIsReturnedInTimeOrder() {
        val all = (1..30).map { if (it == 3) mem(it, "钉住", pinned = true) else filler(it) }

        val picked = MemoryPick.pick(all, "无关")

        assertEquals(picked.map { it.ts }, picked.map { it.ts }.sorted())
    }

    @Test
    fun togglingPinPersists() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.store.addMemory(MemoryNode(id = "n1", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "她答应过陪我去看海", ts = 1))

        vm.togglePin("n1")

        assertTrue(vm.store.data.value.memories.first { it.id == "n1" }.pinned)
        assertEquals(1, vm.pinnedCount(saveId))

        vm.togglePin("n1")
        assertFalse(vm.store.data.value.memories.first { it.id == "n1" }.pinned)
    }

    @Test
    fun pinIsRefusedBeyondTheCap() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        repeat(MemoryPick.MAX_PINNED) { i ->
            vm.store.addMemory(MemoryNode(id = "n$i", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "事 $i", ts = i.toLong(), pinned = true))
        }
        vm.store.addMemory(MemoryNode(id = "extra", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "多出来的一条", ts = 999))

        vm.togglePin("extra")

        assertFalse("超上限不该静默钉上", vm.store.data.value.memories.first { it.id == "extra" }.pinned)
    }

    @Test
    fun clearingMemoriesKeepsPinnedOnes() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.store.addMemory(MemoryNode(id = "n1", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "钉住的", ts = 1, pinned = true))
        vm.store.addMemory(MemoryNode(id = "n2", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "普通的", ts = 2))

        vm.clearMemoryFor("c_livia")

        val left = vm.store.data.value.memories.filter { it.saveId == saveId }
        assertEquals(1, left.size)
        assertTrue(left.first().pinned)
    }

    @Test
    fun deletingAnUnsummarizedMemoryDoesNotShrinkTheCounter() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        // 一条钉住 + 三条普通，其中前两条已压进核心记忆
        vm.store.addMemory(MemoryNode(id = "p1", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "钉住", ts = 1, pinned = true))
        (2..4).forEach { i ->
            vm.store.addMemory(MemoryNode(id = "n$i", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "事 $i", ts = i.toLong()))
        }
        vm.store.updateSaveSummary(saveId, "主线", 2)

        // 删的是没压过的第 4 条：计数不能动
        vm.deleteMemory("n4")
        assertEquals(2, vm.store.save(saveId)!!.summarizedCount)

        // 删的是已压过的第 2 条：计数减一
        vm.deleteMemory("n2")
        assertEquals(1, vm.store.save(saveId)!!.summarizedCount)
    }

    @Test
    fun deletingAPinnedMemoryLeavesTheCounterAlone() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.store.addMemory(MemoryNode(id = "p1", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "钉住", ts = 1, pinned = true))
        (2..3).forEach { i ->
            vm.store.addMemory(MemoryNode(id = "n$i", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "事 $i", ts = i.toLong()))
        }
        vm.store.updateSaveSummary(saveId, "主线", 2)

        vm.deleteMemory("p1")

        assertEquals("钉住的不参与摘要，删它不该动计数", 2, vm.store.save(saveId)!!.summarizedCount)
    }

    @Test
    fun pinningAndUnpinningDoesNotLoseSummaryProgress() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        (1..3).forEach { i ->
            vm.store.addMemory(MemoryNode(id = "n$i", ownerId = "c_livia", chatId = chatId, saveId = saveId, text = "事 $i", ts = i.toLong()))
        }
        vm.store.updateSaveSummary(saveId, "主线", 2) // n1 n2 已压，n3 未压

        // 钉住一条已压过的记忆：它退出摘要队列，计数减一，但 n3 不能因此被当成已压
        vm.togglePin("n1")
        val pinned = vm.store.save(saveId)!!
        assertEquals(1, pinned.summarizedCount)
        assertFalse(vm.store.data.value.memories.first { it.id == "n3" }.summarized)

        // 取消钉住：带着原标记回来，计数恢复，n3 仍然待压
        vm.togglePin("n1")
        val back = vm.store.save(saveId)!!
        assertEquals(2, back.summarizedCount)
        assertTrue(vm.store.data.value.memories.first { it.id == "n1" }.summarized)
        assertFalse(vm.store.data.value.memories.first { it.id == "n3" }.summarized)
    }

    @Test
    fun hidingTurnThatHitCoreDropsAutoEventsButKeepsManual() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        val msg = com.airoleplay.app.data.ChatMessage(id = "u1", role = "user", text = "不对，是蓝色", ts = 1)
        vm.store.addMemory(
            MemoryNode(
                id = "n1", ownerId = "c_livia", chatId = chatId, saveId = saveId,
                text = "第 2 轮：你说「不对，是蓝色」；她回应「好吧」。", ts = 1, sourceIds = listOf("u1")
            )
        )
        vm.store.updateSaveSummary(
            saveId, "你们争论过她眼睛的颜色。", 1,
            keyEvents = listOf(
                com.airoleplay.app.data.KeyEvent(id = "ev_auto", text = "你们争论了她的眼睛颜色", ts = 1, manual = false),
                com.airoleplay.app.data.KeyEvent(id = "ev_manual", text = "她答应周末去看海", ts = 2, manual = true)
            )
        )

        vm.store.dropMemoriesOf(listOf(msg))

        val save = vm.store.save(saveId)!!
        assertEquals("摘要含被隐藏内容，必须整段作废", "", save.summary)
        assertEquals(0, save.summarizedCount)
        assertEquals("自动事件是派生内容，跟摘要一起清掉", listOf("ev_manual"), save.keyEvents.map { it.id })
        assertTrue(vm.store.data.value.memories.isEmpty())
    }
}
