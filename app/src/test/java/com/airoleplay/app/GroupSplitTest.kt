package com.airoleplay.app

import com.airoleplay.app.domain.GroupSplit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多人对话切分的回归。
 *
 * 要防的是「错归属」：认不出的前缀不能并进上一位，旁白不能冒充第一个成员，
 * 名字有前缀关系时不能切错人。
 */
class GroupSplitTest {

    private val names = listOf("莉薇娅", "沈夜", "阿岚")

    @Test
    fun splitsTurnTagsWithSharedState() {
        val raw = """
            <turn name="莉薇娅">
            *把湿外套挂好*「先进来。」
            </turn>
            <turn name="沈夜">
            「热水在炉子上。」
            </turn>
        """.trimIndent()
        val r = GroupSplit.parse(raw, names)
        assertTrue(r.usedTurnTags)
        assertEquals(2, r.segments.size)
        assertEquals("莉薇娅", r.segments[0].speaker)
        assertTrue(r.segments[0].text.contains("湿外套"))
        assertEquals("沈夜", r.segments[1].speaker)
        assertTrue(r.unknownSpeakers.isEmpty())
        assertNull(GroupSplit.problem(raw, names))
    }

    @Test
    fun toleratesMissingClosingTurnTag() {
        val raw = "<turn name=\"莉薇娅\">甲\n<turn name=\"沈夜\">乙"
        val r = GroupSplit.parse(raw, names)
        assertEquals(2, r.segments.size)
        assertEquals("莉薇娅", r.segments[0].speaker)
        assertEquals("沈夜", r.segments[1].speaker)
        assertTrue(r.segments[0].text.contains("甲"))
        assertTrue(!r.segments[0].text.contains("乙"))
        assertTrue(r.segments[1].text.contains("乙"))
    }

    @Test
    fun acceptsLooseTurnMarkup() {
        val raw = "<turn name=莉薇娅>甲</turn>\n<turn name=“沈夜”>乙</turn>"
        val r = GroupSplit.parse(raw, names)
        assertEquals(listOf("莉薇娅", "沈夜"), r.segments.map { it.speaker })
    }

    @Test
    fun splitsLegacyPrefixVariants() {
        val raw = """
            **莉薇娅**：先脱外套。
            - 沈夜: 热水在炉子上。
            ### 阿岚
            *她缩了缩脖子*「好冷。」
            【莉薇娅】：我带了伞。
        """.trimIndent()
        val r = GroupSplit.parse(raw, names)
        assertEquals(listOf("莉薇娅", "沈夜", "阿岚", "莉薇娅"), r.segments.map { it.speaker })
        assertEquals("先脱外套。", r.segments[0].text)
        assertEquals("热水在炉子上。", r.segments[1].text)
        assertTrue(r.segments[2].text.contains("好冷"))
        assertEquals("我带了伞。", r.segments[3].text)
    }

    @Test
    fun handlesParentheticalActionAndFullWidthColon() {
        val raw = "**沈夜（顿了一下）：** 「雨比预报的大。」"
        val r = GroupSplit.parse(raw, names)
        assertEquals(1, r.segments.size)
        assertEquals("沈夜", r.segments[0].speaker)
        assertTrue(r.segments[0].text.contains("雨比预报的大"))
    }

    @Test
    fun leadingNarrationGetsItsOwnNullSegment() {
        val raw = "雨声打在窗上。\n莉薇娅：先进来。\n沈夜：热水在炉子上。"
        val r = GroupSplit.parse(raw, names)
        assertEquals(3, r.segments.size)
        assertNull(r.segments[0].speaker)
        assertEquals("雨声打在窗上。", r.segments[0].text)
        assertEquals("莉薇娅", r.segments[1].speaker)
        assertEquals("沈夜", r.segments[2].speaker)
    }

    @Test
    fun unknownSpeakerIsNotMergedIntoPrevious() {
        val raw = "莉薇娅：先脱外套。\n路人甲：外面雨很大。\n沈夜：进来吧。"
        val r = GroupSplit.parse(raw, names)
        assertEquals(3, r.segments.size)
        assertEquals("莉薇娅", r.segments[0].speaker)
        assertNull("陌生人不能并进上一位", r.segments[1].speaker)
        assertTrue(r.segments[1].text.contains("路人甲"))
        assertEquals("沈夜", r.segments[2].speaker)
        assertEquals(listOf("路人甲"), r.unknownSpeakers)
        val p = GroupSplit.problem(raw, names)
        assertNotNull(p)
        assertTrue(p!!.contains("不存在的角色名"))
    }

    @Test
    fun playerNameIsFlaggedNotTreatedAsMember() {
        val p = GroupSplit.problem("莉薇娅：嗯。\n阿澈：我走了。", names, playerName = "阿澈")
        assertNotNull(p)
        assertTrue(p!!.contains("玩家名"))
    }

    @Test
    fun longestNameWins() {
        val members = listOf("林夏", "林夏夏")
        val r = GroupSplit.parse("林夏夏：我是妹妹。\n林夏：我是姐姐。", members)
        assertEquals(listOf("林夏夏", "林夏"), r.segments.map { it.speaker })
    }

    @Test
    fun mentionedMemberMissingTriggersProblem() {
        val raw = "莉薇娅：来了。"
        val p = GroupSplit.problem(raw, names, mentioned = listOf("阿岚"))
        assertNotNull(p)
        assertTrue(p!!.contains("阿岚"))
    }

    @Test
    fun plainNarrationDoesNotFallBackToFirstMember() {
        val raw = "屋里很安静，只有雨声。"
        val r = GroupSplit.parse(raw, names)
        assertEquals(1, r.segments.size)
        assertNull(r.segments[0].speaker)
        val p = GroupSplit.problem(raw, names)
        assertNotNull(p)
    }

    @Test
    fun partialTurnTagDoesNotLeakAsText() {
        val r = GroupSplit.parse("<turn name=\"莉", names)
        assertTrue("半截标签不应出现在旁白里", r.segments.isEmpty())
        val ok = GroupSplit.parse("<turn name=\"莉薇娅\">你好", names)
        assertEquals(1, ok.segments.size)
        assertEquals("莉薇娅", ok.segments[0].speaker)
    }

    @Test
    fun narrationLabelIsNotUnknownSpeaker() {
        val raw = "旁白：天亮了。\n莉薇娅：早。"
        val r = GroupSplit.parse(raw, names)
        assertTrue(r.unknownSpeakers.isEmpty())
        assertEquals(2, r.segments.size)
        assertNull(r.segments[0].speaker)
        assertEquals("莉薇娅", r.segments[1].speaker)
    }
}
