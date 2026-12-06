package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.screens.TemplateDetailCard
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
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
         "desc":"她总在放学后等我回家，嘴上嫌弃，手里却拎着两杯奶茶。","builtIn":false}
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
    fun anonymousUserCanTakeTemplate() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        val vm = AppViewModel(app, client)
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
}
