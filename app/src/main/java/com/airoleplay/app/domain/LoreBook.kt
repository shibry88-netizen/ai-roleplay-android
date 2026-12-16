package com.airoleplay.app.domain

import com.airoleplay.app.data.LoreEntry
import com.airoleplay.app.data.World
import java.util.Locale

/**
 * 世界书关键词匹配与预算裁剪。
 *
 * 对齐 SillyTavern 的常识做法：
 *  - 常驻条目（constant）每轮都进；
 *  - 其余条目只要有一个主关键词出现在最近对话里就激活；
 *  - selective 打开且填了次要关键词时，主关键词与次要关键词都要命中；
 *  - order 越大越靠后注入（权重越高），预算不够时先丢 order 小的。
 */
object LoreBook {
    const val DEFAULT_BUDGET = 1200
    const val MIN_BUDGET = 200
    const val MAX_BUDGET = 4000

    fun hit(entry: LoreEntry, scanText: String): Boolean {
        if (!entry.enabled) return false
        if (entry.constant) return true
        val text = scanText.lowercase(Locale.ROOT)
        if (text.isBlank()) return false
        val keys = entry.keys.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return false
        if (keys.none { text.contains(it) }) return false
        if (entry.selective) {
            val second = entry.secondaryKeys.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
            if (second.isNotEmpty() && second.none { text.contains(it) }) return false
        }
        return true
    }

    /**
     * 本世界本轮激活并装进预算的条目，按 order 升序返回（高优先级排在后面）。
     */
    fun pick(world: World, scanText: String, budget: Int = world.loreBudget): List<LoreEntry> {
        val cap = budget.coerceIn(MIN_BUDGET, MAX_BUDGET)
        val active = world.entries
            .filter { it.content.isNotBlank() && hit(it, scanText) }
            // 同 order 时常驻优先，保持确定性
            .sortedWith(compareByDescending<LoreEntry> { it.order }.thenByDescending { it.constant })
        var remaining = cap
        val kept = mutableListOf<LoreEntry>()
        for (e in active) {
            if (remaining <= 0) break
            val body = e.content.trim()
            if (body.length <= remaining) {
                kept += e
                remaining -= body.length
            } else {
                // 最高优先级的条目本身就超预算：截断保留，总比整条丢掉好
                if (kept.isEmpty()) kept += e.copy(content = body.take(remaining))
                break
            }
        }
        return kept.sortedBy { it.order }
    }

    fun activeFor(worlds: List<World>, scanText: String): List<Pair<World, List<LoreEntry>>> =
        worlds.mapNotNull { w ->
            val picked = pick(w, scanText)
            if (picked.isEmpty()) null else w to picked
        }
}
