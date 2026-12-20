package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.screens.TemplateDetailCard
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.github.takahirom.roborazzi.captureRoboImage
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/**
 * 模板取用的完整链路：列表（只有摘要） → 点开 → 拉详情拿 payload → 取用。
 *
 * 3.2.1 之前列表项不返回 payload，详情页直接拿空串去解析，
 * 「取用这个角色」一直是灰的，谁点都没反应。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class TemplateTakeTest {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private lateinit var server: MockWebServer
    private val takeHits = AtomicInteger(0)

    private val characterJson = """
        {"id":"c_t1","name":"朱玉莹","emoji":"🌙","tagline":"朱玉莹是我的亲妹妹，俏皮，外冷内热",
         "desc":"她总在放学后等我回家，嘴上嫌弃，手里却拎着两杯奶茶。",
         "appearance":"栗色短发，齐刘海，常穿宽大的校服外套，左手腕系着一根红绳。",
         "persona":"嘴硬心软。越是在意越要装作不在意，被戳穿会红着耳朵岔开话题。",
         "scenario":"周五傍晚，家里没人，她抱着一袋零食踹开了你的房门。",
         "greeting":"「哥，你又在写那个破代码？」她把奶茶往桌上一放，吸管已经插好了。",
         "example":"你：今天怎么这么晚？\n她：……关你什么事。",
         "quickReplies":["先喝口奶茶","摸摸头","问她今天怎么了"],
         "state":{"m":62,"d":35,"de":12,"shame":48},
         "builtIn":false}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        val payload = Json.encodeToString<String>(characterJson)
        val listJson = """
            {"items":[{"id":1,"title":"朱玉莹","summary":"朱玉莹是我的亲妹妹，俏皮，外冷内热",
             "tag":"人物","downloads":0,"cover":"","author":"153999885@qq.com","created_at":1796535294}]}
        """.trimIndent()
        val detailJson = """
            {"id":1,"title":"朱玉莹","summary":"朱玉莹是我的亲妹妹，俏皮，外冷内热","tag":"人物",
             "downloads":0,"cover":"","author":"153999885@qq.com","created_at":1796535294,
             "payload":$payload}
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(req: RecordedRequest): MockResponse {
                val path = req.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/templates?") ->
                        MockResponse().setBody(listJson).addHeader("content-type", "application/json")
                    path == "/api/v1/templates/1" ->
                        MockResponse().setBody(detailJson).addHeader("content-type", "application/json")
                    path == "/api/v1/auth/login" -> MockResponse().setBody(
                        """{"token":"tk","refresh":"rf","expires_in":7200,
                           "user":{"id":9,"email":"153999885@qq.com","role":"normal",
                           "quota":524288000,"used":0,"name":"","created_at":1796000000}}"""
                    ).addHeader("content-type", "application/json")
                    path == "/api/v1/templates/1/take" -> {
                        takeHits.incrementAndGet()
                        MockResponse().setBody("""{"ok":true}""").addHeader("content-type", "application/json")
                    }
                    else -> MockResponse().setResponseCode(404).setBody("{}")
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun loggedInUserCanTakeTemplate() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { client.login("153999885@qq.com", "pw").getOrThrow() }
        val vm = AppViewModel(app, client, quiet = true)
        var opened: String? = null

        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    TemplatesScreen(vm = vm, onOpenCharacter = { opened = it })
                }
            }
        }

        // 列表回来
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performClick()

        // 详情拿到 payload 后按钮才可用
        rule.waitUntil(8_000) {
            runCatching {
                rule.onNodeWithText("取用这个角色").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("取用这个角色").performClick()

        rule.waitUntil(8_000) { opened != null }
        val mine = vm.store.data.value.characters.filterNot { it.builtIn }
        assertEquals(1, mine.size)
        assertEquals("朱玉莹", mine[0].name)
        assertTrue(opened!!.isNotBlank())

        // 取用计数打过去了
        rule.waitUntil(5_000) { takeHits.get() == 1 }
        assertEquals(1, takeHits.get())
    }

    /**
     * 同一个模板重复点「取用」：第二次直接复用已有角色，不再堆出同名副本，也不重复计取用次数。
     * 这就是人物列表里出现一长串同名同设定角色的来源。
     */
    @Test
    fun takingSameTemplateTwiceReusesExistingCharacter() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { client.login("153999885@qq.com", "pw").getOrThrow() }
        val vm = AppViewModel(app, client, quiet = true)
        var opened: String? = null

        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    TemplatesScreen(vm = vm, onOpenCharacter = { opened = it })
                }
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performClick()
        rule.waitUntil(8_000) {
            runCatching {
                rule.onNodeWithText("取用这个角色").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("取用这个角色").performClick()
        rule.waitUntil(8_000) { opened != null }
        val firstId = opened!!
        assertEquals(1, vm.store.data.value.characters.count { !it.builtIn })

        // 列表还在，再点一次同一个模板取用
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performClick()
        rule.waitUntil(8_000) {
            runCatching {
                rule.onNodeWithText("取用这个角色").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("取用这个角色").performClick()
        rule.waitUntil(8_000) { opened == firstId }

        val mine = vm.store.data.value.characters.filterNot { it.builtIn }
        assertEquals(1, mine.size)
        assertEquals(firstId, mine.single().id)
        assertEquals("朱玉莹", mine.single().name)
        // 复用不算新的取用，计数不重复增加
        assertEquals(1, takeHits.get())
    }

    /** 详情卡：普通用户看到的样子（内容拉到了，按钮是亮的）。 */
    @Test
    fun detailCardShot() {
        Ink.apply(app, Palettes[0])
        val item = TemplateItem(
            id = 1,
            title = "朱玉莹",
            summary = "朱玉莹是我的亲妹妹，俏皮，外冷内热",
            tag = "人物",
            downloads = 0,
            cover = "",
            author = "153999885@qq.com",
            createdAt = 1796535294,
            payload = characterJson
        )
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)
                ) {
                    TemplateDetailCard(
                        t = item,
                        loading = false,
                        error = null,
                        onRetry = {},
                        onDismiss = {},
                        onUse = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/50-template-detail.png")
    }

    /** 模板列表：普通用户（已登录）看到的样子。 */
    @Test
    fun listShot() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, CloudClient(app, server.url("/").toString().trimEnd('/')), quiet = true)
        val item = TemplateItem(
            id = 1,
            title = "朱玉莹",
            summary = "朱玉莹是我的亲妹妹，俏皮，外冷内热",
            tag = "人物",
            downloads = 0,
            cover = "",
            author = "153999885@qq.com",
            createdAt = 1796535294,
            payload = ""
        )
        rule.setContent {
            JingTheme {
                TemplatesScreen(vm = vm, onOpenCharacter = {}, preview = listOf(item))
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/51-template-list.png")
    }

    /** 内容区滚到底：开场白之后的状态条也要正常。 */
    @Test
    fun detailCardBottom() {
        Ink.apply(app, Palettes[0])
        val item = TemplateItem(
            id = 1,
            title = "朱玉莹",
            summary = "朱玉莹是我的亲妹妹，俏皮，外冷内热",
            tag = "人物",
            downloads = 0,
            cover = "",
            author = "153999885@qq.com",
            createdAt = 1796535294,
            payload = characterJson
        )
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)
                ) {
                    TemplateDetailCard(item, false, null, {}, {}, {})
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("羞耻度").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/51-template-detail-bottom.png")
    }

    /**
     * 双人模板详情：3.30.0 这里按单人格式解析，所有双人模板都显示
     * 「内容读不出来」且按钮是灰的。锁住「能解析、按钮亮、按钮文案是双人」。
     */
    @Test
    fun duoDetailCardIsUsable() {
        Ink.apply(app, Palettes[0])
        val duoJson = """
            {"duo":[$characterJson,${characterJson.replace("c_t1", "c_t2").replace("朱玉莹", "柳如烟")}],
             "relation":"表姐妹，认识多年，凑到一起就互相拆台。"}
        """.trimIndent()
        val item = TemplateItem(
            id = 15,
            title = "朱玉莹与柳如烟",
            summary = "两个人都往你这边跑",
            tag = "双人",
            downloads = 0,
            cover = "",
            author = "153999885@qq.com",
            createdAt = 1796535294,
            payload = duoJson,
            official = true,
            kind = "duo"
        )
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)
                ) {
                    TemplateDetailCard(item, false, null, {}, {}, {})
                }
            }
        }
        rule.waitForIdle()
        // 两个角色都在，且关系也显示了
        rule.onNodeWithText("朱玉莹").assertExists()
        rule.onNodeWithText("柳如烟").assertExists()
        rule.onNodeWithText("两人的关系").assertExists()
        // 关键：不能再报「读不出来」，按钮必须是亮的
        rule.onAllNodesWithText("这个模板的内容读不出来，可能发布时出了错。").assertCountEquals(0)
        rule.onNodeWithText("加入双人场景").assertIsEnabled()
        rule.onRoot().captureRoboImage("build/shots/53-duo-detail.png")
    }

    /** 未登录：只有登录引导，不该出现列表，也不该发列表请求。 */
    @Test
    fun anonymousSeesLoginGate() {
        Ink.apply(app, Palettes[0])
        CloudClient(app, server.url("/").toString().trimEnd('/')).clear()
        val vm = AppViewModel(app, CloudClient(app, server.url("/").toString().trimEnd('/')), quiet = true)
        var authOpened = false

        rule.setContent {
            JingTheme {
                TemplatesScreen(vm = vm, onOpenCharacter = {}, onOpenAuth = { authOpened = true })
            }
        }

        rule.onNodeWithText("登录后查看云端模板").assertExists()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/52-template-login-gate.png")
        rule.onNodeWithText("登录 / 注册").performClick()
        assertTrue("点登录应该跳到登录页", authOpened)
        assertEquals("未登录不该请求模板列表", 0, server.requestCount)
    }
}
