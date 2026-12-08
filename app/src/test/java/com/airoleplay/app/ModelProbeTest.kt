package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.CtxSource
import com.airoleplay.app.data.ModelCatalog
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ModelProbeTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>(), quiet = true)
        vm.probeOnlineCatalog = false
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-5",
                format = "openai"
            )
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun pumpUntil(timeoutMs: Long = 8000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return true
            Thread.sleep(30)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return cond()
    }

    // ---------------- 离线表 ----------------

    @Test
    fun builtinTableKnowsCommonModels() {
        val gpt5 = ModelCatalog.lookup("gpt-5")
        assertEquals(400_000, gpt5.contextTokens)
        assertEquals(CtxSource.BUILTIN, gpt5.ctxSource)
        assertTrue(gpt5.reasoning)
        assertTrue(gpt5.supportsEffort)

        val c45 = ModelCatalog.lookup("claude-sonnet-4-5")
        assertEquals(200_000, c45.contextTokens)
        assertTrue(c45.reasoning)
        assertTrue(c45.supportsEffort)

        val g4o = ModelCatalog.lookup("gpt-4o")
        assertEquals(128_000, g4o.contextTokens)
        assertFalse(g4o.reasoning)

        val o3 = ModelCatalog.lookup("o3-mini")
        assertEquals(200_000, o3.contextTokens)
        assertTrue(o3.reasoning)
    }

    @Test
    fun wordBoundaryAvoidsFalsePositives() {
        // "audio3" 不该被 o3 规则命中
        val weird = ModelCatalog.lookup("vendor/audio3-hd")
        assertEquals(CtxSource.NONE, weird.ctxSource)
        assertFalse(weird.reasoning)

        // 名字里写死 256k 的，直接读出来
        val explicit = ModelCatalog.lookup("acme/chat-256k")
        assertEquals(256_000, explicit.contextTokens)
        assertEquals(CtxSource.GUESS, explicit.ctxSource)
    }

    @Test
    fun normalizeMatchesAcrossVendors() {
        assertEquals("gpt-4o", ModelCatalog.normalize("openai/gpt-4o"))
        assertEquals("claude-3-5-sonnet", ModelCatalog.normalize("anthropic/claude-3-5-sonnet-20241022"))
        assertEquals("gpt-4o", ModelCatalog.normalize("GPT-4O"))
        assertEquals("glm-5-4", ModelCatalog.normalize("z-ai/glm-5.4:free"))
    }

    @Test
    fun tokenFormatting() {
        assertEquals("400K", ModelCatalog.fmt(400_000))
        assertEquals("128K", ModelCatalog.fmt(128_000))
        assertEquals("1M", ModelCatalog.fmt(1_048_576))
        assertEquals("2M", ModelCatalog.fmt(2_097_152))
        assertEquals("8K", ModelCatalog.fmt(8_192))
        assertEquals("—", ModelCatalog.fmt(null))
        // 推测值加前缀
        assertEquals("≈256K", ModelCatalog.label(256_000, CtxSource.GUESS))
        assertEquals("256K", ModelCatalog.label(256_000, CtxSource.API))
    }

    // ---------------- 接口解析 ----------------

    @Test
    fun parsesCapabilitiesFromGateway() {
        val body = buildJsonObject {
            put("data", buildJsonArray {
                add(buildJsonObject {
                    put("id", "gpt-5")
                    put("context_length", 400_000)
                    put("supported_parameters", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("reasoning_effort"))
                        add(kotlinx.serialization.json.JsonPrimitive("temperature"))
                    })
                    put("reasoning", buildJsonObject {
                        put("supported_efforts", buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("minimal"))
                            add(kotlinx.serialization.json.JsonPrimitive("low"))
                            add(kotlinx.serialization.json.JsonPrimitive("high"))
                        })
                    })
                })
                add(buildJsonObject {
                    put("id", "gpt-4o")
                    put("context_length", 128_000)
                })
                add(buildJsonObject {
                    put("id", "acme-custom-chat")
                })
            })
        }.toString()
        server.enqueue(MockResponse().setBody(body).setHeader("Content-Type", "application/json"))

        var result: List<com.airoleplay.app.data.ModelOption>? = null
        vm.fetchModels { r -> result = r.getOrNull() }
        assertTrue(pumpUntil { result != null })
        val list = result!!

        val gpt5 = list.first { it.id == "gpt-5" }
        assertEquals(400_000, gpt5.contextTokens)
        assertEquals(CtxSource.API, gpt5.ctxSource)
        assertEquals("400K", gpt5.context)
        assertTrue(gpt5.reasoning)
        assertTrue(gpt5.supportsEffort)
        // 上游给了具体档位就照用，不要覆盖成默认三档
        assertEquals(listOf("minimal", "low", "high"), gpt5.efforts)

        val g4o = list.first { it.id == "gpt-4o" }
        assertEquals(CtxSource.API, g4o.ctxSource)
        assertFalse(g4o.supportsEffort)

        val custom = list.first { it.id == "acme-custom-chat" }
        assertEquals(CtxSource.NONE, custom.ctxSource)
        assertEquals("—", custom.context)
    }

    @Test
    fun fallsBackToBuiltinWhenGatewayIsSilent() {
        val body = """{"data":[{"id":"claude-sonnet-4-5"},{"id":"deepseek-v3"}]}"""
        server.enqueue(MockResponse().setBody(body).setHeader("Content-Type", "application/json"))

        var result: List<com.airoleplay.app.data.ModelOption>? = null
        vm.fetchModels { r -> result = r.getOrNull() }
        assertTrue(pumpUntil { result != null })
        val list = result!!

        val c = list.first { it.id == "claude-sonnet-4-5" }
        assertEquals(CtxSource.BUILTIN, c.ctxSource)
        assertEquals("200K", c.context)

        val d = list.first { it.id == "deepseek-v3" }
        assertEquals("128K", d.context)
    }

    // ---------------- 请求体注入 ----------------

    @Test
    fun reasoningModelSendsEffortAndCompletionTokens() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-5",
                format = "openai",
                reasoningEffort = "low"
            )
        )
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"嗯\"}}]}\n\ndata: [DONE]\n\n")
        )
        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("缺少 reasoning_effort", body.contains("\"reasoning_effort\":\"low\""))
        assertTrue("推理模型该用 max_completion_tokens", body.contains("\"max_completion_tokens\""))
        assertFalse("推理模型不接受自定义 temperature", body.contains("\"temperature\""))
    }

    @Test
    fun plainModelKeepsTemperatureAndDropsEffort() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-4o",
                format = "openai",
                reasoningEffort = "high"
            )
        )
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"嗯\"}}]}\n\ndata: [DONE]\n\n")
        )
        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("普通模型应保留 temperature", body.contains("\"temperature\""))
        assertTrue(body.contains("\"max_tokens\""))
        assertFalse("普通模型不该收到 reasoning_effort", body.contains("reasoning_effort"))
    }

    @Test
    fun claudeThinkingUsesBudget() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("").toString().trimEnd('/'),
                key = "sk-ant",
                model = "claude-sonnet-4-5",
                format = "claude",
                reasoningEffort = "medium"
            )
        )
        val payload = buildJsonObject {
            put("type", "content_block_delta")
            put("delta", buildJsonObject {
                put("type", "text_delta")
                put("text", "「嗯。」")
            })
        }.toString()
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: $payload\n\ndata: [DONE]\n\n")
        )
        vm.startChat("c_shenye", "沈夜")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(body.contains("\"thinking\""))
        assertTrue(body.contains("\"budget_tokens\":2048"))
        assertFalse("开 thinking 时不能再发 temperature", body.contains("\"temperature\""))
        // max_tokens 必须大于 budget
        val mt = Regex("\"max_tokens\":(\\d+)").find(body)?.groupValues?.get(1)?.toInt()
        assertNotNull(mt)
        assertTrue(mt!! > 2048)
    }

    @Test
    fun claudeWithoutEffortStaysPlain() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("").toString().trimEnd('/'),
                key = "sk-ant",
                model = "claude-sonnet-4-5",
                format = "claude",
                reasoningEffort = "auto"
            )
        )
        val payload = buildJsonObject {
            put("type", "content_block_delta")
            put("delta", buildJsonObject {
                put("type", "text_delta")
                put("text", "「嗯。」")
            })
        }.toString()
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: $payload\n\ndata: [DONE]\n\n")
        )
        vm.startChat("c_shenye", "沈夜")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertFalse(body.contains("\"thinking\""))
        assertTrue(body.contains("\"temperature\""))
    }
}
