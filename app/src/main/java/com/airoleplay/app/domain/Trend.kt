package com.airoleplay.app.domain

import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StatDef

/**
 * 状态趋势：从每条回复自带的状态卡里，抽出四项内置值与自定义数值的历史。
 *
 * 不额外调模型、不额外存表：`StateCard` 本来就是每轮的落点，这里只是把
 * 已经存在的数据按时间串起来。老消息没有 `vars`，自定义曲线自然为空，
 * 不会伪造一条水平线。
 */
object Trend {

    const val WINDOW_RECENT = 20
    const val WINDOW_MID = 50
    const val WINDOW_ALL = 0

    /** 一条曲线。points 与 turns 等长；缺数据的位置是 null，画的时候断开。 */
    data class Series(
        val key: String,
        val name: String,
        val custom: Boolean,
        val min: Float,
        val max: Float,
        val turns: List<Int>,
        val points: List<Float?>
    ) {
        val current: Float? get() = points.lastOrNull { it != null }
        val first: Float? get() = points.firstOrNull { it != null }
        val change: Float?
            get() {
                val a = current ?: return null
                val b = first ?: return null
                return a - b
            }
        val hasData: Boolean get() = points.any { it != null }
    }

    /**
     * 按时间顺序取最近 [window] 条带状态卡的回复。
     *
     * [window] <= 0 表示全部。返回的 turn 是「第几轮玩家发言」，从 1 开始。
     */
    fun series(messages: List<ChatMessage>, stats: List<StatDef>, window: Int = WINDOW_RECENT): List<Series> {
        val cards = ArrayList<Pair<Int, com.airoleplay.app.data.StateCard>>()
        var turn = 0
        for (m in messages) {
            if (m.role == "user" && !m.failed) turn++
            val card = m.card ?: continue
            if (m.role != "ai" || m.failed) continue
            cards += (turn.coerceAtLeast(1)) to card
        }
        val picked = if (window > 0 && cards.size > window) cards.takeLast(window) else cards
        if (picked.isEmpty()) return emptyList()
        val turns = picked.map { it.first }

        val out = ArrayList<Series>(4 + stats.size)
        fun add(key: String, name: String, custom: Boolean, min: Float, max: Float, value: (com.airoleplay.app.data.StateCard) -> Float?) {
            val pts = picked.map { (_, c) -> value(c) }
            if (pts.all { it == null }) return
            out += Series(key, name, custom, min, max, turns, pts)
        }

        add("m", "心情", false, 0f, 100f) { it.m.toFloat() }
        add("d", "依赖", false, 0f, 100f) { it.d.toFloat() }
        add("de", "开发", false, 0f, 100f) { it.de.toFloat() }
        add("shame", "羞耻", false, 0f, 100f) { it.shame.toFloat() }
        for (def in stats) {
            add(def.key, def.name, true, def.min.toFloat(), def.max.toFloat()) { c ->
                c.vars[def.key]?.toFloat()
            }
        }
        return out
    }

    /** 归一化到 0..1，给画布用。范围非法的脏数据按 0 处理，不让界面除零。 */
    fun norm(s: Series, v: Float): Float {
        val span = s.max - s.min
        if (span <= 0f) return 0f
        return ((v - s.min) / span).coerceIn(0f, 1f)
    }

    /** 「+12」「−8」「0」，带正负号，图例里用。 */
    fun deltaText(v: Float?): String {
        if (v == null) return ""
        val n = v.toInt()
        return when {
            n > 0 -> "+$n"
            n < 0 -> "−${-n}"
            else -> "0"
        }
    }
}
