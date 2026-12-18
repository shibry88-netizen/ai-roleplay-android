package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.GameplayStage
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StateMachine
import com.airoleplay.app.data.StateStage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.SummaryConfig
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
class FlowTest {

    private lateinit var server: MockWebServer
    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList()) }
        vm.saveConfig(
            ApiConfig(
                base = server.url("/v1").toString().trimEnd('/'),
                key = "sk-test",
                model = "gpt-4o",
                format = "openai"
            )
        )
        // 默认关掉摘要：否则攒够记忆会自动多发一个请求，把各用例的 enqueue 队列打乱。
        // 需要测摘要的用例自己开。
        vm.saveSummaryConfig(SummaryConfig(enabled = false))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sseOf(content: String): String {
        val payload = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("delta", buildJsonObject { put("content", content) })
                })
            })
        }.toString()
        return "data: $payload\n\ndata: [DONE]\n\n"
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

    @Test
    fun fullTurn() {
        val reply = "<state>{\"m\":6,\"d\":3,\"de\":0,\"shame\":-1,\"scene\":\"星港 · 观星台\"," +
            "\"thought\":\"他今天不太一样。\",\"reason\":\"你露出了疲惫\"}</state>\n" +
            "*她放下手里的星图。*\n「坐下。别站着说话。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        val before = vm.store.save(saveId)!!.state
        vm.sendMessage("今天好累，能陪我说说话吗？")
        assertTrue("生成未结束", pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        assertEquals(3, chat.messages.size)
        val last = chat.messages.last()
        assertNotNull(last.card)
        assertTrue(last.text.contains("坐下"))
        // 进度写在存档里
        val after = vm.store.save(saveId)!!.state
        assertEquals(before.m + 6, after.m)
        assertEquals(before.d + 3, after.d)
        assertEquals("星港 · 观星台", after.scene)
        // 模板的初始状态一个字节都不许动 —— 这是模板不再泄露存档的根
        assertEquals(before, vm.store.character("c_livia")!!.state)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        val bodyText = request.body.readUtf8()
        listOf("【角色描述】", "【角色设定】", "【当前状态值】", "[m] 心情", "[shame] 羞耻度", "【世界模板】", "【输出格式】")
            .forEach { assertTrue("prompt missing $it", bodyText.contains(it)) }

        val reloaded = AppViewModel(ApplicationProvider.getApplicationContext(), quiet = true)
        assertEquals(3, reloaded.store.chat(chatId)?.messages?.size)
        assertEquals(before.m + 6, reloaded.store.save(saveId)!!.state.m)
    }

    /**
     * 跨日结算：剧情推进到第二天，羞耻度砍半。
     *
     * 用真 ViewModel + 真存档跑，不是给 DaySkip 单独喂参数——要证的是
     * 「提交链路里真的接上了」，包括状态卡增量有没有跟着合并。
     */
    @Test
    fun nextDayHalvesShameOncePerJump() {
        // 第一轮：玩家叙述推进到第二天，模型再给 +2
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                sseOf(
                    "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":2,\"reason\":\"隔了一夜\"}</state>\n" +
                        "第二天早上，她端着一杯温水站在门口。\n「醒了就起来。」"
                )
            )
        )
        // 第二轮：模型自己复述「第二天」，不能再砍一次
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}</state>\n第二天，她还是站在那儿。")
            )
        )
        // 第三轮：又过了一天，可以再次结算
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":-2}</state>\n次日清晨，窗户结着霜。")
            )
        )

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        val before = vm.store.save(saveId)!!.state.shame

        vm.sendMessage("第二天早上，我推开房门")
        assertTrue("第一轮未结束", pumpUntil { !vm.generating })

        // 先加 2 再砍半：46 -> 48 -> 24
        val afterFirst = vm.store.save(saveId)!!.state.shame
        assertEquals((before + 2) / 2, afterFirst)
        val cardOne = vm.store.chat(chatId)!!.messages.last().card!!
        assertEquals(afterFirst, cardOne.shame)
        // 减半必须并进卡片增量，否则旁边还写着 +2
        assertEquals(afterFirst - before, cardOne.dshame)

        vm.sendMessage("后来呢")
        assertTrue("第二轮未结束", pumpUntil { !vm.generating })

        // 相邻轮复述「第二天」，不再结算
        assertEquals(afterFirst, vm.store.save(saveId)!!.state.shame)

        vm.sendMessage("再后来呢")
        assertTrue("第三轮未结束", pumpUntil { !vm.generating })

        // 隔了一轮，再次结算：(24-2)/2 = 11
        assertEquals((afterFirst - 2) / 2, vm.store.save(saveId)!!.state.shame)
    }

    /**
     * 前瞻记忆全链路：第 1 天说「后天去露营」→ 第 2 天轻提 → 第 3 天置顶强提 → 当天不再复读。
     *
     * 这条用例同时盯两件事：计划有没有真的存进存档，以及注入时机对不对
     * （「次日清晨」这一轮就得按新的一天写 prompt，不能等下一轮）。
     */
    @Test
    fun planCountsDownAndIsAnnouncedOnDueDay() {
        fun reply(state: String, text: String = "「嗯。」") = MockResponse()
            .setHeader("Content-Type", "text/event-stream")
            .setBody(sseOf("<state>$state</state>\n$text"))

        val neutral = "{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}"
        repeat(4) { server.enqueue(reply(neutral)) }

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!

        vm.sendMessage("后天我们去露营吧")
        assertTrue(pumpUntil { !vm.generating })
        server.takeRequest(2, TimeUnit.SECONDS)

        val day1 = vm.store.save(saveId)!!
        assertEquals(1, day1.day)
        assertEquals(1, day1.plans.size)
        assertEquals("去露营", day1.plans[0].text)
        assertEquals(3, day1.plans[0].dueDay)

        vm.sendMessage("第二天早上，我醒来")
        assertTrue(pumpUntil { !vm.generating })
        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("提前一天应轻提", req2.contains("【明日约定】") && req2.contains("去露营"))
        assertEquals(2, vm.store.save(saveId)!!.day)

        vm.sendMessage("次日清晨，我收拾背包")
        assertTrue(pumpUntil { !vm.generating })
        val req3 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("当天应置顶", req3.contains("【今日约定】") && req3.contains("去露营"))
        assertTrue("当天首轮应强提", req3.contains("必须主动提起"))
        assertEquals(3, vm.store.save(saveId)!!.day)

        vm.sendMessage("你还记得今天要做什么吗")
        assertTrue(pumpUntil { !vm.generating })
        val req4 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("当天之后仍要知道", req4.contains("【今日约定】"))
        assertFalse("同一天不该反复强提", req4.contains("必须主动提起"))
    }

    @Test
    fun retryDoesNotAdvanceDayTwice() {
        val neutral = "{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}"
        repeat(3) {
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream")
                    .setBody(sseOf("<state>$neutral</state>\n「嗯。」"))
            )
        }

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!

        vm.sendMessage("后天我们去露营吧")
        assertTrue(pumpUntil { !vm.generating })

        vm.sendMessage("第二天早上，我醒来")
        assertTrue(pumpUntil { !vm.generating })
        assertEquals(2, vm.store.save(saveId)!!.day)

        // 重发同一轮：rounds 没变，不能再加一天，也不能重复建计划
        vm.retryLast()
        assertTrue(pumpUntil { !vm.generating })
        assertEquals("重试不该再推一天", 2, vm.store.save(saveId)!!.day)
        assertEquals(1, vm.store.save(saveId)!!.plans.size)
    }

    @Test
    fun groupTurn() {
        val reply = "<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0,\"reason\":\"气氛缓和\"}</state>\n" +
            "莉薇娅：先把湿外套脱了。\n沈夜：热水在炉子上，自己倒。"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("g_nightboat", "夜航船")
        vm.sendMessage("@莉薇娅 @沈夜 外面雨太大了")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        val ai = chat.messages.filter { it.role == "ai" }.drop(1) // 第一条是开场白
        assertEquals(2, ai.size)
        assertTrue(ai.any { it.speakerName == "莉薇娅" && it.text.contains("湿外套") })
        assertTrue(ai.any { it.speakerName == "沈夜" && it.text.contains("热水") })
        assertNotNull(ai.last().card)
        assertTrue(ai.dropLast(1).all { it.card == null })

        val bodyText = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(bodyText.contains("本轮只让 莉薇娅、沈夜 回应"))
    }

    /**
     * 三人以上群聊：成员完整设定必须进提示词，输出按 <turn> 拆成各自的气泡，
     * 下一轮历史里每句都带说话人前缀，模型才不会再串台。
     */
    @Test
    fun groupTurnUsesMemberCardsAndTurnProtocol() {
        val reply = "<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0,\"reason\":\"气氛缓和\"}</state>\n" +
            "<turn name=\"莉薇娅\">*把湿外套挂好*「先进来。」</turn>\n" +
            "<turn name=\"沈夜\">「热水在炉子上。」</turn>"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("g_nightboat", "夜航船")
        vm.sendMessage("@莉薇娅 @沈夜 外面雨太大了")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        val ai = chat.messages.filter { it.role == "ai" }.drop(1)
        assertEquals(2, ai.size)
        assertEquals("莉薇娅", ai[0].speakerName)
        assertEquals("沈夜", ai[1].speakerName)
        assertTrue(ai[0].text.contains("湿外套"))
        assertTrue(ai[1].text.contains("热水"))
        assertNotNull(ai.last().card)
        assertTrue(ai[0].card == null)

        val body1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("三人群聊要带每位成员的完整设定", body1.contains("【各人设定】"))
        assertTrue(body1.contains("星港最年轻的引航员"))
        assertTrue(body1.contains("旧书店的第二代主人"))
        assertTrue("输出格式要示范 <turn>", body1.contains("<turn name="))

        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))
        vm.sendMessage("那我不客气了")
        assertTrue(pumpUntil { !vm.generating })
        val body2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("群聊历史要带说话人前缀", body2.contains("莉薇娅："))
        assertTrue(body2.contains("沈夜："))
    }

    /** 模型写出名单外的说话人时，带着问题重试一次，不能把话塞给上一位。 */
    @Test
    fun groupRetriesUnknownSpeakerOnce() {
        val bad = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n" +
            "<turn name=\"路人甲\">外面雨很大。</turn>"
        val good = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n" +
            "<turn name=\"莉薇娅\">*看了一眼门口*「先进来。」</turn>"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(bad)))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(good)))

        val chatId = vm.startChat("g_nightboat", "夜航船")
        vm.sendMessage("@莉薇娅 外面雨太大了")
        assertTrue(pumpUntil { !vm.generating })

        val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!
        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertTrue(req1.body.readUtf8().contains("外面雨太大了"))
        val retryBody = req2.body.readUtf8()
        assertTrue(retryBody.contains("不存在的角色名"))

        val ai = vm.store.chat(chatId)!!.messages.filter { it.role == "ai" }.drop(1)
        assertEquals(1, ai.size)
        assertEquals("莉薇娅", ai.last().speakerName)
        assertTrue(ai.last().text.contains("先进来"))
    }

    /**
     * 循序渐进玩法：先只认识主角阿澄，聊满第一幕才解锁柏舟。
     * 验证提示词里未解锁角色完全不出现、阶段推进写入存档、解锁后全卡注入并强制新角色开口。
     */
    @Test
    fun stagedGameplayUnlocksCastByStage() {
        val a = Character(
            id = "c_stage_a", name = "阿澄", tagline = "住在楼下的花店店主",
            desc = "阿澄的完整设定：说话轻，喜欢在窗台晒干花。", persona = "温和细心", greeting = "「你来了。」"
        )
        val b = Character(
            id = "c_stage_b", name = "柏舟", tagline = "雨夜来客",
            desc = "柏舟的完整设定：沉默寡言，总带着一身雨水。", persona = "冷淡寡言"
        )
        val gp = Gameplay(
            title = "逐层认识",
            stages = listOf(
                GameplayStage(title = "初遇", goal = "认识阿澄并取得信任", cast = listOf("阿澄"), rounds = 1),
                GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"), rounds = 2)
            )
        )
        val g = GroupChat(
            id = "g_stage_1", name = "逐层认识", memberIds = listOf(a.id, b.id),
            desc = "两个人在不同时间走进同一间屋子", gameplay = gp
        )
        vm.store.upsertCharacter(a)
        vm.store.upsertCharacter(b)
        vm.saveGroup(g)
        try {
            val reply1 = "<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0,\"stageDone\":false}</state>\n" +
                "<turn name=\"阿澄\">*抬眼*「你来了，先进来坐。」</turn>"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply1)))
            val chatId = vm.startChat(g.id, g.name, null)
            val saveId = vm.store.chat(chatId)!!.saveId!!
            vm.sendMessage("你好")
            assertTrue(pumpUntil { !vm.generating })

            val body1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body1.contains("第 1/2 阶段"))
            assertTrue(body1.contains("认识阿澄并取得信任"))
            assertTrue(body1.contains("阿澄的完整设定"))
            assertFalse("未解锁的柏舟不能出现在提示词里", body1.contains("柏舟"))
            assertEquals("聊满第一幕轮数自动进入第 2 阶段", 1, vm.store.save(saveId)!!.gameplayStage)
            assertEquals(0, vm.store.save(saveId)!!.gameplayStageRounds)

            val reply2 = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n" +
                "<turn name=\"阿澄\">「这位是柏舟，刚从雨里进来。」</turn>\n" +
                "<turn name=\"柏舟\">*点头*「你好。」</turn>"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply2)))
            vm.sendMessage("还有谁？")
            assertTrue(pumpUntil { !vm.generating })

            val body2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body2.contains("第 2/2 阶段"))
            assertTrue(body2.contains("认识柏舟"))
            assertTrue(body2.contains("本阶段新登场/新认识的角色：柏舟"))
            assertTrue(body2.contains("柏舟的完整设定"))
            assertTrue(body2.contains("本轮必须让刚登场的 柏舟"))
            assertTrue(body2.contains("阿澄的完整设定"))

            val ai = vm.store.chat(chatId)!!.messages.filter { it.role == "ai" }
            assertTrue(ai.any { it.speakerName == "阿澄" && it.text.contains("这位是柏舟") })
            assertTrue(ai.any { it.speakerName == "柏舟" && it.text.contains("你好") })
            assertEquals("第二幕还要聊两轮", 1, vm.store.save(saveId)!!.gameplayStage)
            assertEquals(1, vm.store.save(saveId)!!.gameplayStageRounds)
        } finally {
            vm.deleteGroup(g.id)
            vm.deleteCharacter(a.id)
            vm.deleteCharacter(b.id)
        }
    }

    /** 未解锁角色被模型写进输出时，按名单外角色拦下重试一次，不能提前登场。 */
    @Test
    fun stagedLockedCastCannotSpeakBeforeUnlock() {
        val a = Character(id = "c_stage_a2", name = "阿澄", desc = "阿澄的完整设定", persona = "温和")
        val b = Character(id = "c_stage_b2", name = "柏舟", desc = "柏舟的完整设定", persona = "冷淡")
        val gp = Gameplay(
            stages = listOf(
                GameplayStage(title = "初遇", goal = "认识阿澄", cast = listOf("阿澄"), rounds = 2),
                GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"), rounds = 2)
            )
        )
        val g = GroupChat(id = "g_stage_2", name = "锁幕测试", memberIds = listOf(a.id, b.id), gameplay = gp)
        vm.store.upsertCharacter(a)
        vm.store.upsertCharacter(b)
        vm.saveGroup(g)
        try {
            val bad = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n" +
                "<turn name=\"柏舟\">*推门进来*「我来了。」</turn>"
            val good = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n" +
                "<turn name=\"阿澄\">*放下手里的花*「欢迎。」</turn>"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(bad)))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(good)))
            val chatId = vm.startChat(g.id, g.name, null)
            vm.sendMessage("有人吗？")
            assertTrue(pumpUntil { !vm.generating })

            val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertFalse("第一轮提示词看不到未解锁角色", req1.contains("柏舟"))
            assertTrue("重试请求要带上名单外角色的问题", req2.contains("不存在的角色名"))
            val ai = vm.store.chat(chatId)!!.messages.filter { it.role == "ai" }
            assertTrue(ai.none { it.speakerName == "柏舟" })
            assertTrue(ai.any { it.speakerName == "阿澄" && it.text.contains("欢迎") })
            val save = vm.store.save(vm.store.chat(chatId)!!.saveId!!)!!
            assertEquals(0, save.gameplayStage)
            assertEquals(1, save.gameplayStageRounds)
        } finally {
            vm.deleteGroup(g.id)
            vm.deleteCharacter(a.id)
            vm.deleteCharacter(b.id)
        }
    }

    @Test
    fun claudeTurn() {
        vm.saveConfig(
            ApiConfig(
                base = server.url("").toString().trimEnd('/'),
                key = "sk-ant",
                model = "claude-sonnet-4-5",
                format = "claude"
            )
        )
        val payload = buildJsonObject {
            put("type", "content_block_delta")
            put("delta", buildJsonObject {
                put("type", "text_delta")
                put("text", "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」")
            })
        }.toString()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("event: content_block_delta\ndata: $payload\n\ndata: [DONE]\n\n")
        )

        val chatId = vm.startChat("c_shenye", "沈夜")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        assertTrue(chat.messages.last().text.contains("嗯"))
        val req = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/v1/messages", req.path)
        assertEquals("sk-ant", req.getHeader("x-api-key"))
        val bodyText = req.body.readUtf8()
        assertTrue(bodyText.contains("\"system\""))
        assertTrue(bodyText.contains("\"stream\":true"))
    }

    /** 网关把 UTF-8 当 cp1252 解码时，正文和状态字段都会变成 å¥¹æŠ¬ 这种形态。 */
    private fun mojibake(original: String): String =
        String(original.toByteArray(Charsets.UTF_8), charset("windows-1252"))

    @Test
    fun repairsMojibakeFromGateway() {
        val origin = "她抬了下眼，什么都没说。"
        val broken = mojibake(origin)
        val thought = mojibake("他今天有点怪。")
        val reply = "<state>{\"m\":-5,\"d\":0,\"de\":0,\"shame\":8," +
            "\"scene\":\"$broken\",\"thought\":\"$thought\",\"reason\":\"$broken\"}</state>\n$broken"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("我走了")
        assertTrue(pumpUntil { !vm.generating })

        val last = vm.store.chat(chatId)!!.messages.last()
        assertEquals("正文应被还原", origin, last.text)
        val card = last.card!!
        assertEquals("状态理由应被还原", origin, card.reason)
        assertEquals("场景应被还原", origin, card.scene)
        assertEquals("内心应被还原", "他今天有点怪。", card.thought)
        assertEquals(-5, card.dm)

        // 下一轮发给模型的历史里不能再出现乱码，否则会自我强化
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」"))
        )
        vm.sendMessage("嗯？")
        assertTrue(pumpUntil { !vm.generating })

        server.takeRequest(2, TimeUnit.SECONDS)
        val second = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("历史里应含正常中文", second.contains("她抬了下眼"))
        assertFalse("历史里不该含拉丁乱码", second.contains("å¥¹"))
    }

    @Test
    fun retryReplacesFailedMessage() {        server.enqueue(MockResponse().setResponseCode(500).setBody("{\"error\":\"boom\"}"))
        val chatId = vm.startChat("c_alan", "阿岚")
        vm.sendMessage("在吗")
        assertTrue(pumpUntil { !vm.generating })
        val failed = vm.store.chat(chatId)!!.messages.last()
        assertTrue(failed.failed)

        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("<state>{\"m\":2,\"d\":1,\"de\":0,\"shame\":0}</state>\n「在。」"))
        )
        vm.retryLast()
        assertTrue(pumpUntil { !vm.generating })
        val chat = vm.store.chat(chatId)!!
        assertEquals(0, chat.messages.count { it.failed })
        assertTrue(chat.messages.last().text.contains("在"))
        assertEquals(3, chat.messages.size)
    }

    /** 补充设定不是「开场白附赠」，而是每一轮都要重新拼进 system prompt。 */
    @Test
    fun supplementRidesAlongOnEveryTurn() {
        val reply = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n「嗯。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val c = vm.store.character("c_livia")!!
        vm.store.upsertCharacter(c.copy(supplement = "她其实怕水，别写她游泳。"))

        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("去海边吧")
        assertTrue(pumpUntil { !vm.generating })
        vm.sendMessage("那算了，回去")
        assertTrue(pumpUntil { !vm.generating })

        repeat(2) { round ->
            val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue("第 ${round + 1} 轮 prompt 缺【补充设定】", body.contains("【补充设定】"))
            assertTrue("第 ${round + 1} 轮丢了补充设定的正文", body.contains("她其实怕水，别写她游泳。"))
            assertTrue("补充设定应排在表演要求之前", body.indexOf("【补充设定】") < body.indexOf("【表演要求】"))
        }
    }

    /** 旁白规则必须真的进了发给模型的请求体，而不是只存在于 Prompt.build 里。 */
    @Test
    fun narrationRuleReachesTheModel() {
        val reply = "<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}</state>\n「回来了。」"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("（推门进来，外套还在滴水）我回来了")
        assertTrue(pumpUntil { !vm.generating })

        val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue("请求体里没有旁白规则", body.contains("圆括号（）里是旁白"))
        // 光说「这是旁白」不够：必须写明她对旁白里的暗中举动无从得知
        assertTrue("请求体里缺少知情边界", body.contains("她一律不知道"))
        assertTrue("编号应顺延到 3", body.contains("3. 回复 2-5 句"))
        // 旁白要在输入端就打标，不能只靠 system 里一条规则
        // 「推门进来」现在归到场外事实那一类，断言放宽到「打了标」即可
        assertTrue("玩家消息里的旁白没有打标", body.contains("旁白·"))
    }

    /**
     * 摘要整条链路：攒够记忆 → 后台请求 → 清洗 → 写回存档。
     *
     * 这里是唯一能证明「摘要真的会被触发并落盘」的地方——纯函数测试只覆盖了
     * 判定与提示词，接线错了它们照样全绿。
     */
    @Test
    fun summaryIsGeneratedAndStored() {
        vm.saveConfig(vm.store.config.value.copy(memoryRounds = 2))
        vm.saveSummaryConfig(
            SummaryConfig(enabled = true, reuseChatApi = true, everyMemories = 1, maxChars = 300)
        )

        val reply = "<state>{\"m\":1,\"d\":1,\"de\":0,\"shame\":0}</state>\n「嗯。」"
        repeat(2) {
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply))
            )
        }
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("她答应周末去看海。"))
        )

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!

        vm.sendMessage("第一句")
        assertTrue(pumpUntil { !vm.generating })
        vm.sendMessage("第二句")
        assertTrue(pumpUntil { !vm.generating })

        // 摘要跑在独立协程里，不阻塞回复；这里等它落盘
        assertTrue("摘要没有写回存档", pumpUntil(6000) { vm.store.save(saveId)!!.summary.isNotBlank() })
        assertEquals("她答应周末去看海。", vm.store.save(saveId)!!.summary)
        assertTrue("压过的条数要推进，否则会反复压同一条", vm.store.save(saveId)!!.summarizedCount >= 1)
    }

    /** 清空记忆必须连摘要一起清，否则用户点完「清空」她仍然记得。 */
    @Test
    fun clearingMemoriesWipesSummaryToo() {
        vm.saveConfig(vm.store.config.value.copy(memoryRounds = 2))
        vm.saveSummaryConfig(
            SummaryConfig(enabled = true, reuseChatApi = true, everyMemories = 1, maxChars = 300)
        )

        val reply = "<state>{\"m\":1,\"d\":1,\"de\":0,\"shame\":0}</state>\n「嗯。」"
        repeat(2) {
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply))
            )
        }
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(sseOf("她答应周末去看海。"))
        )

        val chatId = vm.startChat("c_livia", "莉薇娅")
        val saveId = vm.store.chat(chatId)!!.saveId!!
        vm.sendMessage("第一句")
        assertTrue(pumpUntil { !vm.generating })
        vm.sendMessage("第二句")
        assertTrue(pumpUntil { !vm.generating })
        assertTrue(pumpUntil(6000) { vm.store.save(saveId)!!.summary.isNotBlank() })

        vm.store.clearMemories("c_livia")

        assertTrue("摘要没被清掉", vm.store.save(saveId)!!.summary.isBlank())
        assertEquals(0, vm.store.save(saveId)!!.summarizedCount)
    }

    /**
     * 旁白不能借记忆还魂。
     *
     * 就算当轮 prompt 标好了「她无从得知」，只要记忆里写着「你说：趁她没发现，我订了两张票」，
     * 下一轮她就会从【记忆】里读到这条事实。这条链路必须端到端验一次。
     */
    @Test
    fun secretAsideNeverEntersMemory() {
        vm.saveConfig(vm.store.config.value.copy(memoryRounds = 2))
        val reply = "<state>{\"m\":1,\"d\":1,\"de\":0,\"shame\":0}</state>\n「嗯。」"
        repeat(2) {
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply))
            )
        }

        vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("第一句")
        assertTrue(pumpUntil { !vm.generating })
        // 第 2 轮正好是记忆生成轮，让旁白出现在这一轮才能验到过滤
        vm.sendMessage("（趁她没发现，我订了两张电影票）")
        assertTrue(pumpUntil { !vm.generating })

        val mems = vm.store.data.value.memories.filter { it.ownerId == "c_livia" }
        assertTrue("这一轮应当生成记忆", mems.isNotEmpty())
        assertFalse("旁白里的暗中举动进了记忆", mems.any { it.text.contains("电影票") })
        assertTrue("剥空之后应记成「你没有开口」", mems.any { it.text.contains("没有开口") })
    }

    /**
     * 防断续标记分片到达：真网关是边生成边转发的，`<<<AT_END>` 很可能被拆成
     * `<<<AT_B` + `EG>` 两个 delta。流式显示要一直干净，落库的正文也要干净。
     */
    @Test
    fun antiTruncationMarkersSplitAcrossChunksNeverReachBubble() {
        fun sseChunks(vararg parts: String): String = buildString {
            parts.forEach { p ->
                val payload = buildJsonObject {
                    put("choices", buildJsonArray {
                        add(buildJsonObject {
                            put("delta", buildJsonObject { put("content", p) })
                        })
                    })
                }.toString()
                append("data: $payload\n\n")
            }
            append("data: [DONE]\n\n")
        }

        val neutral = "{\"m\":0,\"d\":0,\"de\":0,\"shame\":0}"
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(
                    sseChunks(
                        "<state>$neutral</state>\n",
                        "她笑了。<<<AT_B",
                        "EG>然后转身。\n",
                        "{\"m\":0,\"d\":0,\"de"
                    )
                )
        )

        val chatId = vm.startChat("c_livia", "莉薇娅")
        vm.sendMessage("你怎么了")

        var leaked: String? = null
        assertTrue(
            "这一轮未结束",
            pumpUntil {
                if (vm.streamingText.contains("<<") || vm.streamingText.contains("AT_")) {
                    leaked = vm.streamingText
                }
                !vm.generating
            }
        )
        assertTrue("流式过程中漏出了标记：$leaked", leaked == null)

        val msg = vm.store.chat(chatId)!!.messages.last { it.role == "ai" }
        assertFalse("标记不能进气泡", msg.text.contains("AT_"))
        assertFalse("尖括号不能进气泡", msg.text.contains("<<"))
        assertFalse("半截 JSON 不能进气泡", msg.text.contains("\"m\""))
        assertTrue("正文要留住", msg.text.contains("她笑了"))
        assertTrue("标记两侧要接上", msg.text.contains("然后转身"))
    }

    /**
     * 单人状态机：数值驱动阶段，提示词只出现当前阶段的行为；单轮越级会被夹回相邻阶段。
     */
    @Test
    fun singleStateMachineSwitchesBehaviorAndClampsStep() {
        val machine = StateMachine(
            name = "好感阶段",
            stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 4),
            stages = listOf(
                StateStage(name = "戒备", min = 0, behavior = "戒备行为：只答必要的话"),
                StateStage(name = "熟悉", min = 22, behavior = "熟悉行为：愿意分享日常"),
                StateStage(name = "信任", min = 24, behavior = "信任行为：主动照顾你")
            )
        )
        val c = Character(id = "c_sm_1", name = "林晚", desc = "慢热的邻居", stateMachine = machine)
        vm.store.upsertCharacter(c)
        try {
            val chatId = vm.startChat(c.id, c.name)
            val saveId = vm.store.chat(chatId)!!.saveId!!

            // 模型给 +4：20 -> 24 本会越过「熟悉」直接进「信任」，应夹回「熟悉」门槛 22
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond\":4}}</state>\n她看了你一眼。")
                )
            )
            vm.sendMessage("你好")
            assertTrue("第一轮未结束", pumpUntil { !vm.generating })

            val body1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body1.contains("【状态机】"))
            assertTrue(body1.contains("当前阶段：戒备"))
            assertTrue(body1.contains("戒备行为：只答必要的话"))
            assertTrue(body1.contains("下一阶段：熟悉"))
            assertFalse("未到的阶段行为不能提前出现", body1.contains("熟悉行为"))
            assertFalse(body1.contains("信任行为"))
            assertTrue(body1.contains("[bond]"))

            val save1 = vm.store.save(saveId)!!
            assertEquals("一轮最多跨一个状态，落到下一阶段门槛", 22, save1.state.vars["bond"])
            val msg1 = vm.store.chat(chatId)!!.messages.last()
            assertEquals(2, msg1.card!!.dvars["bond"])
            assertTrue("阶段切换要有提示", vm.banner?.contains("进入「熟悉」阶段") == true)
            assertTrue(vm.machineSummary(save1, save1.character(c.id), null).contains("熟悉"))

            // 第二轮：提示词换成当前阶段的行为，不再出现上一阶段的行为，也不泄露最终阶段
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond\":4}}</state>\n她坐近了一点。")
                )
            )
            vm.sendMessage("今天好累")
            assertTrue("第二轮未结束", pumpUntil { !vm.generating })

            val body2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body2.contains("当前阶段：熟悉"))
            assertTrue(body2.contains("熟悉行为：愿意分享日常"))
            assertTrue(body2.contains("下一阶段：信任"))
            assertFalse(body2.contains("信任行为：主动照顾你"))
            assertFalse(body2.contains("戒备行为"))
            val save2 = vm.store.save(saveId)!!
            assertEquals("22 + 4 = 26 进入信任", 26, save2.state.vars["bond"])
            assertTrue(vm.banner?.contains("进入「信任」阶段") == true)
        } finally {
            vm.deleteCharacter(c.id)
        }
    }

    /**
     * 双人与普通群聊明确不加状态机：角色卡即使带着，也不进提示词、不落数值。
     */
    @Test
    fun duoAndGroupIgnoreStateMachine() {
        fun withMachine(id: String, name: String) = Character(
            id = id, name = name, desc = "${name}的设定",
            stateMachine = StateMachine(
                name = "好感阶段",
                stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 4),
                stages = listOf(
                    StateStage(name = "戒备", min = 0, behavior = "状态机行为：保持距离"),
                    StateStage(name = "熟悉", min = 40, behavior = "状态机行为：愿意搭话")
                )
            )
        )
        val a = withMachine("c_sm_g1", "甲")
        val b = withMachine("c_sm_g2", "乙")
        val d = withMachine("c_sm_g3", "丙")
        val g = GroupChat(id = "g_sm_1", name = "普通群聊", memberIds = listOf(a.id, b.id, d.id), desc = "三个人")
        val duo = GroupChat(id = "g_sm_2", name = "双人测试", memberIds = listOf(a.id, b.id), desc = "两人")
        listOf(a, b, d).forEach { vm.store.upsertCharacter(it) }
        vm.saveGroup(g)
        vm.saveGroup(duo)
        try {
            val chatId = vm.startChat(g.id, g.name)
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond\":4}}</state>\n<turn name=\"甲\">「嗯。」</turn>\n<turn name=\"乙\">「好。」</turn>")
                )
            )
            vm.sendMessage("在吗")
            assertTrue(pumpUntil { !vm.generating })
            val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertFalse("普通群聊不注入状态机", body.contains("【状态机】"))
            assertFalse(body.contains("状态机行为"))
            val save = vm.store.save(vm.store.chat(chatId)!!.saveId!!)!!
            assertFalse("普通群聊不写状态机数值", save.state.vars.containsKey("bond"))

            val duoChat = vm.startChat(duo.id, duo.name)
            val duoSave = vm.store.save(vm.store.chat(duoChat)!!.saveId!!)!!
            assertEquals("双人不显示状态机摘要", "", vm.machineSummary(duoSave, null, duo))
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond\":4}}</state>\n<turn name=\"甲\">「嗯。」</turn>\n<turn name=\"乙\">「好。」</turn>")
                )
            )
            vm.sendMessage("在吗")
            assertTrue(pumpUntil { !vm.generating })
            val duoBody = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertFalse("双人不注入状态机", duoBody.contains("【状态机】"))
            assertFalse(duoBody.contains("状态机行为"))
            assertFalse(vm.store.save(vm.store.chat(duoChat)!!.saveId!!)!!.state.vars.containsKey("bond"))
        } finally {
            vm.deleteGroup(g.id)
            vm.deleteGroup(duo.id)
            listOf(a.id, b.id, d.id).forEach { vm.deleteCharacter(it) }
        }
    }

    /**
     * 渐进玩法：每个角色各带一条状态机，未解锁角色的状态机不出现；解锁后按各自的键独立变化。
     */
    @Test
    fun stagedGameplayMachinesFollowUnlockAndSeparateVars() {
        val a = Character(
            id = "c_sm_p1", name = "阿澄", desc = "阿澄的完整设定",
            stateMachine = StateMachine(
                name = "阿澄好感",
                stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 4),
                stages = listOf(
                    StateStage(name = "戒备", min = 0, behavior = "阿澄戒备行为"),
                    StateStage(name = "熟悉", min = 22, behavior = "阿澄熟悉行为")
                )
            )
        )
        val b = Character(
            id = "c_sm_p2", name = "柏舟", desc = "柏舟的完整设定",
            stateMachine = StateMachine(
                name = "柏舟好感",
                stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 10, pace = 4),
                stages = listOf(
                    StateStage(name = "冷淡", min = 0, behavior = "柏舟冷淡行为"),
                    StateStage(name = "缓和", min = 30, behavior = "柏舟缓和行为")
                )
            )
        )
        val gp = Gameplay(
            stages = listOf(
                GameplayStage(title = "初遇", goal = "认识阿澄", cast = listOf("阿澄"), rounds = 1),
                GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"), rounds = 1)
            )
        )
        val g = GroupChat(id = "g_sm_p", name = "渐进状态机", memberIds = listOf(a.id, b.id), gameplay = gp)
        vm.store.upsertCharacter(a)
        vm.store.upsertCharacter(b)
        vm.saveGroup(g)
        try {
            val chatId = vm.startChat(g.id, g.name)
            val saveId = vm.store.chat(chatId)!!.saveId!!
            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond_1\":4},\"stageDone\":false}</state>\n<turn name=\"阿澄\">「你来了。」</turn>")
                )
            )
            vm.sendMessage("你好")
            assertTrue(pumpUntil { !vm.generating })
            val body1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body1.contains("【状态机】"))
            assertTrue(body1.contains("《阿澄》"))
            assertTrue(body1.contains("阿澄戒备行为"))
            assertTrue(body1.contains("bond_1"))
            assertFalse("未解锁的柏舟连状态机都不出现", body1.contains("柏舟"))
            assertFalse(body1.contains("阿澄熟悉行为"))
            val save1 = vm.store.save(saveId)!!
            assertEquals(24, save1.state.vars["bond_1"])
            assertEquals(1, save1.gameplayStage)
            assertTrue(vm.banner?.contains("进入第 2 阶段") == true)
            assertTrue(vm.banner?.contains("阿澄：进入「熟悉」阶段") == true)

            server.enqueue(
                MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    sseOf("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0,\"v\":{\"bond_1\":0,\"bond_2\":4}}</state>\n<turn name=\"阿澄\">「这位是柏舟。」</turn>\n<turn name=\"柏舟\">「你好。」</turn>")
                )
            )
            vm.sendMessage("还有谁")
            assertTrue(pumpUntil { !vm.generating })
            val body2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
            assertTrue(body2.contains("《阿澄》"))
            assertTrue(body2.contains("阿澄熟悉行为"))
            assertFalse(body2.contains("阿澄戒备行为"))
            assertTrue(body2.contains("《柏舟》"))
            assertTrue(body2.contains("柏舟冷淡行为"))
            assertFalse("柏舟的未来阶段行为不能提前出现", body2.contains("柏舟缓和行为"))
            assertTrue(body2.contains("bond_1"))
            assertTrue(body2.contains("bond_2"))
            val save2 = vm.store.save(saveId)!!
            assertEquals(24, save2.state.vars["bond_1"])
            assertEquals(14, save2.state.vars["bond_2"])
        } finally {
            vm.deleteGroup(g.id)
            vm.deleteCharacter(a.id)
            vm.deleteCharacter(b.id)
        }
    }

}
