package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.net.CloudClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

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

        val paths = (1..3).map { server.takeRequest().path }
        assertEquals(listOf("/api/v1/auth/login", "/api/v1/me", "/api/v1/auth/refresh"), paths)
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
                    "cover":"/api/v1/templates/3/cover","author":"白露","created_at":1796400000}]}"""
            )
        )
        val list = client.templates().getOrThrow()
        assertEquals(1, list.size)
        assertEquals("引航员莉薇娅", list[0].title)
        assertEquals(12L, list[0].downloads)
        assertTrue(list[0].cover.startsWith("/api/v1/templates/"))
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
}
