package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class FlowTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList()) }
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-4o",
                format = "openai"
            )
        )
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

    @Test
    fun fullTurn() {
        val reply = "<state>{\"m\":6,\"d\":3,\"de\":0,\"shame\":-1,\"scene\":\"星港 · 观星台\"," +
            "\"thought\":\"他今天不太一样。\",\"reason\":\"你露出了疲惫\"}</state>\n" +
            "*她放下手里的星图。*\n「坐下。别站着说话。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        val before = vm.store.save(saveId)!!.state
        vm.sendMessage("今天好累，能陪我说说话吗？")
        assertTrue("生成未结束", pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        assertEquals(3, chat.messages.size)
        val last = chat.messages.last()
        assertNotNull(last.card)
        assertTrue(last.text.contains("坐下"))
        // 进度写在存档里
        val after = vm.store.save(saveId)!!.state
        assertEquals(before.m + 6, after.m)
        assertEquals(before.d + 3, after.d)
        assertEquals("星港 · 观星台", after.scene)
        // 模板的初始状态一个字节都不许动 —— 这是模板不再泄露存档的根
        assertEquals(before, vm.store.character("c_livia")!!.state)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        val bodyText = request.body.readUtf8()
        listOf("【角色描述】", "【角色设定】", "【当前状态值】", "[m] 心情", "[shame] 羞耻度", "【世界模板】", "【输出格式】")
            .forEach { assertTrue("prompt missing $it", bodyText.contains(it)) }

        val reloaded = AppViewModel(ApplicationProvider.getApplicationContext())
        assertEquals(3, reloaded.store.chat(chatId)?.messages?.size)
        assertEquals(before.m + 6, reloaded.store.save(saveId)!!.state.m)
    }

    @Test
    fun groupTurn() {
        val reply = "<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0,\"reason\":\"气氛缓和\"}</state>\n" +
            "莉薇娅：先把湿外套脱了。\n沈夜：热水在炉子上，自己倒。"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("g_nightboat", "夜航船")
        vm.sendMessage("@莉薇娅 @沈夜 外面雨太大了")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        val ai = chat.messages.filter { it.role == "ai" }.drop(1) // 第一条是开场白
        assertEquals(2, ai.size)
        assertTrue(ai.any { it.speakerName == "莉薇娅" && it.text.contains("湿外套") })
        assertTrue(ai.any { it.speakerName == "沈夜" && it.text.contains("热水") })
        assertNotNull(ai.last().card)
        assertTrue(ai.dropLast(1).all { it.card == null })

        val bodyText = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(bodyText.contains("本轮只让 莉薇娅、沈夜 回应"))
    }

    @Test
    fun claudeTurn() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("").toString().trimEnd('/'),
                key = "sk-ant",
                model = "claude-sonnet-4-5",
                format = "claude"
            )
        )
        val payload = buildJsonObject {
            put("type", "content_block_delta")
            put("delta", buildJsonObject {
                put("type", "text_delta")
                put("text", "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」")
            })
        }.toString()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("event: content_block_delta\ndata: $payload\n\ndata: [DONE]\n\n")
        )

        val chatId = vm.startChat("c_shenye", "沈夜")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        assertTrue(chat.messages.last().text.contains("嗯"))
        val req = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/messages", req.path)
        assertEquals("sk-ant", req.getHeader("x-api-key"))
        val bodyText = req.body.readUtf8()
        assertTrue(bodyText.contains("\"system\""))
        assertTrue(bodyText.contains("\"stream\":true"))
    }

    /** 网关把 UTF-8 当 cp1252 解码时，正文和状态字段都会变成 å¥¹æŠ¬ 这种形态。 */
    private fun mojibake(original: String): String =
        String(original.toByteArray(Charsets.UTF_8), charset("windows-1252"))

    @Test
    fun repairsMojibakeFromGateway() {
        val origin = "她抬了下眼，什么都没说。"
        val broken = mojibake(origin)
        val thought = mojibake("他今天有点怪。")
        val reply = "<state>{\"m\":-5,\"d\":0,\"de\":0,\"shame\":8," +
            "\"scene\":\"$broken\",\"thought\":\"$thought\",\"reason\":\"$broken\"}</state>\n$broken"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("我走了")
        assertTrue(pumpUntil { !vm.generating })

        val last = vm.store.chat(chatId)!!.messages.last()
        assertEquals("正文应被还原", origin, last.text)
        val card = last.card!!
        assertEquals("状态理由应被还原", origin, card.reason)
        assertEquals("场景应被还原", origin, card.scene)
        assertEquals("内心应被还原", "他今天有点怪。", card.thought)
        assertEquals(-5, card.dm)

        // 下一轮发给模型的历史里不能再出现乱码，否则会自我强化
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」"))
        )
        vm.sendMessage("嗯？")
        assertTrue(pumpUntil { !vm.generating })

        server.takeRequest(2, TimeUnit.SECONDS)
        val second = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("历史里应含正常中文", second.contains("她抬了下眼"))
        assertFalse("历史里不该含拉丁乱码", second.contains("å¥¹"))
    }

    @Test
    fun retryReplacesFailedMessage() {        server.enqueue(MockResponse().setResponseCode(500).setBody("{\"error\":\"boom\"}"))
        val chatId = vm.startChat("c_alan", "阿岚")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })
        val failed = vm.store.chat(chatId)!!.messages.last()
        assertTrue(failed.failed)

        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0}</state>\n「在。」"))
        )
        vm.retryLast()
        assertTrue(pumpUntil { !vm.generating })
        val chat = vm.store.chat(chatId)!!
        assertEquals(0, chat.messages.count { it.failed })
        assertTrue(chat.messages.last().text.contains("在"))
        assertEquals(3, chat.messages.size)
    }

    /** 补充设定不是「开场白附赠」，而是每一轮都要重新拼进 system prompt。 */
    @Test
    fun supplementRidesAlongOnEveryTurn() {
        val reply = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val c = vm.store.character("c_livia")!!
        vm.store.upsertCharacter(c.copy(supplement = "她其实怕水，别写她游泳。"))

        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("去海边吧")
        assertTrue(pumpUntil { !vm.generating })
        vm.sendMessage("那算了，回去")
        assertTrue(pumpUntil { !vm.generating })

        repeat(2) { round ->
            val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue("第 ${round + 1} 轮 prompt 缺【补充设定】", body.contains("【补充设定】"))
            assertTrue("第 ${round + 1} 轮丢了补充设定的正文", body.contains("她其实怕水，别写她游泳。"))
            assertTrue("补充设定应排在表演要求之前", body.indexOf("【补充设定】") < body.indexOf("【表演要求】"))
        }
    }

    /** 旁白规则必须真的进了发给模型的请求体，而不是只存在于 Prompt.build 里。 */
    @Test
    fun narrationRuleReachesTheModel() {
        val reply = "<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}</state>\n「回来了。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("（推门进来，外套还在滴水）我回来了")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("请求体里没有旁白规则", body.contains("圆括号（）里的内容一律是旁白"))
        assertTrue("编号应顺延到 3", body.contains("3. 回复 2-5 句"))
    }
}
