package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.domain.StoryCalendar
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 按日期召回记忆的端到端链路：真 ViewModel + 假模型服务。
 *
 * 钉住的是「玩家说昨天 / 具体日期 → 请求体里的【对话记忆】真的带回了那天的记忆，
 * 并且带日期戳」，而不只是 MemoryPick / Prompt 单独正确。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MemoryDateFlowTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel
    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-4o",
                format = "openai"
            )
        )
        vm.saveSummaryConfig(SummaryConfig(enabled = false))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sseOf(content: String): String {
        val payload = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("delta", buildJsonObject { put("content", content) })
                })
            })
        }.toString()
        return "data: $payload\n\ndata: [DONE]\n\n"
    }

    private fun pumpUntil(timeoutMs: Long = 8000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return true
            Thread.sleep(30)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return cond()
    }

    private fun fillMemories(saveId: String?, dayOfTarget: Int, targetText: String) {
        // 30 条：目标日在很前面，其余都在第 10 天，保证只能靠日期召回
        for (i in 1..30) {
            val text = if (i == 4) targetText else "第 ${i * 6} 轮：你说「今天天气不错」；她回应「嗯，适合出门」。"
            vm.store.addMemory(
                MemoryNode(
                    id = "m$i", ownerId = "c_livia", chatId = "any", saveId = saveId,
                    text = text, day = if (i == 4) dayOfTarget else 10, ts = i.toLong()
                )
            )
        }
    }

    @Test
    fun yesterdayRecallReachesPromptWithDateStamp() {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf("那家书店啊，我当然记得。")))
        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.setCalendarStart(chatId, anchor)
        vm.setClock(chatId, 10, 12 * 60)   // 今天是第 10 天，昨天=第 9 天
        fillMemories(vm.store.chat(chatId)!!.saveId, dayOfTarget = 9, targetText = "第 9 天：你说「那家旧书店」；她回应「嗯，挺安静」。")

        vm.sendMessage("昨天那家店叫什么？")
        assertTrue("生成未结束", pumpUntil { !vm.generating })
        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(body.contains("【对话记忆】"))
        assertTrue("昨天（第 9 天）的记忆应带日期戳进提示词",
            body.contains("- 2024-12-29 周日 · 第 9 天｜第 9 天：你说「那家旧书店」"))
    }

    @Test
    fun concreteDateRecallReachesPromptWithDateStamp() {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf("那把伞还在门口挂着。")))
        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.setCalendarStart(chatId, anchor)
        vm.setClock(chatId, 10, 12 * 60)   // 今天是第 10 天，昨天=第 9 天
        fillMemories(vm.store.chat(chatId)!!.saveId, dayOfTarget = 3, targetText = "第 3 天：你说「买了蓝色雨伞」；她回应「记得」。")

        vm.sendMessage("12月23日那天的伞呢？")
        assertTrue("生成未结束", pumpUntil { !vm.generating })
        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("12月23日（第 3 天）的记忆应被带回",
            body.contains("- 2024-12-23 周一 · 第 3 天｜第 3 天：你说「买了蓝色雨伞」"))
    }
}
