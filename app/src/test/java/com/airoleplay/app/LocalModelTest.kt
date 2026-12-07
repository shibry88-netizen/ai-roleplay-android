package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.domain.ImagePrompt
import com.airoleplay.app.domain.ImageTranslate
import com.airoleplay.app.net.LocalImageClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * 本地模型切换与长提示词。
 *
 * 这两个模型（FLUX.2 Klein / Qwen-Image 2.1）走的是 LocalDream 3.x 的 DiT 管线：
 * 8808 管加载，8081 管生成，提示词不再受 77 token 限制。
 */
class LocalModelTest {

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

    private fun cfg(model: String = "") = ImageConfig(
        backend = "local",
        localBase = server.url("/").toString().trimEnd('/'),
        localCtl = server.url("/").toString().trimEnd('/'),
        localModel = model,
        localModelName = "FLUX.2 Klein 9B"
    )

    private val modelsJson = """
        {"use_img2img":false,"models":[
          {"id":"flux2_klein_9b","name":"FLUX.2 Klein 9B","dit_kind":"klein",
           "generation_size":1024,"is_sdxl":false,"is_anima":false,"resolutions":[]},
          {"id":"qwen_image_21","name":"Qwen-Image 2.1","dit_kind":"qwen21",
           "generation_size":1024,"is_sdxl":false,"is_anima":false,"resolutions":[]},
          {"id":"anything_v5","name":"Anything V5","dit_kind":"",
           "generation_size":512,"is_sdxl":false,"is_anima":false,"resolutions":[]}
        ],"upscalers":[]}
    """.trimIndent()

    @Test
    fun `模型列表能分出 DiT 与 SD`() = runBlocking {
        server.enqueue(MockResponse().setBody(modelsJson))
        val list = LocalImageClient().models(cfg()).getOrThrow()
        assertEquals(3, list.size)
        assertEquals("klein", list[0].kind)
        assertTrue(list[0].isDit)
        assertEquals(1024, list[0].generationSize)
        assertEquals("qwen21", list[1].kind)
        assertTrue(list[1].isDit)
        assertEquals("sd15", list[2].kind)
        assertTrue(!list[2].isDit)
    }

    @Test
    fun `已经加载着同一个模型就不再切换`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"serving_model_id":"flux2_klein_9b","state":"running"}""")
        )
        val client = LocalImageClient()
        client.pollIntervalMs = 10
        client.ensureReady(cfg("flux2_klein_9b")).getOrThrow()
        // 只发了 status 一次，没有 /select
        assertEquals(1, server.requestCount)
        assertEquals("/status", server.takeRequest().path)
    }

    @Test
    fun `没加载就 select 并等到 running`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"serving_model_id":"qwen_image_21","state":"running"}""")
        )
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setBody("""{"serving_model_id":"flux2_klein_9b","state":"starting"}"""))
        server.enqueue(MockResponse().setBody("""{"serving_model_id":"flux2_klein_9b","state":"running"}"""))

        val client = LocalImageClient()
        client.pollIntervalMs = 10
        var hint = ""
        client.ensureReady(cfg("flux2_klein_9b")) { hint = it }.getOrThrow()

        val first = server.takeRequest()
        val select = server.takeRequest()
        assertEquals("/status", first.path)
        assertEquals("/select", select.path)
        assertTrue(select.body.readUtf8().contains("\"model_id\":\"flux2_klein_9b\""))
        assertTrue(hint.contains("加载"))
    }

    @Test
    fun `加载失败要说清是哪个地址`() = runBlocking {
        val dead = cfg("flux2_klein_9b").copy(localCtl = "http://127.0.0.1:1")
        val client = LocalImageClient()
        client.pollIntervalMs = 10
        val e = runCatching { client.ensureReady(dead).getOrThrow() }.exceptionOrNull()
        assertTrue(e?.message.orEmpty().contains("8808") || e?.message.orEmpty().contains("127.0.0.1:1"))
    }

    @Test
    fun `没选模型时完全不碰控制端口`() = runBlocking {
        val client = LocalImageClient()
        client.ensureReady(cfg("")).getOrThrow()
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `中文设定也会拼成全英文长段落`() {
        val c = Character(id = "c1", name = "阿离", appearance = "银白长发，紫罗兰色眼睛，身形纤细")
        val st = CharState(scene = "雪夜的车站", outfit = "黑色大衣", m = 80, shame = 55, d = 70)
        val p = ImagePrompt.buildProse(
            c, st, frame = "leaning on the railing", styleKey = "anime"
        )
        // 外貌走词典、穿着走词典兜底，一个汉字都不能剩
        assertFalse(p, ImageTranslate.hasChinese(p))
        assertTrue(p, p.startsWith("A detailed scene featuring a young woman"))
        assertTrue(p, p.contains("wearing"))
        assertTrue(p, p.contains("Action: leaning on the railing"))
        assertTrue(p, p.contains("soft smile"))
        assertTrue(p, p.contains("anime illustration"))
    }

    @Test
    fun `英文长提示词是完整句子`() {
        val c = Character(id = "c1", name = "阿离", appearance = "silver long hair, violet eyes")
        val st = CharState(scene = "a snowy station", outfit = "black coat", m = 40)
        val en = ImagePrompt.buildProse(c, st, frame = "hands in pockets", styleKey = "photoreal")
        // 角色名不再写进提示词：中文名会变成汉字 token
        assertTrue(en, en.startsWith("A detailed scene featuring a young woman"))
        assertTrue(en, en.contains("Setting: a snowy station"))
        assertTrue(en, en.contains("Action: hands in pockets"))
        assertTrue(en, en.contains("photorealistic"))
        assertTrue(en, en.contains("tired eyes"))
    }

    @Test
    fun `翻译结果替换中文动作与穿着`() {
        val c = Character(id = "c1", name = "阿离", appearance = "银白长发")
        val st = CharState(scene = "雪夜的车站", outfit = "黑色大衣")
        val p = ImagePrompt.buildProse(
            c, st,
            frame = "抱着膝盖坐在床边",
            styleKey = "anime",
            translated = "sitting on the edge of the bed, knees drawn up",
            outfitEn = "white cotton pajamas"
        )
        assertTrue(p, p.contains("Action: sitting on the edge of the bed, knees drawn up"))
        assertTrue(p, p.contains("wearing white cotton pajamas"))
        assertFalse(p, p.contains("抱着膝盖"))
        assertFalse(p, ImageTranslate.hasChinese(p))
    }

    @Test
    fun `长提示词是句子而不是 tag 堆`() {
        val c = Character(id = "c1", name = "阿离", appearance = "银白长发")
        val st = CharState(scene = "雪夜的车站")
        val prose = ImagePrompt.buildProse(c, st, frame = "standing")
        // 句子感：有句号、有 Setting: 这种结构，而不是逗号连缀的 tag
        assertTrue(prose, prose.contains("."))
        assertTrue(prose, prose.contains("Setting:"))
        assertTrue(prose, !prose.startsWith("best quality"))
        assertFalse(prose, ImageTranslate.hasChinese(prose))
    }

    @Test
    fun `模型列表是顶层数组也能读`() = runBlocking {
        // 个别版本不包 models 对象，字段名也不一样
        server.enqueue(
            MockResponse().setBody(
                """[{"model_id":"sdxl_base","title":"SDXL Base","type":"sdxl","size":768}]"""
            )
        )
        val list = LocalImageClient().models(cfg()).getOrThrow()
        assertEquals(1, list.size)
        assertEquals("sdxl_base", list[0].id)
        assertEquals("SDXL Base", list[0].name)
        assertEquals("sdxl", list[0].kind)
        assertEquals(768, list[0].generationSize)
    }

    @Test
    fun `select 返回 400 时换 model 字段重试`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"serving_model_id":"other","state":"running"}""")
        )
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"model_id required"}"""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setBody("""{"serving_model_id":"flux2_klein_9b","state":"running"}"""))

        val client = LocalImageClient()
        client.pollIntervalMs = 10
        client.ensureReady(cfg("flux2_klein_9b")).getOrThrow()

        assertEquals("/status", server.takeRequest().path)
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/select", first.path)
        assertTrue(first.body.readUtf8().contains("\"model_id\""))
        assertEquals("/select", second.path)
        assertTrue(second.body.readUtf8().contains("\"model\":\"flux2_klein_9b\""))
    }
}
