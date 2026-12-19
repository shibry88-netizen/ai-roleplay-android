package com.airoleplay.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.screens.TemplateCreateScreen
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 云端模板编辑：长按三选项（置顶 / 编辑 / 删除）、编辑表单回填与保存。
 *
 * 编辑要能改所有模板的全部内容与封面：单人、双人、玩法、群聊四种都从这里进编辑页。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class TemplateEditTest {

    @get:Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun vm() = AppViewModel(app, quiet = true)

    private fun item(kind: String, payload: String, cover: String = "") = TemplateItem(
        id = 1,
        title = "旧标题",
        summary = "旧简介",
        tag = "人物",
        downloads = 0,
        cover = cover,
        author = "管理员",
        createdAt = 1796535294L,
        payload = payload,
        kind = kind
    )

    private fun renderEdit(item: TemplateItem) {
        Ink.apply(app, Palettes[0])
        val model = vm()
        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplateCreateScreen(vm = model, editing = item, onBack = {})
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun editSinglePrefillsContentAndCoverActions() {
        renderEdit(
            item(
                kind = "single",
                cover = "/api/v1/templates/1/cover",
                payload = """{"id":"c1","name":"阿澄","tagline":"旧一句话","desc":"旧的角色描述","greeting":"旧开场","emoji":"🌙"}"""
            )
        )
        rule.onNodeWithText("编辑单人模板").assertExists()
        rule.onNodeWithText("保存修改").assertExists()
        rule.onNodeWithText("当前云端封面，可换一张或去掉").assertExists()
        rule.onNodeWithText("换一张").assertExists()
        rule.onNodeWithText("去掉").assertExists()
        rule.onNodeWithText("角色描述").assertExists()
        assertTrue(
            "编辑页应该回填原角色描述",
            rule.onAllNodesWithText("旧的角色描述").fetchSemanticsNodes().isNotEmpty()
        )
        rule.onRoot().captureRoboImage("build/shots/60-template-edit-single.png")
    }

    @Test
    fun editDuoPrefillsBothCharactersAndRelation() {
        renderEdit(
            item(
                kind = "duo",
                payload = """{"duo":[{"id":"c1","name":"甲","desc":"甲设定"},{"id":"c2","name":"乙","desc":"乙设定"}],"relation":"旧识"}"""
            )
        )
        rule.onNodeWithText("编辑双人模板").assertExists()
        rule.onNodeWithText("两人的关系").assertExists()
        rule.onNodeWithText("角色 A 提示词").assertExists()
        rule.onNodeWithText("保存修改").assertExists()
        assertTrue(rule.onAllNodesWithText("旧识").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("角色 B").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("角色 B 提示词").assertExists()
    }

    @Test
    fun editGameplayPrefillsCastAndStages() {
        renderEdit(
            item(
                kind = "gameplay",
                payload = """{"character":{"id":"c1","name":"阿澄"},"cast":[{"id":"c2","name":"柏舟"}],"gameplay":{"title":"找钥匙","goal":"找到钥匙","stages":[{"title":"初遇","goal":"认识阿澄","cast":["阿澄"],"rounds":2},{"title":"来客","goal":"认识柏舟","cast":["柏舟"],"rounds":2}]}}"""
            )
        )
        rule.onNodeWithText("编辑玩法模板").assertExists()
        rule.onNodeWithText("任务名称").assertExists()
        rule.onNodeWithText("第 1 阶段").assertExists()
        rule.onNodeWithText("循序渐进（分阶段登场）").assertExists()
        rule.onNodeWithText("保存修改").assertExists()
        assertTrue(rule.onAllNodesWithText("找钥匙").fetchSemanticsNodes().isNotEmpty())
        rule.onRoot().captureRoboImage("build/shots/61-template-edit-gameplay.png")
    }

    @Test
    fun editGroupShowsMembersAndDesc() {
        renderEdit(
            item(
                kind = "group",
                payload = """{"members":[{"id":"c1","name":"甲","desc":"成员一"},{"id":"c2","name":"乙","desc":"成员二"},{"id":"c3","name":"丙","desc":"成员三"}],"desc":"旧群简介"}"""
            )
        )
        rule.onNodeWithText("编辑群聊模板").assertExists()
        rule.onNodeWithText("群聊简介").assertExists()
        rule.onNodeWithText("群聊成员（至少 3 个）").assertExists()
        rule.onNodeWithText("成员 1 提示词").assertExists()
        rule.onNodeWithText("保存修改").assertExists()
        assertTrue(rule.onAllNodesWithText("旧群简介").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("成员 2 · 乙").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("成员 2 提示词").assertExists()
        rule.onRoot().captureRoboImage("build/shots/62-template-edit-group.png")
    }

    // ---------- 长按菜单 → 置顶 / 编辑 / 保存 的整链路 ----------

    private lateinit var server: MockWebServer
    private val pinHits = AtomicInteger(0)
    private val updateHits = AtomicInteger(0)
    private val lastUpdateBody = AtomicReference("")

    @Before
    fun setUp() {
        CloudClient(app).clear()
        pinHits.set(0)
        updateHits.set(0)
        lastUpdateBody.set("")
        val listJson = """
            {"items":[
              {"id":1,"title":"朱玉莹","summary":"简介","tag":"人物","downloads":3,"cover":"",
               "author":"管理员","created_at":1796535294,"kind":"single","pinned":false}
            ]}
        """.trimIndent()
        val fullJson = """
            {"id":1,"title":"朱玉莹","summary":"简介","tag":"人物","downloads":3,"cover":"",
             "author":"管理员","created_at":1796535294,
             "payload":"{\"id\":\"c1\",\"name\":\"朱玉莹\",\"desc\":\"旧描述\"}",
             "kind":"single","pinned":false}
        """.trimIndent()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(req: RecordedRequest): MockResponse {
                val path = req.path.orEmpty()
                val json = { body: String ->
                    MockResponse().setBody(body).addHeader("content-type", "application/json")
                }
                val user = """{"id":9,"email":"admin@qq.com","role":"admin",
                    "quota":10737418240,"used":0,"name":"管理员","created_at":1796000000}"""
                return when {
                    path == "/api/v1/auth/login" ->
                        json("""{"token":"tk","refresh":"rf","expires_in":7200,"user":$user}""")
                    path.startsWith("/api/v1/templates?") -> json(listJson)
                    path == "/api/v1/templates/1" -> json(fullJson)
                    path == "/api/v1/me" -> json("""{"user":$user}""")
                    req.method == "PUT" && path == "/api/v1/admin/templates/1/pin" -> {
                        pinHits.incrementAndGet()
                        req.body.readUtf8()
                        json("""{"ok":true,"pinned":true}""")
                    }
                    req.method == "PUT" && path == "/api/v1/admin/templates/1" -> {
                        updateHits.incrementAndGet()
                        lastUpdateBody.set(req.body.readUtf8())
                        json("""{"ok":true,"id":1}""")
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

    @Test
    fun longPressMenuPinsAndOpensEditorThenSaves() {
        Ink.apply(app, Palettes[0])
        val client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        runBlocking { client.login("admin@qq.com", "pw").getOrThrow() }
        val model = AppViewModel(app, client, quiet = true)

        rule.setContent {
            JingTheme {
                Box(Modifier.fillMaxSize()) {
                    TemplatesScreen(vm = model, onOpenCharacter = {}, initialKind = "single")
                }
            }
        }
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("朱玉莹").fetchSemanticsNodes().isNotEmpty()
        }

        // 长按 → 弹出三个选项
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("编辑").assertExists()
        rule.onNodeWithText("删除").assertExists()

        // 置顶
        rule.onAllNodesWithText("置顶")[0].performClick()
        rule.waitUntil(8_000) { pinHits.get() == 1 }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("置顶").fetchSemanticsNodes().isNotEmpty()
        }

        // 再次长按 → 已置顶显示「取消置顶」→ 编辑
        rule.onAllNodesWithText("朱玉莹")[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("取消置顶").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("编辑")[0].performClick()

        // 拉到完整正文后进入编辑页，字段已回填
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("编辑单人模板").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("保存修改").assertExists()
        assertTrue(
            "编辑页应回填模板正文里的角色描述",
            rule.onAllNodesWithText("旧描述").fetchSemanticsNodes().isNotEmpty()
        )

        // 保存 → PUT 更新原模板 → 回到列表
        rule.onNodeWithText("保存修改").performScrollTo().performClick()
        rule.waitUntil(8_000) { updateHits.get() == 1 }
        val body = lastUpdateBody.get()
        assertTrue(body.contains("朱玉莹"))
        assertTrue(body.contains("旧描述"))
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("已保存修改，云端模板已更新").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
