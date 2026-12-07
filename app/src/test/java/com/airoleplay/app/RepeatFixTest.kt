package com.airoleplay.app

import android.util.Base64
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.LocationPick
import com.airoleplay.app.domain.PlanBook
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.net.LocalImageClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException

/**
 * 剧情原地打转的三条修复 + 本地出图链路。
 *
 * 每个用例都对应一个真实发生过的现象，不是为覆盖率写的：
 * 旁白换场被当成「她不知道」、计划永远挂在明天、scene 停在旧地点。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class RepeatFixTest {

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

    // ── ① 旁白分级 ──────────────────────────────────────────

    @Test
    fun `换场的旁白标成场外事实`() {
        val out = Prompt.annotateUser("（东西全部搬到新家了）走吧，去吃药膳鸡")
        assertEquals("（旁白·场外事实：东西全部搬到新家了）走吧，去吃药膳鸡", out)
    }

    @Test
    fun `背着她做的事仍然无从得知`() {
        // 同时含「趁」和「搬到」，隐蔽性优先，不能被当成她看见的事实
        val out = Prompt.annotateUser("（趁她没发现，我把东西搬到了新家）")
        assertEquals("（旁白·她无从得知：趁她没发现，我把东西搬到了新家）", out)
    }

    @Test
    fun `普通旁白维持原样`() {
        assertEquals("（旁白·非对白：她笑了笑）", Prompt.annotateUser("（她笑了笑）"))
        assertEquals("（旁白·非对白：客厅很乱）", Prompt.annotateUser("（客厅很乱）"))
    }

    @Test
    fun `换场加心理活动仍算场外事实`() {
        // 「假装」在心理词表里，但整句的重点是搬进新家。
        // 判成「她无从得知」会把场景推进一起吞掉，等于原 bug 复现。
        assertTrue(Prompt.annotateUser("（搬进新家，她假装高兴）").contains("场外事实"))
        assertTrue(Prompt.annotateUser("（天黑了，她心里发慌）").contains("场外事实"))
    }

    @Test
    fun `没有换场的心理活动仍判无从得知`() {
        assertTrue(Prompt.annotateUser("（她心里想着别人）").contains("她无从得知"))
    }

    // ── ② 计划完成态 ────────────────────────────────────────

    private val moving = listOf(Plan(id = "p1", text = "搬家", dueDay = 5, createdDay = 4))

    @Test
    fun `完成态摘掉卡片`() {
        val (rest, done) = PlanBook.complete(moving, "搬家")
        assertTrue(rest.isEmpty())
        assertEquals(1, done.size)
    }

    @Test
    fun `完成态认得换个说法的同一件事`() {
        // 模型常把「搬家」写成「把家搬完」，精确相等会漏，卡片留着继续污染下一轮
        val (rest, done) = PlanBook.complete(moving, "把家搬完")
        assertTrue(rest.isEmpty())
        assertEquals("搬家", done.first().text)
    }

    @Test
    fun `完成态不误伤别的事`() {
        val (rest, done) = PlanBook.complete(moving, "去吃饭")
        assertEquals(1, rest.size)
        assertTrue(done.isEmpty())
    }

    @Test
    fun `从这句话里认出搬家做完了`() {
        val hit = PlanBook.doneFrom("（东西全部搬到新家了）走吧，去吃药膳鸡", moving)
        assertEquals("搬家", hit?.text)
    }

    @Test
    fun `明天才搬不算做完`() {
        // 没有「了 / 已经」，不能提前摘卡，否则她再也不提这件事
        assertNull(PlanBook.doneFrom("（明天搬到新家）", moving))
    }

    @Test
    fun `差点搬完不算做完`() {
        assertNull(PlanBook.doneFrom("（我差点就搬完了）", moving))
        assertNull(PlanBook.doneFrom("（还没搬完）", moving))
    }

    @Test
    fun `形近但不同的事不会被顺手摘掉`() {
        // 「收拾房间」和「收拾完了」共享两个字，正好一半。
        // 用 >= 0.5 会误摘，还没做完的事就被记成做完了。
        val plans = listOf(Plan(id = "p2", text = "收拾房间", dueDay = 4, createdDay = 3))
        val (rest, done) = PlanBook.complete(plans, "收拾完了")
        assertEquals(1, rest.size)
        assertTrue(done.isEmpty())
    }

    @Test
    fun `长句里夹带计划关键词不算同一件事`() {
        // 「搬家工具买好了」共享「搬家」两个字，但说的不是搬家这件事
        val (rest, done) = PlanBook.complete(moving, "搬家工具买好了")
        assertEquals(1, rest.size)
        assertTrue(done.isEmpty())
    }

    // ── ③ 位移动词刷新场景 ──────────────────────────────────

    @Test
    fun `位移旁白能抽出地点`() {
        assertEquals("新家", LocationPick.from("（东西全部搬到新家了）"))
        assertEquals("客厅", LocationPick.from("（走进客厅）"))
        assertEquals("车站", LocationPick.from("（到了车站）"))
        // 最常见却最容易漏的换场说法
        assertEquals("家", LocationPick.from("（回到家）"))
        assertEquals("家", LocationPick.from("（到家了）"))
        assertEquals("房间", LocationPick.from("（上楼回房间）"))
    }

    @Test
    fun `只描述现状不换场就不动 scene`() {
        assertNull(LocationPick.from("（客厅很乱）"))
        assertNull(LocationPick.from("（我出门了）"))
        assertNull(LocationPick.from("（她笑了笑）"))
    }

    // ── ④ LocalDream ────────────────────────────────────────

    private fun cfg() = ImageConfig(
        backend = "local",
        localBase = server.url("/").toString().trimEnd('/')
    )

    @Test
    fun `解析 SSE 拿到图片`() = runBlocking {
        val raw = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val b64 = Base64.encodeToString(raw, Base64.NO_WRAP)
        val sse = "event: progress\ndata: {\"type\":\"progress\",\"step\":1,\"total_steps\":8}\n\n" +
            "event: complete\ndata: {\"type\":\"complete\",\"image\":\"$b64\",\"format\":\"jpeg\"}\n\n"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse))

        val bytes = LocalImageClient().generate(cfg(), "best quality, anime, 1girl")
        assertArrayEquals(raw, bytes)

        val sent = server.takeRequest().body.readUtf8()
        // output_format 必须带：不带会走 raw 裸像素，base64 解不出图
        assertTrue(sent, sent.contains("\"output_format\":\"jpeg\""))
        assertTrue(sent, sent.contains("\"width\":512"))
    }

    @Test
    fun `服务没加载模型时报清楚`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("model not loaded"))
        val e = runCatching { LocalImageClient().generate(cfg(), "1girl") }.exceptionOrNull()
        assertTrue(e is IOException)
        assertTrue(e?.message.orEmpty().contains("模型"))
    }

    @Test
    fun `探活走 POST tokenize 而不是不存在的 health`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"count":1,"max_length":77,"overflow_offset":-1}""")
        )
        val p = LocalImageClient().probe(cfg())
        assertTrue(p.detail, p.ok)
        // 77 这个数字同时证明对面是 LocalDream：别的服务不会回 max_length
        assertTrue(p.detail, p.detail.contains("77"))

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/tokenize", req.path)
    }

    @Test
    fun `探活分得清端口没开`() = runBlocking {
        val dead = ImageConfig(backend = "local", localBase = "http://127.0.0.1:1")
        val p = LocalImageClient().probe(dead)
        assertTrue(!p.ok)
        assertTrue(p.detail, p.detail.contains("8081") || p.detail.contains("连不上"))
    }

    @Test
    fun `raw 裸像素的通道顺序别搞反`() {
        // 2×1：左红右蓝。RGB 顺序错了这两个断言都会红
        val rgb = byteArrayOf(0xFF.toByte(), 0, 0, 0, 0, 0xFF.toByte())
        val px = LocalImageClient().rgbToPixels(rgb, 2, 1)
        assertEquals(0xFFFF0000.toInt(), px[0])
        assertEquals(0xFF0000FF.toInt(), px[1])
    }

    @Test
    fun `raw 长度不对要报错而不是塞给 BitmapFactory`() = runBlocking {
        val b64 = Base64.encodeToString(ByteArray(10), Base64.NO_WRAP)
        val sse = "data: {\"type\":\"complete\",\"image\":\"$b64\",\"format\":\"raw\"," +
            "\"width\":512,\"height\":512,\"channels\":3}\n\n"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse))

        val e = runCatching { LocalImageClient().generate(cfg(), "1girl") }.exceptionOrNull()
        assertTrue(e is IOException)
        assertTrue(e?.message.orEmpty(), e?.message.orEmpty().contains("长度"))
    }
}
