package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.data.SummaryConfig
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 「替我说」走一遍真实链路：提示词带人设 → 模型回台词 → 清洗 → 回填。
 *
 * 最关键的断言不是文案，而是**没有发出去**：替写只是把话放进输入框，
 * 会话里不能多一条消息。这一点如果错了，用户会以为自己在跟一个自动回复的机器人聊天。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class SuggestTest {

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
        vm.saveSummaryConfig(SummaryConfig(enabled = false))
        vm.saveProfile(PlayerProfile(name = "阿澈", persona = "嘴硬心软，说话短"))
        chatId = vm.startChat("c_livia", "莉薇娅")
        vm.store.upsertChat(
            vm.store.chat(chatId)!!.copy(
                messages = listOf(
                    ChatMessage(id = "u1", role = "user", text = "我回来了。", ts = 1),
                    ChatMessage(id = "a1", role = "ai", text = "「门没锁。」她头也没抬。", ts = 2)
                )
            )
        )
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
    fun `替写只回填不发送且清洗掉角色抢写`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(frame("“那我把灯留着。”") + frame("\n莉娅：随你。") + "data: [DONE]\n\n")
        )
        var got: String? = null
        vm.suggestPlayerLine(chatId) { got = it }
        assertTrue("没有回调", pumpUntil { got != null })
        assertEquals("那我把灯留着。", got)

        val msgs = vm.store.chat(chatId)!!.messages
        assertEquals("替写不能往会话里加消息", 2, msgs.size)

        val req = server.takeRequest()
        val body = req.body.readUtf8()
        assertTrue("提示词要带玩家名字", body.contains("阿澈"))
        assertTrue("提示词要带写作任务", body.contains("写作任务"))
        assertTrue("要用角色卡的人设", body.contains("莉薇娅"))
    }

    @Test
    fun `模型失败时给一句可读的提示`() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        vm.suggestPlayerLine(chatId) { }
        assertTrue("没有收尾", pumpUntil { !vm.suggesting })
        assertNotNull(vm.banner)
        assertTrue(vm.banner!!.contains("没替你想出来"))
        assertEquals(2, vm.store.chat(chatId)!!.messages.size)
    }

    @Test
    fun `连点只发一次请求`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(frame("好。") + "data: [DONE]\n\n")
        )
        vm.suggestPlayerLine(chatId) { }
        vm.suggestPlayerLine(chatId) { }
        assertTrue("没有收尾", pumpUntil { !vm.suggesting })
        assertEquals("第二个请求应该被 suggesting 拦住", 1, server.requestCount)
    }
}
