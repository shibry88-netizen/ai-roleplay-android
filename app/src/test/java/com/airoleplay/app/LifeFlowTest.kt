package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.DateBook
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 角色生活的端到端接线：真 ViewModel + 真存档 + 假模型服务。
 *
 * 要证明的是「真接上了」而不是纯函数各自正确：
 *  - 第一轮提示词里同时出现亲密度与「她自己的事」，并带「主动提起」的强提示；
 *  - 她主动提过一次后，存档记住当天已提，第二轮降为「不要每轮重复」；
 *  - 回复落盘时日程本身不丢。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LifeFlowTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList()) }
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-4o",
                format = "openai"
            )
        )
        vm.saveSummaryConfig(SummaryConfig(enabled = false))
        vm.saveLifeConfig(com.airoleplay.app.data.LifeConfig(incidentsEnabled = false, agendaEnabled = true))
    }

    @After
    fun tearDown() {
        vm.saveLifeConfig(com.airoleplay.app.data.LifeConfig())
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

    @Test
    fun agendaAndIntimacyReachPromptAndNoticePersists() {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf("今天下午我得去办点事，晚点再聊。")))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf("嗯，刚忙完。")))

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!

        vm.sendMessage("在忙吗？")
        assertTrue("第一轮未结束", pumpUntil { !vm.generating })

        val firstBody = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(firstBody.contains("【亲密程度】"))
        assertTrue(firstBody.contains("Lv."))
        assertTrue(firstBody.contains("【她自己的事】（莉薇娅 自己的生活安排，不是和玩家的约定）"))
        assertTrue(firstBody.contains("今天："))
        assertTrue(firstBody.contains("主动地提起其中一件"))
        assertTrue(firstBody.contains("不要每轮重复提起").not())

        val save1 = vm.store.save(saveId)!!
        assertEquals(1, save1.agendaFrom)
        assertEquals(save1.day + AgendaBook.WINDOW - 1, save1.agendaThrough)
        assertTrue(AgendaBook.today(save1.agenda, save1.day).isNotEmpty())
        assertEquals(save1.day, save1.agendaNoticedDay)

        vm.sendMessage("忙完了吗？")
        assertTrue("第二轮未结束", pumpUntil { !vm.generating })
        val secondBody = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(secondBody.contains("【她自己的事】"))
        assertTrue(secondBody.contains("不要每轮重复提起"))
        assertTrue(secondBody.contains("主动地提起其中一件").not())

        // 两轮之后日程仍在，没有被提交逻辑覆盖掉
        val save2 = vm.store.save(saveId)!!
        assertTrue(AgendaBook.today(save2.agenda, save2.day).isNotEmpty())
        assertEquals(save1.agenda.size, save2.agenda.size)
    }

    @Test
    fun specialDateReplacesAgendaAndReachesPrompt() {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf("今天是我的生日，你居然还记得。")))
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        // 第 1 天 = 2024-12-21；生日 12 月 21 日，落到今天
        val anchor = com.airoleplay.app.domain.StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))
        vm.setCalendarStart(chatId, anchor)
        vm.addDateEntry(
            chatId, "她的生日", DateBook.KIND_BIRTHDAY,
            DateBook.REPEAT_YEARLY_SOLAR, 12, 21, null, 0
        )

        vm.sendMessage("今天过得怎么样？")
        assertTrue("生成未结束", pumpUntil { !vm.generating })
        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(body.contains("【日子】"))
        assertTrue(body.contains("今天（12月21日 周六，农历冬月廿一）"))
        assertTrue(body.contains("[生日] 她的生日"))
        assertTrue(body.contains("[节气] 冬至"))
        assertTrue(body.contains("【她自己的事】（莉薇娅 自己的生活安排，不是和玩家的约定）"))
        assertTrue(body.contains("今天是她的生日，想留出时间好好过"))

        val save = vm.store.save(saveId)!!
        assertEquals(1, save.dateEntries.size)
        val todayAgenda = AgendaBook.today(save.agenda, 1)
        assertTrue(todayAgenda.any { it.text.contains("今天是她的生日") && !it.manual })
        assertTrue(todayAgenda.none { it.id == "ag_1_0" })
    }
}
