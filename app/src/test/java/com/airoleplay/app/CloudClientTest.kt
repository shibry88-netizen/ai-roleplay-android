package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 客户端与服务端的契约测试。
 *
 * 这些 JSON 都是从真实接口抄回来的形状 —— 字段改名、类型变化会立刻在这里挂掉，
 * 比等到手机上点出「解析失败」早知道。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class CloudClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: CloudClient

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val sessionJson = """
        {"token":"eyJhbGciOiJIUzI1NiJ9.x.y","refresh":"7.abc123","expires_in":7200,
         "refresh_in":2592000,
         "user":{"id":7,"email":"a@qq.com","role":"admin","quota":10737418240,"used":0,"name":"阿岚","created_at":1796500000},
         "server_time_ms":1796500000000}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = CloudClient(app, server.url("/").toString().trimEnd('/'))
        client.clear()
    }

    @After
    fun tearDown() {
        client.clear()
        server.shutdown()
    }

    @Test
    fun loginParsesSession() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson).setHeader("Content-Type", "application/json"))
        val r = client.login("a@qq.com", "pass12345")
        assertTrue(r.isSuccess)
        val s = r.getOrThrow()
        assertEquals("a@qq.com", s.user.email)
        assertEquals("admin", s.user.role)
        assertEquals(10737418240L, s.user.quota)
        assertTrue(client.loggedIn)
        assertEquals("eyJhbGciOiJIUzI1NiJ9.x.y", client.token)

        val req = server.takeRequest()
        assertEquals("/api/v1/auth/login", req.path)
        assertTrue(req.body.readUtf8().contains("\"email\":\"a@qq.com\""))
    }

    @Test
    fun errorMessageIsSurfaced() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(409)
                .setBody("""{"error":"quota_exceeded","message":"云存储空间已满，删掉一些旧对话再试"}""")
        )
        val r = client.login("a@qq.com", "x")
        assertTrue(r.isFailure)
        assertEquals("云存储空间已满，删掉一些旧对话再试", r.exceptionOrNull()?.message)
    }

    @Test
    fun expiredTokenRefreshesOnce() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        // 第一次 401，刷新拿到新 token，重试成功
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"token_invalid","message":"登录已过期"}"""))
        server.enqueue(MockResponse().setBody(sessionJson.replace("eyJhbGciOiJIUzI1NiJ9.x.y", "NEWTOKEN")))
        server.enqueue(MockResponse().setBody("""{"user":{"id":7,"email":"a@qq.com","role":"admin","quota":100,"used":12,"name":"","created_at":1}}"""))

        val me = client.refreshMe()
        assertTrue(me.isSuccess)
        assertEquals("NEWTOKEN", client.token)
        assertEquals(12L, me.getOrThrow().used)

        val reqs = (1..4).map { server.takeRequest() }
        assertEquals(
            listOf("/api/v1/auth/login", "/api/v1/me", "/api/v1/auth/refresh", "/api/v1/me"),
            reqs.map { it.path }
        )
        // 重试那一次必须带着新 token。旧实现直接重发原请求，Authorization 还是旧值，
        // 刷新等于白刷，用户看到的仍然是「登录已过期」。
        assertEquals("Bearer NEWTOKEN", reqs[3].getHeader("Authorization"))
    }

    @Test
    fun concurrent401LogsInOnce() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        val old = "Bearer eyJhbGciOiJIUzI1NiJ9.x.y"
        val refreshes = AtomicInteger()
        val gate = CountDownLatch(2) // 两个请求都撞上 401 之后才放行，制造真并发

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/auth/refresh") -> {
                        val n = refreshes.incrementAndGet()
                        MockResponse().setBody(sessionJson.replace("eyJhbGciOiJIUzI1NiJ9.x.y", "T$n"))
                    }
                    path.contains("/me") -> {
                        if (request.getHeader("Authorization") == old) {
                            gate.countDown()
                            gate.await(5, TimeUnit.SECONDS)
                            MockResponse().setResponseCode(401)
                                .setBody("""{"error":"token_invalid","message":"登录已过期"}""")
                        } else {
                            MockResponse().setBody("""{"user":{"id":7,"email":"a@qq.com","role":"admin","quota":100,"used":1,"name":"","created_at":1}}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val results = (1..2).map {
            async(Dispatchers.IO) { client.refreshMe() }
        }.awaitAll()

        assertTrue(results.all { it.isSuccess })
        // 关键断言：两个请求同时过期，也只该换一次。以前第二个会拿着已作废的 refresh
        // 撞 401，进而把整个登录态清掉。
        assertEquals(1, refreshes.get())
        assertTrue(client.loggedIn)
    }

    @Test
    fun serverErrorDuringRefreshKeepsSession() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"token_invalid","message":"过期"}"""))
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"db","message":"服务器开小差"}"""))

        val r = client.refreshMe()
        assertTrue(r.isFailure)
        // 服务端自己的 5xx 不该把用户踢下线
        assertTrue(client.loggedIn)
    }

    @Test
    fun revokedRefreshClearsSession() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"token_invalid","message":"过期"}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"refresh_invalid","message":"登录状态已失效，请重新登录"}"""))

        val r = client.refreshMe()
        assertTrue(r.isFailure)
        // 服务端明确说凭证无效时才真的登出
        assertFalse(client.loggedIn)
    }

    @Test
    fun storageListParses() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(
            MockResponse().setBody(
                """{"used":18000,"quota":524288000,
                    "objects":[{"key":"t_abc","kind":"chat","size":18000,"sha256":"deadbeef","updated_at":1796500001}],
                    "tombs":[{"key":"t_old","kind":"chat","at":1796490000}],
                    "server_time":1796500100}"""
            )
        )
        val st = client.storage().getOrThrow()
        assertEquals(18000L, st.used)
        assertEquals(1, st.objects.size)
        assertEquals("t_abc", st.objects[0].key)
        assertEquals("deadbeef", st.objects[0].sha)
        assertEquals(1, st.tombs.size)
    }

    @Test
    fun putObjectSendsRawBody() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"used":9,"quota":100}"""))
        val r = client.putObject("chat", "t_abc", "你好".toByteArray())
        assertTrue(r.isSuccess)

        server.takeRequest() // login
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertTrue(put.path!!.contains("kind=chat"))
        assertTrue(put.path!!.contains("key=t_abc"))
        assertEquals("你好", put.body.readUtf8())
    }

    @Test
    fun templatesParse() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"id":3,"title":"引航员莉薇娅","summary":"夜航","tag":"剧情","downloads":12,
                    "cover":"/api/v1/templates/3/cover","author":"白露","created_at":1796400000,"pinned":true}]}"""
            )
        )
        val list = client.templates().getOrThrow()
        assertEquals(1, list.size)
        assertEquals("引航员莉薇娅", list[0].title)
        assertEquals(12L, list[0].downloads)
        assertTrue(list[0].cover.startsWith("/api/v1/templates/"))
        assertTrue(list[0].pinned)
    }

    @Test
    fun updateTemplateSendsMultipartWithCover() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"ok":true,"id":13}"""))
        val r = client.updateTemplate(
            id = 13,
            title = "新标题",
            summary = "新简介",
            tag = "人物",
            payload = "{\"id\":\"c1\",\"name\":\"甲\"}",
            cover = byteArrayOf(1, 2, 3),
            kind = "single"
        )
        assertTrue(r.isSuccess)

        server.takeRequest() // login
        val req = server.takeRequest()
        assertEquals("PUT", req.method)
        assertEquals("/api/v1/admin/templates/13", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("name=\"meta\""))
        assertTrue(body.contains("新标题"))
        assertTrue(body.contains("name=\"payload\""))
        assertTrue(body.contains("name=\"cover\""))
        assertFalse(body.contains("remove_cover"))
    }

    @Test
    fun updateTemplateCanRemoveCover() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"ok":true,"id":13}"""))
        client.updateTemplate(
            id = 13, title = "无封面", summary = "", tag = "", payload = "{}",
            cover = null, removeCover = true, kind = "group"
        ).getOrThrow()

        server.takeRequest() // login
        val req = server.takeRequest()
        val body = req.body.readUtf8()
        assertTrue(body.contains("remove_cover"))
        assertTrue(body.contains("group"))
        assertFalse(body.contains("name=\"cover\""))
    }

    @Test
    fun setTemplatePinnedSendsBoolean() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"ok":true,"pinned":true}"""))
        client.setTemplatePinned(13, true).getOrThrow()

        server.takeRequest() // login
        val req = server.takeRequest()
        assertEquals("PUT", req.method)
        assertEquals("/api/v1/admin/templates/13/pin", req.path)
        assertTrue(req.body.readUtf8().contains("\"pinned\":true"))
    }

    @Test
    fun inviteListParses() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"code":"W3U2RH4A","max_uses":1,"uses":0,"expires_at":1799000000,"note":"","created_at":1796500000}]}"""
            )
        )
        val list = client.invites().getOrThrow()
        assertEquals("W3U2RH4A", list[0].code)
        assertEquals(1, list[0].maxUses)
    }

    @Test
    fun createInvitesParsesCodes() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"codes":["AAAAAAAA","BBBBBBBB"]}"""))
        val codes = client.createInvites(2, 1, 30, "").getOrThrow()
        assertEquals(2, codes.size)
        assertEquals("AAAAAAAA", codes[0])
    }

    @Test
    fun logoutClearsToken() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()
        assertNotNull(client.token)

        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        client.logout()
        assertEquals(null, client.token)
        assertTrue(!client.loggedIn)
    }

    @Test
    fun rollEventParsesHit() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"event":{"id":"e1","text":"门外传来敲门声","weight":1,"once":false}}"""))
        val e = client.rollEvent(13L, "chat-1")
        assertEquals("e1", e?.id)
        assertEquals("门外传来敲门声", e?.text)

        server.takeRequest() // login
        val req = server.takeRequest()
        assertEquals("/api/v1/templates/13/event", req.path)
        assertTrue(req.body.readUtf8().contains("\"chat\":\"chat-1\""))
    }

    @Test
    fun rollEventNullWhenServerMisses() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"event":null}"""))
        assertNull(client.rollEvent(13L, "chat-1"))
    }

    /** 本机自建的角色不该去问服务端，白白发一次请求。 */
    @Test
    fun rollEventSkippedForLocalCharacter() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        assertNull(client.rollEvent(0L, "chat-1"))
        assertEquals(1, server.requestCount)
    }

    /** 服务端挂了也不能把这一轮对话带崩。 */
    @Test
    fun rollEventSurvivesServerError() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"db"}"""))
        assertNull(client.rollEvent(13L, "chat-1"))
    }

    /** 没登录就不掷骰。 */
    @Test
    fun rollEventSkippedWhenLoggedOut() = runBlocking {
        assertNull(client.rollEvent(13L, "chat-1"))
        assertEquals(0, server.requestCount)
    }

    /** 管理员能读到完整配置，普通用户拿不到这个接口。 */
    @Test
    fun templateEventsParsesConfig() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(
            MockResponse().setBody(
                """{"id":13,"title":"林晚桐","official":true,"event_chance":8,"event_cooldown":30,
                    "events":[{"id":"e1","text":"门外传来敲门声","weight":2,"once":false}]}"""
            )
        )
        val cfg = client.templateEvents(13L).getOrThrow()
        assertEquals(8, cfg.chance)
        assertEquals(30, cfg.cooldown)
        assertTrue(cfg.official)
        assertEquals(1, cfg.events.size)
        assertEquals(2, cfg.events[0].weight)
    }

    @Test
    fun saveTemplateEventsSendsAllFields() = runBlocking {
        server.enqueue(MockResponse().setBody(sessionJson))
        client.login("a@qq.com", "pass12345").getOrThrow()

        server.enqueue(MockResponse().setBody("""{"ok":true,"events":2}"""))
        val n = client.saveTemplateEvents(
            13L, official = true, chance = 12, cooldown = 45,
            events = listOf(
                com.airoleplay.app.net.EventItem("e1", "门外传来敲门声", 1, false),
                com.airoleplay.app.net.EventItem("e2", "  ", 1, false) // 留空的行不该计数
            )
        ).getOrThrow()
        assertEquals(1, n)

        server.takeRequest() // login
        val req = server.takeRequest()
        assertEquals("PUT", req.method)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"event_chance\":12"))
        assertTrue(body.contains("\"event_cooldown\":45"))
        assertTrue(body.contains("\"official\":true"))
    }
}
