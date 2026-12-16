package com.airoleplay.app

import com.airoleplay.app.data.LoreEntry
import com.airoleplay.app.data.World
import com.airoleplay.app.domain.LoreBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoreBookTest {

    private fun e(
        id: String,
        keys: List<String> = emptyList(),
        content: String = "内容$id",
        order: Int = 100,
        constant: Boolean = false,
        selective: Boolean = false,
        secondary: List<String> = emptyList(),
        enabled: Boolean = true
    ) = LoreEntry(id, id, keys, secondary, selective, constant, content, order, enabled)

    @Test
    fun constantAlwaysActiveAndDisabledIgnored() {
        val world = World(
            id = "w", name = "测试",
            entries = listOf(
                e("a", constant = true),
                e("b", keys = listOf("灯塔"), enabled = false),
                e("c", keys = listOf("灯塔"))
            )
        )
        val picked = LoreBook.pick(world, "我们去了灯塔")
        assertEquals(listOf("a", "c"), picked.map { it.id })
    }

    @Test
    fun keyMatchIsCaseInsensitive() {
        val world = World(id = "w", name = "t", entries = listOf(e("k", keys = listOf("Old Harbor"))))
        assertEquals(1, LoreBook.pick(world, "we see the old harbor tonight").size)
        assertTrue(LoreBook.pick(world, "nothing here").isEmpty())
    }

    @Test
    fun selectiveRequiresBothPrimaryAndSecondary() {
        val world = World(
            id = "w", name = "t",
            entries = listOf(e("s", keys = listOf("灯塔"), selective = true, secondary = listOf("雨夜")))
        )
        assertTrue(LoreBook.pick(world, "灯塔很亮").isEmpty())
        assertTrue(LoreBook.pick(world, "雨夜的灯塔").isNotEmpty())
        // 没填次要词时，打开 selective 也按主词判定
        val world2 = World(id = "w2", name = "t", entries = listOf(e("s2", keys = listOf("灯塔"), selective = true)))
        assertTrue(LoreBook.pick(world2, "灯塔").isNotEmpty())
    }

    @Test
    fun higherOrderKeptFirstAndBudgetTruncatesLowest() {
        val world = World(
            id = "w", name = "t",
            entries = listOf(
                e("low", keys = listOf("港口"), content = "L".repeat(800), order = 10),
                e("high", keys = listOf("港口"), content = "H".repeat(400), order = 900),
                e("mid", keys = listOf("港口"), content = "M".repeat(400), order = 500)
            )
        )
        // 预算 1200：high(400) + mid(400) 入，low(800) 放不下
        val picked = LoreBook.pick(world, "港口", 1200)
        assertEquals(listOf("mid", "high"), picked.map { it.id })
        assertFalse(picked.any { it.id == "low" })
    }

    @Test
    fun oversizedTopEntryGetsTruncated() {
        val world = World(
            id = "w", name = "t",
            entries = listOf(e("big", keys = listOf("龙"), content = "龙".repeat(500), order = 1))
        )
        // MIN_BUDGET 是 200，预算 200 时截断保留
        val picked = LoreBook.pick(world, "龙", 100)
        assertEquals(1, picked.size)
        assertEquals(200, picked[0].content.length)
    }
}
