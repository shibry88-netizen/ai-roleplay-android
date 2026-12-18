package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 模板页顶部 tab：单人 / 双人 / 玩法 / 群聊 各自只显示本类模板。
 *
 * 之前模板页是一张平铺列表，双人模板和单人模板混在一起，看起来像双人模板多出了
 * 好几个单人模板。这里锁住四类互不串栏。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class TemplateTabsTest {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var server: MockWebServer

    private val listJson = """
        {"items":[
          {"id":1,"title":"单人甲","summary":"单人的简介","tag":"人物","downloads":0,"author":"a@qq.com","kind":"single"},
          {"id":2,"title":"双人乙","summary":"双人的简介","tag":"双人","downloads":0,"author":"a@qq.com","kind":"duo"},
          {"id":3,"title":"玩法丙","summary":"玩法的简介","tag":"玩法","downloads":0,"author":"a@qq.com","kind":"gameplay"},
          {"id":4,"title":"群聊丁","summary":"群聊的简介","tag":"群聊","downloads":0,"author":"a@qq.com","kind":"group"}
        ]}
    """.trimIndent()

    @Before
    fun setUp() {
        CloudClient(app).clear()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(req: RecordedRequest): MockResponse {
                val path = req.path.orEmpty()
                val json = { body: String ->
                    MockResponse().setBody(body).addHeader("content-type", "application/json")
                }
                return when {
                    path == "/api/v1/auth/login" -> json(
                        """{"token":"tk","refresh":"rf","expires_in":7200,
                           "user":{"id":9,"email":"a@qq.com","role":"normal","quota":524288000,"used":0}}"""
                    )
                    path.startsWith("/api/v1/templates?") -> json(listJson)
                    path == "/api/v1/me" -> json(
                        """{"user":{"id":9,"email":"a@qq.com","role":"normal","quota":524288000,"used":0}}"""
                    )
                    else -> MockResponse().setResponseCode(404).setBody("{}")
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        CloudClient(app).clear()
    }

    @Test
    fun tabsSeparateFourKinds() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { client.login("a@qq.com", "pw").getOrThrow() }
        val vm = AppViewModel(app, client, quiet = true)

        // 直接喂列表：列表接口的 kind 过滤由服务端测试覆盖，这里只验界面分栏不串。
        val items = listOf(
            TemplateItem(1, "单人甲", "单人的简介", "人物", 0, "", "a@qq.com", kind = "single"),
            TemplateItem(2, "双人乙", "双人的简介", "双人", 0, "", "a@qq.com", kind = "duo"),
            TemplateItem(3, "玩法丙", "玩法的简介", "玩法", 0, "", "a@qq.com", kind = "gameplay"),
            TemplateItem(4, "群聊丁", "群聊的简介", "群聊", 0, "", "a@qq.com", kind = "group")
        )
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplatesScreen(
                        vm = vm,
                        onOpenCharacter = {},
                        onOpenGroup = {},
                        preview = items
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("单人甲").fetchSemanticsNodes().isNotEmpty()
        }
        // 四个 tab 都在，且数量各自统计
        listOf("单人 1", "双人 1", "玩法 1", "群聊 1").forEach {
            rule.onNodeWithText(it).assertExists()
        }
        // 默认在单人栏：双人/玩法/群聊的模板都不该出现
        rule.onAllNodesWithText("双人乙").assertCountEquals(0)
        rule.onAllNodesWithText("玩法丙").assertCountEquals(0)
        rule.onAllNodesWithText("群聊丁").assertCountEquals(0)

        rule.onNodeWithText("双人 1").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("双人乙").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("单人甲").assertCountEquals(0)

        rule.onNodeWithText("玩法 1").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("玩法丙").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("双人乙").assertCountEquals(0)

        rule.onNodeWithText("群聊 1").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("群聊丁").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("玩法丙").assertCountEquals(0)
    }
}
