package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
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
 * 管理员长按模板 → 确认 → 云端撤下。
 *
 * 三个关键点，缺一个都会让功能形同虚设：
 * 1. 只有 role=admin 的账号长按才有反应，普通用户不该看到删除入口；
 * 2. 删除必须先确认，且取消不发请求；
 * 3. 删除成功后卡片当场消失，不用手动刷新。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class TemplateDeleteTest {

    @get:org.junit.Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private lateinit var server: MockWebServer
    private val deleteHits = AtomicInteger(0)

    /** /login 与 /me 共用，测试里按需要把当前用户切成普通或管理员。 */
    @Volatile
    private var meRole = "admin"

    private val listJson = """
        {"items":[
          {"id":1,"title":"朱玉莹","summary":"朱玉莹是我的亲妹妹，俏皮，外冷内热",
           "tag":"人物","downloads":3,"cover":"","author":"153999885@qq.com","created_at":1796535294},
          {"id":2,"title":"柳如烟","summary":"雨夜屋檐下等你的旧友",
           "tag":"人物","downloads":7,"cover":"","author":"153999885@qq.com","created_at":1796535200}
        ]}
    """.trimIndent()

    @Before
    fun setUp() {
        CloudClient(app).clear()
        deleteHits.set(0)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(req: RecordedRequest): MockResponse {
                val path = req.path.orEmpty()
                val json = { body: String ->
                    MockResponse().setBody(body).addHeader("content-type", "application/json")
                }
                val user = """{"id":9,"email":"153999885@qq.com","role":"$meRole",
                           "quota":10737418240,"used":0,"name":"管理员","created_at":1796000000}"""
                return when {
                    path == "/api/v1/auth/login" -> json(
                        """{"token":"tk","refresh":"rf","expires_in":7200,"user":$user}"""
                    )
                    path.startsWith("/api/v1/templates?") -> json(listJson)
                    path == "/api/v1/me" -> json("""{"user":$user}""")
                    req.method == "DELETE" && path == "/api/v1/admin/templates/1" -> {
                        deleteHits.incrementAndGet()
                        json("""{"ok":true}""")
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
        CloudClient(app).clear()
    }

    private fun newAdminClient(): CloudClient {
        meRole = "admin"
        val c = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { c.login("153999885@qq.com", "pw").getOrThrow() }
        assertTrue("测试前置：账号必须是管理员", c.me?.isAdmin == true)
        return c
    }

    private fun newNormalClient(): CloudClient {
        meRole = "normal"
        val c = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { c.login("normal@qq.com", "pw").getOrThrow() }
        assertTrue("测试前置：账号必须是普通用户", c.me?.isAdmin == false)
        return c
    }

    @Test
    fun adminLongPressCanDeleteTemplate() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, newAdminClient(), quiet = true)

        rule.setContent {
            JingTheme { Box(Modifier.fillMaxSize()) { TemplatesScreen(vm = vm, onOpenCharacter = {}) } }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }

        // 长按 → 三项操作菜单 → 删除 → 出确认框
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("编辑").fetchSemanticsNodes().isNotEmpty()
        rule.onAllNodesWithText("删除")[0].performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("删除模板").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("确认框还没点确认，不该发请求", 0, deleteHits.get())

        rule.onAllNodesWithText("删除")[0].performClick()
        rule.waitUntil(8_000) { deleteHits.get() == 1 }

        // 删掉的那张卡当场消失，另一张还在
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isEmpty()
        }
        rule.onAllNodesWithText("柳如烟").fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun cancelDoesNotDelete() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, newAdminClient(), quiet = true)

        rule.setContent {
            JingTheme { Box(Modifier.fillMaxSize()) { TemplatesScreen(vm = vm, onOpenCharacter = {}) } }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("删除")[0].performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("删除模板").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("取消").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("删除模板").fetchSemanticsNodes().isEmpty()
        }
        rule.waitForIdle()
        assertEquals(0, deleteHits.get())
        assertTrue(rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun normalUserHasNoLongPressMenu() {
        Ink.apply(app, Palettes[0])
        // 已登录的普通用户：能看能取用，但没有删除入口
        val vm = AppViewModel(app, newNormalClient(), quiet = true)

        rule.setContent {
            JingTheme { Box(Modifier.fillMaxSize()) { TemplatesScreen(vm = vm, onOpenCharacter = {}) } }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitForIdle()

        assertTrue(
            "普通用户长按不该出现操作菜单",
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("编辑").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("删除模板").fetchSemanticsNodes().isEmpty()
        )
        assertEquals(0, deleteHits.get())
    }

    /** 管理员看到的列表：顶部多一行「长按可删除」提示。 */
    @Test
    fun adminListShot() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, newAdminClient(), quiet = true)
        val items = listOf(
            TemplateItem(1, "朱玉莹", "朱玉莹是我的亲妹妹，俏皮，外冷内热", "人物", 3, "", "153999885@qq.com", 1796535294),
            TemplateItem(2, "柳如烟", "雨夜屋檐下等你的旧友", "人物", 7, "", "153999885@qq.com", 1796535200)
        )
        rule.setContent {
            JingTheme { TemplatesScreen(vm = vm, onOpenCharacter = {}, preview = items) }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/52a-template-list-admin.png")
    }

    /** 确认框的样子，留给人工过一眼。 */
    @Test
    fun deleteDialogShot() {
        Ink.apply(app, Palettes[0])
        val vm = AppViewModel(app, newAdminClient(), quiet = true)

        rule.setContent {
            JingTheme { Box(Modifier.fillMaxSize()) { TemplatesScreen(vm = vm, onOpenCharacter = {}) } }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        rule.onNodeWithTag("template-action-dialog").captureRoboImage("build/shots/52a-template-actions.png")
        rule.onAllNodesWithText("删除")[0].performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("删除模板").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        // 弹窗是独立 window，onRoot() 会匹配到两个根，按 tag 截弹窗本身
        rule.onNodeWithTag("template-delete-dialog").captureRoboImage("build/shots/52-template-delete.png")
    }
}
