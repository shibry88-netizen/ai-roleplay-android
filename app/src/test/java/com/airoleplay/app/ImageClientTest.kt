package com.airoleplay.app

import android.app.Application
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.ImageConfig
import com.airoleplay.app.net.ImageClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * 生图接口的兼容性回归。
 *
 * 这一层最容易出问题的地方全在「网关差异」上：
 * 有的回 b64、有的回 url，有的见到 response_format 就 400。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ImageClientTest {

    private lateinit var server: MockWebServer
    private val client = ImageClient()
    private lateinit var chat: ApiConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        chat = ApiConfig(
            base = server.url("/v1").toString().trimEnd('/'),
            key = "sk-chat",
            model = "gpt-4o"
        )
        ApplicationProvider.getApplicationContext<Application>()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val png = ByteArray(700) { (it % 251).toByte() }

    private fun img(model: String = "gpt-image-1") =
        ImageConfig(reuseChatApi = true, model = model, size = "1024x1536", quality = "high")

    @Test
    fun decodesBase64Response() = runBlocking {
        val body = """{"created":1,"data":[{"b64_json":"${Base64.encodeToString(png, Base64.NO_WRAP)}"}]}"""
        server.enqueue(MockResponse().setBody(body).setResponseCode(200))

        val bytes = client.generate(img(), chat, "prompt")

        assertArrayEquals(png, bytes)
        val req = server.takeRequest()
        assertEquals("/v1/images/generations", req.path)
        assertEquals("Bearer sk-chat", req.getHeader("Authorization"))
        val sent = req.body.readUtf8()
        assertTrue(sent.contains("\"size\":\"1024x1536\""))
        assertTrue(sent.contains("\"quality\":\"high\""))
        assertTrue(sent.contains("\"response_format\":\"b64_json\""))
    }

    @Test
    fun downloadsUrlResponse() = runBlocking {
        val link = server.url("/files/a.png").toString()
        server.enqueue(MockResponse().setBody("""{"data":[{"url":"$link"}]}""").setResponseCode(200))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(png)))

        val bytes = client.generate(img(), chat, "prompt")

        assertArrayEquals(png, bytes)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun retriesWithoutResponseFormatOn400() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Unknown parameter: response_format"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"data":[{"b64_json":"${Base64.encodeToString(png, Base64.NO_WRAP)}"}]}""")
        )

        val bytes = client.generate(img(), chat, "prompt")

        assertArrayEquals(png, bytes)
        assertEquals(2, server.requestCount)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("response_format"))
        assertFalse(second.contains("response_format"))
    }

    @Test
    fun authErrorIsNotRetried() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        var caught: IOException? = null
        try {
            runBlocking { client.generate(img(), chat, "prompt") }
        } catch (e: IOException) {
            caught = e
        }
        assertTrue(caught != null && caught!!.message!!.contains("401"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun missingImageFieldExplainsItself() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        var caught: IOException? = null
        try {
            runBlocking { client.generate(img(), chat, "prompt") }
        } catch (e: IOException) {
            caught = e
        }
        assertTrue(caught!!.message!!.contains("空"))
    }

    @Test
    fun ownKeyOverridesChatKey() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"data":[{"b64_json":"${Base64.encodeToString(png, Base64.NO_WRAP)}"}]}""")
        )
        val own = img().copy(reuseChatApi = false, key = "sk-image", base = "")
        client.generate(own, chat, "prompt")
        assertEquals("Bearer sk-image", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun dallE3SizesAreTranslated() {
        assertEquals("1024x1792", client.sizeFor("dall-e-3", "1024x1536"))
        assertEquals("1792x1024", client.sizeFor("dall-e-3", "1536x1024"))
        assertEquals("1024x1024", client.sizeFor("dall-e-3", "1024x1024"))
        assertEquals("1024x1536", client.sizeFor("gpt-image-1", "1024x1536"))
        assertNull(client.sizeFor("gpt-image-1", "随便"))
    }

    @Test
    fun qualityIsTranslatedPerModel() {
        assertEquals("high", client.qualityFor("gpt-image-1", "high"))
        assertEquals("hd", client.qualityFor("dall-e-3", "high"))
        assertEquals("standard", client.qualityFor("dall-e-3", "medium"))
        assertNull(client.qualityFor("gpt-image-1", "auto"))
        assertNull(client.qualityFor("flux-1.1-pro", "hd"))
    }

    @Test
    fun missingBaseFailsBeforeNetwork() {
        var caught: IOException? = null
        try {
            runBlocking {
                client.generate(img(), chat.copy(base = "", key = ""), "prompt")
            }
        } catch (e: IOException) {
            caught = e
        }
        assertTrue(caught!!.message!!.contains("地址"))
        assertEquals(0, server.requestCount)
    }
}
