package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.GameplayStage
import com.airoleplay.app.domain.DuoMember
import com.airoleplay.app.domain.GameplayFlow
import com.airoleplay.app.domain.GameplayPayload
import com.airoleplay.app.domain.GroupSplit
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.TemplateKinds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 循序渐进玩法：分阶段解锁新角色、阶段推进条件与提示词只注入当前幕。
 *
 * 核心防的是「还没认识的角色提前出现」：未登场的人整张卡都不进提示词，
 * 也不在允许发言名单里；阶段按顺序推进，重试同一轮不连跳两幕。
 */
class GameplayStageTest {

    private val staged = Gameplay(
        title = "逐层认识",
        goal = "",
        rules = "不要替玩家行动",
        stages = listOf(
            GameplayStage(title = "初遇", goal = "认识阿澄并取得信任", cast = listOf("阿澄"), rounds = 2),
            GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"), rounds = 3),
            GameplayStage(title = "旧事", goal = "认识疏影", cast = listOf("疏影"), rounds = 2),
            GameplayStage(title = "收束", goal = "四人一起面对真相", cast = listOf("长庚"), rounds = 2)
        )
    )

    @Test
    fun stagedValidityUsesStageGoals() {
        assertTrue("分阶段玩法每个阶段有目标就成立，总目标可留空", staged.valid())
        assertFalse("任一阶段缺目标都不成立", staged.copy(stages = staged.stages + GameplayStage(title = "空的")).valid())
        assertFalse("没有阶段的老玩法仍要求总目标", Gameplay(title = "只有标题").valid())
        assertTrue(Gameplay(title = "老玩法", goal = "找到钥匙").valid())
    }

    @Test
    fun castUnlocksGraduallyByStage() {
        val names = listOf("阿澄", "柏舟", "疏影", "长庚", "路人")
        val a0 = GameplayFlow.active(staged, names, 0)
        assertEquals(listOf("阿澄"), a0.activeNames)
        assertEquals(listOf("阿澄"), a0.newNames)
        assertFalse(a0.done)

        val a1 = GameplayFlow.active(staged, names, 1)
        assertEquals(listOf("阿澄", "柏舟"), a1.activeNames)
        assertEquals(listOf("柏舟"), a1.newNames)

        val a2 = GameplayFlow.active(staged, names, 2)
        assertEquals(listOf("阿澄", "柏舟", "疏影"), a2.activeNames)
        assertEquals(listOf("疏影"), a2.newNames)

        val a3 = GameplayFlow.active(staged, names, 3)
        assertEquals(listOf("阿澄", "柏舟", "疏影", "长庚"), a3.activeNames)
        assertEquals("没写进任何阶段的角色不登场", false, a3.activeNames.contains("路人"))

        val done = GameplayFlow.active(staged, names, 4)
        assertTrue(done.done)
        assertEquals(4, done.stageIndex)
        assertTrue(done.newNames.isEmpty())
        assertEquals(listOf("阿澄", "柏舟", "疏影", "长庚"), done.activeNames)
    }

    @Test
    fun emptyFirstCastKeepsProtagonistAcrossStages() {
        val gp = Gameplay(
            stages = listOf(
                GameplayStage(title = "初遇", goal = "先认识主角"),
                GameplayStage(title = "来客", goal = "认识柏舟", cast = listOf("柏舟"))
            )
        )
        val names = listOf("阿澄", "柏舟")
        assertEquals(listOf("阿澄"), GameplayFlow.active(gp, names, 0).activeNames)
        assertEquals(listOf("阿澄", "柏舟"), GameplayFlow.active(gp, names, 1).activeNames)
    }

    @Test
    fun singleActiveAllowsPlainBodyOnlyWhenUnlocked() {
        assertNull(
            "场上只有唯一已解锁角色时，纯正文视作他开口",
            GroupSplit.problem("「你来了。」", listOf("阿澄"), allowPlainSingle = true)
        )
        assertNotNull(
            "没传 allowPlainSingle 时保持原协议，必须分段",
            GroupSplit.problem("「你来了。」", listOf("阿澄"), allowPlainSingle = false)
        )
        assertNotNull(
            "未解锁角色不能借纯正文混进来",
            GroupSplit.problem("<turn name=\"柏舟\">「我来了。」</turn>", listOf("阿澄"), allowPlainSingle = true)
        )
    }

    @Test
    fun stageAdvancesByRoundsOrModelSignal() {
        val stages = staged.stages
        assertEquals(0, GameplayFlow.nextStageIndex(stages, 0, 1, doneByModel = false))
        assertEquals(1, GameplayFlow.nextStageIndex(stages, 0, 1, doneByModel = true))
        assertEquals(1, GameplayFlow.nextStageIndex(stages, 0, 2, doneByModel = false))
        assertEquals(1, GameplayFlow.nextStageIndex(stages, 1, 2, doneByModel = false))
        assertEquals(2, GameplayFlow.nextStageIndex(stages, 1, 3, doneByModel = false))
        assertEquals(4, GameplayFlow.nextStageIndex(stages, 3, 2, doneByModel = false))
        assertEquals("已走完保持终点", 4, GameplayFlow.nextStageIndex(stages, 4, 3, doneByModel = true))
        assertEquals("老玩法没有阶段", 0, GameplayFlow.nextStageIndex(emptyList(), 0, 5, true))
    }

    private fun buildAt(stage: Int, members: List<DuoMember>, rounds: Int = 0): String = Prompt.build(
        name = "逐层认识",
        desc = "一群人陆续登场的故事",
        persona = "", scenario = "", greeting = "", example = "",
        state = CharState(), worlds = emptyList(), memories = emptyList(),
        isGroup = true,
        memberNames = members.map { it.name },
        members = members,
        gameplay = staged,
        gameplayStage = stage,
        gameplayStageRounds = rounds
    )

    @Test
    fun promptOnlyShowsCurrentStageAndActiveCast() {
        val first = buildAt(
            0,
            listOf(
                DuoMember("阿澄", CharState(), desc = "阿澄的完整设定"),
                DuoMember("柏舟", CharState(), desc = "柏舟的完整设定")
            )
        )
        // 即使调用方多传了人，未到登场阶段的目标与未来剧情也不会被写进提示词；当前幕只列当前目标。
        assertTrue(first.contains("【任务玩法】"))
        assertTrue(first.contains("第 1/4 阶段"))
        assertTrue(first.contains("当前阶段目标：认识阿澄并取得信任"))
        assertTrue(first.contains("本阶段在场角色：阿澄"))
        assertFalse("后续阶段的目标不提前注入", first.contains("认识柏舟"))
        assertFalse(first.contains("认识疏影"))
        assertTrue(first.contains("\"stageDone\":false"))
        assertTrue(first.indexOf("【任务玩法】") < first.indexOf("【表演要求】"))

        val second = buildAt(
            1,
            listOf(DuoMember("阿澄", CharState(), desc = "阿澄的完整设定"), DuoMember("柏舟", CharState(), desc = "柏舟的完整设定")),
            rounds = 0
        )
        assertTrue(second.contains("第 2/4 阶段"))
        assertTrue(second.contains("当前阶段目标：认识柏舟"))
        assertTrue(second.contains("本阶段新登场/新认识的角色：柏舟"))
        assertTrue(second.contains("柏舟的完整设定"))
        assertTrue(second.contains("新角色首次登场的这一轮"))
        assertTrue(second.contains("<turn name="))
        assertFalse("未来阶段的目标仍然不出现", second.contains("认识疏影"))
    }

    @Test
    fun allStagesDoneFallsBackToFreeInteraction() {
        val done = buildAt(4, listOf(DuoMember("阿澄", CharState(), desc = "阿澄的完整设定")))
        assertTrue(done.contains("全部 4 个阶段已经走完"))
        assertFalse(done.contains("\"stageDone\":false"))
        assertTrue(done.contains("自由互动"))
    }

    @Test
    fun parseStageDoneSignal() {
        val trueDelta = Prompt.parseDelta("""{"m":1,"stageDone":true}""")
        assertNotNull(trueDelta)
        assertTrue(trueDelta!!.stageDone)
        val falseDelta = Prompt.parseDelta("""{"m":1,"stageDone":false}""")
        assertFalse(falseDelta!!.stageDone)
        val stringDelta = Prompt.parseDelta("""{"m":1,"stageDone":"true"}""")
        assertTrue(stringDelta!!.stageDone)
        assertFalse(Prompt.parseDelta("""{"m":1}""")!!.stageDone)

        val (visible, delta) = Prompt.splitState(
            """<state>{"m":1,"stageDone":true}</state>
            <turn name="阿澄">*点头*「好。」</turn>"""
        )
        assertTrue(delta!!.stageDone)
        assertTrue(visible.contains("阿澄"))
        assertFalse(visible.contains("stageDone"))
    }

    @Test
    fun stagedPayloadKeepsCastAndInfersGameplayKind() {
        val payload = Json { encodeDefaults = true }.encodeToString(
            GameplayPayload.serializer(),
            GameplayPayload(
                character = com.airoleplay.app.data.Character(id = "c1", name = "阿澄"),
                gameplay = staged,
                cast = listOf(com.airoleplay.app.data.Character(id = "c2", name = "柏舟"))
            )
        )
        assertEquals(TemplateKinds.GAMEPLAY, TemplateKinds.inferFromPayload(payload))
        val back = Json { ignoreUnknownKeys = true }.decodeFromString(GameplayPayload.serializer(), payload)
        assertEquals(2, back.roster().size)
        assertEquals(listOf("柏舟"), back.cast.map { it.name })
        assertEquals(4, back.gameplay.stages.size)
        assertEquals(listOf("阿澄"), back.gameplay.stages[0].cast)
    }
}
