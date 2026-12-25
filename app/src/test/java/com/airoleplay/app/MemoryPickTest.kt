package com.airoleplay.app

import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.MemoryPick
import com.airoleplay.app.domain.StoryCalendar
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记忆召回。
 *
 * 旧实现是 `takeLast(8)`：聊到几十轮以后，「她答应过周末去看海」这种早期事实
 * 会被挤出窗口，表现就是「失忆」。现在改成「最近必带 + 关键词补位」。
 */
class MemoryPickTest {

    private fun mem(i: Int, text: String, pinned: Boolean = false, day: Int = 0) = MemoryNode(
        id = "m$i", ownerId = "o", chatId = "c", text = text, ts = i.toLong(), pinned = pinned, day = day
    )

    private fun filler(i: Int) = mem(i, "第 ${i * 6} 轮：你说「今天天气不错」；她回应「嗯，适合出门」。")

    @Test
    fun everythingReturnedWhenUnderLimit() {
        val all = (1..5).map { filler(it) }

        assertEquals(5, MemoryPick.pick(all, "随便说点什么").size)
    }

    @Test
    fun recentMemoriesAlwaysComeBack() {
        val all = (1..30).map { filler(it) }

        val picked = MemoryPick.pick(all, "完全不相关的一句话")
        val ids = picked.map { it.id }.toSet()

        // 最近 6 条无论关键词是否命中都必须带上，否则会「忘记刚刚发生的事」
        (25..30).forEach { assertTrue("缺了 m$it", "m$it" in ids) }
    }

    @Test
    fun keywordBringsBackOldMemory() {
        val all = (1..30).map { i ->
            if (i == 2) mem(i, "第 12 轮：你说「电影票买好了吗」；她回应「早就买了」。") else filler(i)
        }

        val picked = MemoryPick.pick(all, "电影票买好了吗")

        assertTrue("早期提到电影票的记忆应当被召回", picked.any { it.id == "m2" })
    }

    @Test
    fun resultNeverExceedsMax() {
        val all = (1..60).map { filler(it) }

        assertTrue(MemoryPick.pick(all, "今天天气").size <= MemoryPick.MAX)
    }

    @Test
    fun resultIsChronological() {
        val all = (1..30).map { filler(it) }

        val picked = MemoryPick.pick(all, "天气")
        val times = picked.map { it.ts }

        assertEquals(times.sorted(), times)
    }

    @Test
    fun stopWordsDoNotTriggerRecall() {
        val all = (1..30).map { i ->
            if (i == 3) mem(i, "第 18 轮：你说「我们」；她回应「嗯」。") else filler(i)
        }

        val picked = MemoryPick.pick(all, "我们今天去哪")

        // 「我们」是纯虚词，命中它没有信息量，不该把这条老记忆翻出来
        assertFalse(picked.any { it.id == "m3" })
    }

    @Test
    fun oneSharedBigramIsNotEnough() {
        val all = (1..30).map { i ->
            if (i == 4) mem(i, "第 24 轮：你说「今天电影很好看」；她回应「嗯」。") else filler(i)
        }

        val picked = MemoryPick.pick(all, "电影票呢")

        assertFalse(picked.any { it.id == "m4" })
    }

    @Test
    fun emptyInputsAreSafe() {
        assertTrue(MemoryPick.pick(emptyList(), "随便").isEmpty())
        assertTrue(MemoryPick.pick((1..30).map { filler(it) }, "").isNotEmpty())
    }

    @Test
    fun bigramsDropPunctuation() {
        // 标点若不清掉，「，」会把前后两个字粘成一个根本不存在的词
        val g = MemoryPick.bigrams("电影票，买好了")

        assertTrue("电影" in g)
        assertTrue("票买" in g)
        assertFalse(g.any { it.contains("，") })
    }

    @Test
    fun shortQueryWithOneKeywordStillRecalls() {
        // 「蛋糕呢」只切得出一个有效二元组「蛋糕」，要求命中两个等于永远召不回
        val all = (1..30).map { i ->
            if (i == 2) mem(i, "第 12 轮：你说「我想吃草莓蛋糕」；她回应「记住了」。") else filler(i)
        }

        val picked = MemoryPick.pick(all, "蛋糕呢")

        assertTrue("短查询只命中一个关键词也应召回", picked.any { it.id == "m2" })
    }

    @Test
    fun stateNumbersInMemoryDoNotPolluteRecall() {
        val withState = "你说「我想吃蛋糕」（[m]90 [d]20 [de]10 [shame]40）"
        val cleaned = MemoryPick.recallText(withState)

        assertFalse("数值尾巴不该参与匹配", cleaned.contains("90"))
        assertTrue(cleaned.contains("蛋糕"))
    }

    @Test
    fun englishRecallIgnoresCase() {
        val all = (1..30).map { i ->
            if (i == 5) mem(i, "You promised to buy a Coffee tomorrow.") else filler(i)
        }

        val picked = MemoryPick.pick(all, "coffee")

        assertTrue(picked.any { it.id == "m5" })
    }

    @Test
    fun pinnedBeyondTheCapCannotReenterAsNormalMemory() {
        // 25 条钉住（超出 20 上限）里最早的一条被查询命中：它应该因为超限被舍弃，
        // 不能借「相关度补位」重新混进提示词
        val pinnedOld = (1..5).map { mem(it, "她答应过陪我去看海 $it", pinned = true) }
        val pinnedKept = (6..25).map { mem(it, "钉住的事 $it", pinned = true) }
        val normal = (30..35).map { filler(it) }
        val all = pinnedOld + pinnedKept + normal

        val picked = MemoryPick.pick(all, "陪我去看海", max = 4, recent = 1)

        assertTrue(picked.none { it.id == "m1" })
        assertTrue(picked.size <= MemoryPick.MAX_PINNED + 4)
    }

    @Test
    fun yesterdayRecallBringsBackOldDayEvenWithoutKeyword() {
        // 30 条记忆：最近 6 条都在第 10 天，昨天的第 9 天记忆早已被挤出窗口
        val all = (1..30).map { i ->
            if (i == 4) mem(i, "第 9 天：你说「那家书店」；她回应「嗯，挺安静」。", day = 9)
            else mem(i, filler(i).text, day = 10)
        }
        // 不传 day 时旧行为不变：不会召回
        assertFalse(MemoryPick.pick(all, "昨天那家店叫什么").any { it.id == "m4" })
        val picked = MemoryPick.pick(all, "昨天那家店叫什么", day = 10)
        assertTrue("昨天那天的记忆应被带回", picked.any { it.id == "m4" })
        assertEquals(picked.map { it.ts }.sorted(), picked.map { it.ts })
    }

    @Test
    fun concreteDateRecallUsesCalendarAnchor() {
        val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))
        val all = (1..30).map { i ->
            if (i == 3) mem(i, "第 3 天：你说「图书馆的旧书」；她回应「嗯，很安静」。", day = 3)
            else mem(i, filler(i).text, day = 10)
        }
        val picked = MemoryPick.pick(all, "12月23日那件事", day = 10, anchorEpochDay = anchor)
        assertTrue("具体日期对应的记忆应被带回", picked.any { it.id == "m3" })
        // 没启用日历时具体日期无法映射（且查询不含关键词，不会靠相关度捞回来）
        assertFalse(MemoryPick.pick(all, "12月23日那件事", day = 10, anchorEpochDay = null)
            .any { it.id == "m3" })
    }

    @Test
    fun dateRecallIsCappedAndNeverDropsRecent() {
        // 第 9 天有 10 条记忆，最多带 DATE_HITS_MAX 条，且最近 6 条一个不少
        val all = (1..10).map { i -> mem(i, "第 9 天的第 $i 件事", day = 9) } +
            (11..30).map { i -> mem(i, filler(i).text, day = 10) }
        val picked = MemoryPick.pick(all, "昨天发生了什么", day = 10)
        assertTrue(picked.size <= MemoryPick.MAX)
        (25..30).forEach { assertTrue("缺了 m$it", picked.any { m -> m.id == "m$it" }) }
        val fromYesterday = picked.count { it.day == 9 }
        assertTrue("昨天命中应受上限约束", fromYesterday in 1..MemoryPick.DATE_HITS_MAX)
    }

    @Test
    fun dateHitsDoNotDuplicateRecentAndLeaveRoomForKeywords() {
        val all = (1..30).map { i ->
            when (i) {
                2 -> mem(i, "第 5 天：你说「草莓蛋糕真好吃」；她回应「下次还买」。", day = 5)
                4 -> mem(i, "第 9 天：你说「昨天买了蛋糕」；她回应「记得」。", day = 9)
                else -> mem(i, filler(i).text, day = 9)
            }
        }
        val picked = MemoryPick.pick(all, "昨天买的草莓蛋糕", day = 10)
        assertTrue("昨天的记忆应带上", picked.any { it.id == "m4" })
        assertTrue("关键词命中的老记忆也该保留", picked.any { it.id == "m2" })
        assertEquals("同一条不能重复", picked.size, picked.map { it.id }.distinct().size)
    }
}
