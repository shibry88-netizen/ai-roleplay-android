package com.airoleplay.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.net.LocalImageClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Base64

/**
 * 本地出图流的「断在半路」回归。
 *
 * 真机上报过 `unexpected end of stream on http://192.168.x.x:8081/...`。
 * 这个错误有两个完全不同的来源，处理方式也必须不同：
 *
 *  1. 一条进度都没收到就断——连接级故障（复用到死连接、对面还没加载模型），
 *     换条新连接重发一次几乎一定成功，且不浪费推理；
 *  2. 已经出了 progress 再断——对面推理到一半崩了，重试只会白等，
 *     要把真实原因（锁屏/内存不足）报给用户。
 *
 * 还有一种最冤的：图已经完整收到，只是流末尾少了个 chunked 终止块。
 * 这里明确要求它当成功处理。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LocalStreamTest {

    private lateinit var server: MockWebServer

    /** 只验证「原样返回」，所以给最小的 JPEG 头就够了，不需要真能解码。 */
    private val jpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0xFF.toByte(), 0xD9.toByte()
    )
    private val b64: String = Base64.getEncoder().encodeToString(jpeg)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun cfg() = ImageConfig(
        backend = "local",
        localBase = server.url("/").toString().trimEnd('/'),
        localSize = 512,
        localSteps = 20
    )

    private fun completeBody() =
        """data: {"type":"complete","image":"$b64","format":"jpeg","width":0,"height":0,"channels":0}""" +
            "\n\n"

    @Test
    fun `图已收到但流没规范收尾时照样出图`() = runBlocking {
        // complete 放在最前面，后面用填充把「一半」的位置推到图之后
        val body = completeBody() + "x".repeat(4000)
        server.enqueue(
            MockResponse().setBody(body)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        val bytes = LocalImageClient().generate(cfg(), "1girl")

        assertArrayEquals(jpeg, bytes)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `连接被对面掐掉时换新连接重发一次`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setBody(completeBody()))

        val bytes = LocalImageClient().generate(cfg(), "1girl")

        assertArrayEquals(jpeg, bytes)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `已经出了进度再断流不重试`() {
        val body = """data: {"type":"progress","step":1,"total":20}""" + "\n\n" + "x".repeat(4000)
        server.enqueue(
            MockResponse().setBody(body)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        val e = runCatching { runBlocking { LocalImageClient().generate(cfg(), "1girl") } }
            .exceptionOrNull()

        assertTrue(e is IOException)
        // 对面已经在推理了，重发等于让手机白算一遍——只发了一次请求才算对
        assertEquals(1, server.requestCount)
        // 提示要指向真实原因，而不是「网络异常」
        assertTrue(e!!.message!!.contains("生成到一半"))
    }

    @Test
    fun `对面明确报错时原样抛出且不重试`() {
        server.enqueue(
            MockResponse().setBody("""data: {"type":"error","message":"模型没加载"}""" + "\n\n")
        )

        val e = runCatching { runBlocking { LocalImageClient().generate(cfg(), "1girl") } }
            .exceptionOrNull()

        assertTrue(e is IOException)
        assertTrue(e!!.message!!.contains("模型没加载"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `进度事件按步回调给界面`() = runBlocking {
        val body = buildString {
            append("""data: {"type":"progress","step":1,"total_steps":4}""" + "\n\n")
            append("""data: {"type":"progress","step":2,"total_steps":4}""" + "\n\n")
            // 首步偶尔重复推送，界面要能接受（不报错、不倒退成负数）
            append("""data: {"type":"progress","step":2,"total_steps":4}""" + "\n\n")
            append("""data: {"type":"progress","step":4,"total_steps":4}""" + "\n\n")
            append(completeBody())
        }
        server.enqueue(MockResponse().setBody(body))

        val seen = mutableListOf<Pair<Int, Int>>()
        val bytes = LocalImageClient().generate(cfg(), "1girl") { step, total -> seen += step to total }

        assertArrayEquals(jpeg, bytes)
        assertEquals(listOf(1 to 4, 2 to 4, 2 to 4, 4 to 4), seen)
    }

    @Test
    fun `老版本只给 total 字段也能算进度`() = runBlocking {
        val body = """data: {"type":"progress","step":3,"total":10}""" + "\n\n" + completeBody()
        server.enqueue(MockResponse().setBody(body))

        val seen = mutableListOf<Pair<Int, Int>>()
        LocalImageClient().generate(cfg(), "1girl") { step, total -> seen += step to total }

        assertEquals(listOf(3 to 10), seen)
    }
}
