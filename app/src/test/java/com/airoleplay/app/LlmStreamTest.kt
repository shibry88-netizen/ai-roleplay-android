package com.airoleplay.app

import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.net.LlmClient
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * 流式解析的「看得见」回归。
 *
 * 真机上出现过「token 扣了、界面一个字没有」。查下来不是模型没回，是回了但客户端
 * 认不出来：网关用 `message.content` 补帧、`content` 是数组、错误塞在 200 的流里、
 * 或者推理模型把整轮预算烧在 thinking 上。这些以前全部被当成「没有 delta」静默丢掉。
 */
class LlmStreamTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun cfg() = ApiConfig(
        base = server.url("/").toString().trimEnd('/'),
        key = "sk-test",
        model = "gpt-4o-mini",
        format = "openai"
    )

    private fun sse(vararg frames: String) = MockResponse().setBody(
        frames.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"
    )

    private fun collect(body: MockResponse): Result<List<String>> {
        server.enqueue(body)
        return runCatching {
            runBlocking {
                val out = mutableListOf<String>()
                LlmClient().stream(cfg(), "sys", emptyList(), "hi") { out += it }
                out
            }
        }
    }

    @Test
    fun `普通 delta 正常吐出`() {
        val frames = collect(
            sse(
                """{"choices":[{"delta":{"content":"她"}}]}""",
                """{"choices":[{"delta":{"content":"笑了"}}]}"""
            )
        )
        assertEquals(listOf("她", "笑了"), frames.getOrThrow())
    }

    @Test
    fun `网关用 message content 补一帧时也能收到`() {
        val frames = collect(
            sse("""{"choices":[{"message":{"content":"整段正文"}}]}""")
        )
        assertEquals(listOf("整段正文"), frames.getOrThrow())
    }

    @Test
    fun `content 是多模态数组时拼起来`() {
        val frames = collect(
            sse("""{"choices":[{"delta":{"content":[{"type":"text","text":"第一段"},{"type":"text","text":"第二段"}]}}]}""")
        )
        assertEquals(listOf("第一段第二段"), frames.getOrThrow())
    }

    @Test
    fun `老式 text 字段也能收到`() {
        val frames = collect(sse("""{"choices":[{"text":"补全文本"}]}"""))
        assertEquals(listOf("补全文本"), frames.getOrThrow())
    }

    @Test
    fun `200 里塞 error 要抛出来而不是当空回复`() {
        val r = collect(sse("""{"error":{"message":"insufficient quota"}}"""))
        val e = r.exceptionOrNull()
        assertTrue(e is IOException)
        assertTrue(e!!.message!!.contains("insufficient quota"))
    }

    @Test
    fun `只思考不出字时说明原因`() {
        val r = collect(
            sse(
                """{"choices":[{"delta":{"reasoning_content":"先想一下"}}]}""",
                """{"choices":[{"delta":{"reasoning_content":"再想一下"},"finish_reason":"length"}]}"""
            )
        )
        val e = r.exceptionOrNull()
        assertTrue(e is IOException)
        assertTrue("要指出是思考吃掉了预算", e!!.message!!.contains("思考"))
    }

    @Test
    fun `一个字都没有时不能静默结束`() {
        val r = collect(sse("""{"choices":[{"delta":{}}]}"""))
        val e = r.exceptionOrNull()
        assertTrue(e is IOException)
        assertTrue(e!!.message!!.contains("空内容"))
    }

    @Test
    fun `内容审核拦截要说人话`() {
        val r = collect(sse("""{"choices":[{"delta":{},"finish_reason":"content_filter"}]}"""))
        val e = r.exceptionOrNull()
        assertTrue(e!!.message!!.contains("审核"))
    }

    @Test
    fun `error 为 null 的帧不该被当成错误`() {
        val frames = collect(
            sse(
                """{"error":null,"choices":[{"delta":{"content":"正常"}}]}"""
            )
        )
        assertEquals(listOf("正常"), frames.getOrThrow())
    }

    @Test
    fun `断流前收到的帧仍然要吐出来`() {
        val body = """data: {"choices":[{"delta":{"content":"半句话"}}]}""" + "\n\n" + "x".repeat(4000)
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(body)
                .setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        val got = mutableListOf<String>()
        val e = runCatching {
            runBlocking { LlmClient().stream(cfg(), "sys", emptyList(), "hi") { got += it } }
        }.exceptionOrNull()
        assertTrue("已经收到的帧不能丢", got.contains("半句话"))
    }
}
