package com.airoleplay.app

import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.MemoryPick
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

    private fun mem(i: Int, text: String, pinned: Boolean = false) = MemoryNode(
        id = "m$i", ownerId = "o", chatId = "c", text = text, ts = i.toLong(), pinned = pinned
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
}
