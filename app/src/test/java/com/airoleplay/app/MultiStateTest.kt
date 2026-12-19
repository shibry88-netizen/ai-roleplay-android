package com.airoleplay.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.ApiConfig
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Fact
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.SummaryConfig
import com.airoleplay.app.domain.DuoMember
import com.airoleplay.app.domain.Prompt
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * 多角色模式（双人 / 群聊 / 玩法）每人一份独立状态 + 每人一张状态卡。
 *
 * 关键口径：在场角色越多，状态区、状态块与状态卡数量都跟着增加；
 * 谁的状态只写进谁的状态块，不再全群共用一份。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MultiStateTest {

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

    private fun turn(name: String, state: String, body: String): String =
        "<turn name=\"$name\">\n<state>$state</state>\n$body\n</turn>"

    /** 提示词里每个在场角色各占一组状态与自定义数值，人数越多段落越多。 */
    @Test
    fun promptShowsPerMemberStatesAndPerTurnStateBlocks() {
        val text = Prompt.build(
            name = "测试群",
            desc = "一间旧书店",
            persona = "", scenario = "", greeting = "", example = "",
            state = CharState(),
            worlds = emptyList(), memories = emptyList(), isGroup = true,
            memberNames = listOf("甲", "乙", "丙"),
            members = listOf(
                DuoMember("甲", CharState(m = 71, thought = "甲的心事"), stats = listOf(StatDef("trust", "信任", start = 20))),
                DuoMember("乙", CharState(m = 22, thought = "乙的心事"), stats = listOf(StatDef("alert", "警戒", start = 10))),
                DuoMember("丙", CharState(m = 45), facts = listOf(Fact("称呼", "阿丙")))
            )
        )
        assertTrue(text.contains("在场 3 人各有一组"))
        assertTrue(text.contains("《甲》[m] 心情 71"))
        assertTrue(text.contains("《乙》[m] 心情 22"))
        assertTrue(text.contains("《丙》[m] 心情 45"))
        assertTrue(text.contains("《甲》上一轮没说完的心里话：甲的心事"))
        assertTrue(text.contains("《乙》上一轮没说完的心里话：乙的心事"))
        assertTrue(text.contains("- 《甲》信任（trust）"))
        assertTrue(text.contains("- 《乙》警戒（alert）"))
        assertTrue(text.contains("以上 3 组数值与心里话互不相干"))
        assertTrue(text.contains("每个开口的角色都要在段内第一行写自己的状态块"))
        assertTrue(text.contains("状态块数量与开口人数一致"))
        // 示例里每个 `<turn>` 都带一个 `<state>`，不能再只在最外层写一个
        val examplePart = text.substringAfter("示例（只示范格式")
        assertEquals(2, Regex("<state>").findAll(examplePart).count())
    }

    /** 三人群聊：两个开口的人各更新自己的数值，没开口的保留原值；一轮出三张状态卡。 */
    @Test
    fun groupTurnGivesEveryMemberOwnStateAndCard() {
        val liviaBefore = vm.store.character("c_livia")!!.state
        val shenBefore = vm.store.character("c_shenye")!!.state
        val alanBefore = vm.store.character("c_alan")!!.state

        val reply = turn(
            "莉薇娅",
            """{"m":5,"d":2,"de":0,"shame":-1,"scene":"客舱","thought":"雨真大","reason":"你淋湿了"}""",
            "*把外套递过来*「先进来。」"
        ) + "\n" + turn(
            "沈夜",
            """{"m":-2,"d":0,"de":0,"shame":1,"thought":"水快开了","reason":"被打断了"}""",
            "「热水在炉子上。」"
        )
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

        val chatId = vm.startChat("g_nightboat", "夜航船")
        vm.sendMessage("@莉薇娅 @沈夜 外面雨太大了")
        assertTrue(pumpUntil { !vm.generating })

        val chat = vm.store.chat(chatId)!!
        val ai = chat.messages.filter { it.role == "ai" }.drop(1)
        assertEquals(2, ai.size)
        val last = ai.last()
        assertNotNull(last.card)
        assertEquals("3 人各一张状态卡", 3, last.cards.size)
        assertEquals(listOf("莉薇娅", "沈夜", "阿岚"), last.cards.map { it.ownerName })
        val liviaCard = last.cards.first { it.ownerName == "莉薇娅" }
        val shenCard = last.cards.first { it.ownerName == "沈夜" }
        val alanCard = last.cards.first { it.ownerName == "阿岚" }
        assertEquals(5, liviaCard.dm)
        assertEquals("雨真大", liviaCard.thought)
        assertEquals(-2, shenCard.dm)
        assertEquals("水快开了", shenCard.thought)
        assertEquals("本轮未开口", alanCard.reason)
        assertEquals("", alanCard.thought)
        assertEquals(0, alanCard.dm)

        val save = vm.store.save(chat.saveId)!!
        assertEquals(liviaBefore.m + 5, save.stateOf("c_livia").m)
        assertEquals(liviaBefore.d + 2, save.stateOf("c_livia").d)
        assertEquals(shenBefore.m - 2, save.stateOf("c_shenye").m)
        assertEquals("没有开口的人状态不能被带着一起改", alanBefore, save.stateOf("c_alan"))

        // 本轮请求的提示词里三个人各有一组初始数值
        val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(req1.contains("《莉薇娅》[m] 心情 ${liviaBefore.m}"))
        assertTrue(req1.contains("《沈夜》[m] 心情 ${shenBefore.m}"))
        assertTrue(req1.contains("《阿岚》[m] 心情 ${alanBefore.m}"))

        // 下一轮提示词里三个人的数值各是各的（按各自更新后的值）
        val reply2 = turn("阿岚", """{"m":1,"d":0,"de":0,"shame":0,"reason":"被安慰"}""", "「我没事。」")
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply2)))
        vm.sendMessage("阿岚你呢")
        assertTrue(pumpUntil { !vm.generating })
        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(req2.contains("《莉薇娅》[m] 心情 ${liviaBefore.m + 5}"))
        assertTrue(req2.contains("《沈夜》[m] 心情 ${shenBefore.m - 2}"))
        assertTrue(req2.contains("《阿岚》[m] 心情 ${alanBefore.m}"))
        val save2 = vm.store.save(vm.store.chat(chatId)!!.saveId!!)!!
        assertEquals("没开口的人第二轮的数值按 0 增量走自己的状态块，不被别人带偏", alanBefore.m + 1, save2.stateOf("c_alan").m)
    }

    /** 双人：存档从开局就按两人各自的初始状态起步，一轮出两张卡且互不串值。 */
    @Test
    fun duoTurnKeepsTwoIndependentStatesAndCards() {
        val duo = GroupChat(
            id = "g_duo_test",
            name = "双人测试",
            memberIds = listOf("c_livia", "c_shenye"),
            desc = "同住在星港的两个人"
        )
        vm.saveGroup(duo)
        try {
            val liviaBefore = vm.store.character("c_livia")!!.state
            val shenBefore = vm.store.character("c_shenye")!!.state

            val reply = turn(
                "莉薇娅",
                """{"m":4,"d":1,"de":0,"shame":0,"thought":"他终于来了","reason":"你来了"}""",
                "「坐吧。」"
            ) + "\n" + turn(
                "沈夜",
                """{"m":-3,"d":0,"de":0,"shame":2,"thought":"怎么又是他","reason":"被打扰"}""",
                "「又是你。」"
            )
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply)))

            val chatId = vm.startChat(duo.id, duo.name, null)
            val saveId = vm.store.chat(chatId)!!.saveId!!
            val initial = vm.store.save(saveId)!!
            assertEquals("双人开局各用各的初始状态", liviaBefore, initial.memberStates["c_livia"])
            assertEquals(shenBefore, initial.memberStates["c_shenye"])

            vm.sendMessage("我回来了")
            assertTrue(pumpUntil { !vm.generating })

            val chat = vm.store.chat(chatId)!!
            val ai = chat.messages.filter { it.role == "ai" }.drop(1)
            assertEquals(2, ai.size)
            val last = ai.last()
            assertEquals(2, last.cards.size)
            assertEquals(listOf("莉薇娅", "沈夜"), last.cards.map { it.ownerName })
            assertEquals(4, last.cards[0].dm)
            assertEquals(-3, last.cards[1].dm)
            assertTrue(ai.dropLast(1).all { it.card == null && it.cards.isEmpty() })

            val save = vm.store.save(saveId)!!
            assertEquals(liviaBefore.m + 4, save.stateOf("c_livia").m)
            assertEquals(shenBefore.m - 3, save.stateOf("c_shenye").m)
            assertTrue(save.stateOf("c_livia").m != save.stateOf("c_shenye").m)
        } finally {
            vm.deleteGroup(duo.id)
        }
    }

    /** 渐进玩法：第一阶段只有一人在场 → 一张卡；解锁第二人后两人各一张卡、各自更新。 */
    @Test
    fun stagedGameplayCardCountGrowsWithUnlockedCast() {
        val a = Character(
            id = "c_ms_a", name = "阿澄", desc = "阿澄设定", persona = "温和",
            state = CharState(m = 60, d = 20, de = 10, shame = 30)
        )
        val b = Character(
            id = "c_ms_b", name = "柏舟", desc = "柏舟设定", persona = "冷淡",
            state = CharState(m = 40, d = 10, de = 5, shame = 60)
        )
        val gp = com.airoleplay.app.data.Gameplay(
            title = "逐层认识",
            stages = listOf(
                com.airoleplay.app.data.GameplayStage(title = "初遇", goal = "认识阿澄", cast = listOf("阿澄"), rounds = 1),
                com.airoleplay.app.data.GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"), rounds = 2)
            )
        )
        val g = GroupChat(id = "g_ms_stage", name = "逐层认识", memberIds = listOf(a.id, b.id), gameplay = gp)
        vm.store.upsertCharacter(a)
        vm.store.upsertCharacter(b)
        vm.saveGroup(g)
        try {
            val reply1 = turn("阿澄", """{"m":2,"d":1,"de":0,"shame":0,"reason":"初见"}""", "「你来了。」")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply1)))
            val chatId = vm.startChat(g.id, g.name, null)
            vm.sendMessage("你好")
            assertTrue(pumpUntil { !vm.generating })

            val chat1 = vm.store.chat(chatId)!!
            val last1 = chat1.messages.last()
            assertEquals("第一幕只有阿澄在场，一张卡", 1, last1.cards.size)
            assertEquals("阿澄", last1.cards[0].ownerName)
            assertEquals(60 + 2, last1.cards[0].m)

            val reply2 = turn("阿澄", """{"m":1,"d":0,"de":0,"shame":0,"reason":"介绍新人"}""", "「这位是柏舟。」") +
                "\n" + turn("柏舟", """{"m":3,"d":0,"de":0,"shame":-2,"reason":"初见"}""", "「你好。」")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseOf(reply2)))
            vm.sendMessage("还有谁？")
            assertTrue(pumpUntil { !vm.generating })

            val chat2 = vm.store.chat(chatId)!!
            val last2 = chat2.messages.last()
            assertEquals("解锁第二人后两张卡", 2, last2.cards.size)
            assertEquals(listOf("阿澄", "柏舟"), last2.cards.map { it.ownerName })
            assertEquals(60 + 2 + 1, last2.cards[0].m)
            assertEquals("柏舟从自己的初始 40 起步", 40 + 3, last2.cards[1].m)
            val save = vm.store.save(chat2.saveId)!!
            assertEquals(63, save.stateOf(a.id).m)
            assertEquals(43, save.stateOf(b.id).m)
        } finally {
            vm.deleteGroup(g.id)
            vm.deleteCharacter(a.id)
            vm.deleteCharacter(b.id)
        }
    }
}
