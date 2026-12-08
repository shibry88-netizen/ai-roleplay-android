package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.SummaryConfig
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 端到端复现「token 花了、界面什么都没有」。
 *
 * 走真实的 LlmClient + MockWebServer，验的是整条链路：
 * 半路断流时已经收到的字要留下，一个字都没收到时要有可点重试的说明。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class SilentReplyTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel
    private lateinit var chatId: String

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
        // 关掉摘要：否则攒够轮数会多发一个请求，把 enqueue 队列打乱
        vm.saveSummaryConfig(SummaryConfig(enabled = false))
        chatId = vm.startChat("c_livia", "莉薇娅")
    }

    @After
    fun tearDown() {
        server.shutdown()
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

    private fun frame(content: String) =
        """data: {"choices":[{"delta":{"content":"$content"}}]}""" + "\n\n"

    @Test
    fun `写到一半断流时已经收到的字要留下`() {
        // 第一帧是真内容，后面塞垃圾把断点推到它之后
        val body = frame("她把杯子放下，抬眼看你。") + "x".repeat(4000)
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(body)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        vm.sendMessage("在吗")
        assertTrue("这一轮没结束", pumpUntil { !vm.generating })

        val msgs = vm.store.chat(chatId)!!.messages
        assertTrue("半截正文必须留住", msgs.any { it.partial && it.text.contains("把杯子放下") })
        assertFalse("已经写出来的内容不该再被当成空回复", msgs.any { it.failed })
    }

    @Test
    fun `一个字都没收到时留一条能点重试的说明`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: [DONE]\n\n")
        )

        vm.sendMessage("在吗")
        assertTrue("这一轮没结束", pumpUntil { !vm.generating })

        val last = vm.store.chat(chatId)!!.messages.last()
        assertTrue("不能静默吞掉", last.failed)
        assertTrue("要说清是空回复", last.text.contains("空内容"))
    }

    @Test
    fun `网关把错误塞进 200 的流里要显示原因`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("""data: {"error":{"message":"insufficient quota"}}""" + "\n\n")
        )

        vm.sendMessage("在吗")
        assertTrue("这一轮没结束", pumpUntil { !vm.generating })

        val last = vm.store.chat(chatId)!!.messages.last()
        assertTrue(last.failed)
        assertTrue("错误原文要带出来", last.text.contains("insufficient quota"))
    }

    @Test
    fun `发过一轮之后能查到这一轮的真实构成`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(frame("<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>她点了点头。"))
        )

        vm.sendMessage("在吗")
        assertTrue("这一轮没结束", pumpUntil { !vm.generating })

        val report = vm.contextReports[chatId]
        assertTrue("发过请求就必须有构成快照", report != null)
        val r = report!!
        assertTrue("总字数要大于零", r.totalChars > 0)
        assertTrue("本条消息必须单独成块", r.parts.any { it.name == "本条消息" })
        assertTrue("系统提示要按段落切开", r.parts.any { it.name == "人设与设定" })
        assertTrue("上限来自模型目录", r.contextTokens > 0)
        assertTrue("占比要在合理区间", r.percent in 1..100)
    }

}
