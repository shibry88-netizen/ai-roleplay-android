package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/**
 * 同一个双人模板重复点「加入双人场景」：不该每次再复制一对新角色、再建一个同成员的新群聊。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class DuoTemplateReuseTest {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private lateinit var server: MockWebServer
    private val takeHits = AtomicInteger(0)

    private val aJson = """
        {"id":"c_t1","name":"朱玉莹","emoji":"🌙","tagline":"朱玉莹是我的亲妹妹，俏皮，外冷内热",
         "desc":"她总在放学后等我回家，嘴上嫌弃，手里却拎着两杯奶茶。",
         "persona":"嘴硬心软。","scenario":"周五傍晚。","greeting":"「哥，你又在写那个破代码？」",
         "builtIn":false}
    """.trimIndent()
    private val bJson = aJson.replace("c_t1", "c_t2").replace("朱玉莹", "柳如烟")
    private val duoPayload = """{"duo":[$aJson,$bJson],"relation":"表姐妹，认识多年。"}"""

    @Before
    fun setUp() {
        server = MockWebServer()
        val payload = JsonLite.encode(duoPayload)
        val listJson = """
            {"items":[{"id":15,"title":"朱玉莹与柳如烟","summary":"两个人都往你这边跑",
             "tag":"双人","downloads":0,"cover":"","author":"153999885@qq.com","created_at":1796535294}]}
        """.trimIndent()
        val detailJson = """
            {"id":15,"title":"朱玉莹与柳如烟","summary":"两个人都往你这边跑","tag":"双人",
             "downloads":0,"cover":"","author":"153999885@qq.com","created_at":1796535294,"kind":"duo",
             "payload":$payload}
        """.trimIndent()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(req: RecordedRequest): MockResponse {
                val path = req.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/templates?") ->
                        MockResponse().setBody(listJson).addHeader("content-type", "application/json")
                    path == "/api/v1/templates/15" ->
                        MockResponse().setBody(detailJson).addHeader("content-type", "application/json")
                    path == "/api/v1/auth/login" -> MockResponse().setBody(
                        """{"token":"tk","refresh":"rf","expires_in":7200,
                           "user":{"id":9,"email":"153999885@qq.com","role":"normal",
                           "quota":524288000,"used":0,"name":"","created_at":1796000000}}"""
                    ).addHeader("content-type", "application/json")
                    path == "/api/v1/templates/15/take" -> {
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
    fun takingSameDuoTemplateTwiceReusesCharactersAndRoom() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { client.login("153999885@qq.com", "pw").getOrThrow() }
        val vm = AppViewModel(app, client, quiet = true)
        var openedGroup: String? = null

        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize().background(Ink.Bg)) {
                    TemplatesScreen(vm = vm, onOpenCharacter = {}, onOpenGroup = { openedGroup = it })
                }
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹与柳如烟").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹与柳如烟")[0].performClick()
        rule.waitUntil(8_000) {
            runCatching {
                rule.onNodeWithText("加入双人场景").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("加入双人场景").performClick()
        rule.waitUntil(8_000) { openedGroup != null }
        val firstGroup = openedGroup!!
        assertEquals(2, vm.store.data.value.characters.count { !it.builtIn })
        assertEquals(1, vm.store.data.value.groups.count { !it.builtIn })

        // 再取一次同一个双人模板
        openedGroup = null
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("朱玉莹与柳如烟").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹与柳如烟")[0].performClick()
        rule.waitUntil(8_000) {
            runCatching {
                rule.onNodeWithText("加入双人场景").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("加入双人场景").performClick()
        rule.waitUntil(8_000) { openedGroup != null }
        assertEquals(firstGroup, openedGroup)

        val data = vm.store.data.value
        // 还是原来那两个角色和那一个房间，没有多出一对副本
        assertEquals(2, data.characters.count { !it.builtIn })
        assertEquals(1, data.groups.count { !it.builtIn })
        assertEquals(firstGroup, data.groups.first { !it.builtIn }.id)
        assertEquals(1, takeHits.get())
    }

    /** 只做 JSON 字符串转义，省得为一行引入完整 JSON 编码器。 */
    private object JsonLite {
        fun encode(raw: String): String = buildString {
            append('"')
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
    }
}
