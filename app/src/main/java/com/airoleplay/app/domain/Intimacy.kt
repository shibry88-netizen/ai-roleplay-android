package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.StatDef
import kotlin.math.roundToInt

/**
 * 亲密程度：从现有数值推导出的关系阶段，不新增一条要模型自己维护的数值。
 *
 * 为什么派生而不是加字段：
 *  - 内置的 [CharState.d]（依赖度）与 [CharState.de]（开发度）本来就在每轮被模型更新，
 *    再存一个「亲密度」等于让模型同时维护两份互相打架的数字；
 *  - 角色卡如果自己定义了「亲密度 / 好感度」自定义数值，优先用它，尊重作者设定；
 *  - 纯函数、可测试，跨日、回溯、换存档都会自动跟着状态走，不会出现存歪了的情况。
 *
 * 阶段用于：突发事件按阶段加权抽取（越高越容易发生、事件尺度也随阶段走）、
 * 提示词里的关系阶段提示、界面上的关系标签。
 */
object Intimacy {

    data class Tier(
        val index: Int,
        val name: String,
        val min: Int,
        val max: Int,
        /** 给模型看的一句话行为边界。 */
        val hint: String
    )

    val TIERS: List<Tier> = listOf(
        Tier(0, "疏离", 0, 19, "她还把你当外人，保持礼貌与距离，不会主动靠近或分享私事。"),
        Tier(1, "初识", 20, 39, "开始记得你的小习惯，愿意搭话，但仍有些试探和保留。"),
        Tier(2, "熟稔", 40, 59, "会主动分享日常、开点小玩笑，身体距离也更近一步，但仍守着分寸。"),
        Tier(3, "亲密", 60, 79, "会依赖你、在意你的去向，偶尔吃醋或说出真心话。"),
        Tier(4, "挚爱", 80, 100, "把你当作最重要的人，会主动规划两个人的未来，也会露出脆弱的一面。")
    )

    /** 角色卡自定义数值里，名字/键像「亲密度 / 好感度」的那一条。 */
    private fun customDef(stats: List<StatDef>): StatDef? = stats.firstOrNull { def ->
        val k = def.key.lowercase()
        val n = def.name
        k in setOf("intimacy", "affection", "love", "favor") ||
            n.contains("亲密") || n.contains("好感")
    }

    /**
     * 0..100 的亲密度。
     *
     * 有自定义亲密度/好感度数值时优先用它的当前值（按 min..max 归一到 0..100）；
     * 否则用内置 [CharState.d]（依赖）与 [CharState.de]（开发）加权：
     * 起始值 20 / 10 → 16（疏离），关系推进后自然进入下一阶段。
     */
    fun score(state: CharState, stats: List<StatDef> = emptyList()): Int {
        customDef(stats)?.let { def ->
            val v = def.valueOf(state.vars)
            val span = def.max - def.min
            val norm = if (span <= 0) 0.0 else (v - def.min).toDouble() / span * 100.0
            return norm.roundToInt().coerceIn(0, 100)
        }
        return (state.d * 0.6 + state.de * 0.4).roundToInt().coerceIn(0, 100)
    }

    fun tierOf(score: Int): Tier {
        val s = score.coerceIn(0, 100)
        return TIERS.lastOrNull { s >= it.min } ?: TIERS.first()
    }

    fun tier(state: CharState, stats: List<StatDef> = emptyList()): Tier =
        tierOf(score(state, stats))

    /** 界面上的短标签：「Lv.2 熟稔 55/100」。 */
    fun label(score: Int): String {
        val s = score.coerceIn(0, 100)
        val t = tierOf(s)
        return "Lv.${t.index} ${t.name} $s/100"
    }

    /** 提示词里的整行（不含标题），调用方拼进【亲密程度】。 */
    fun promptLines(score: Int): List<String> {
        val s = score.coerceIn(0, 100)
        val t = tierOf(s)
        return listOf(
            "Lv.${t.index} ${t.name}（$s/100）—— ${t.hint}",
            "本轮的分寸、主动程度和突发事件都要贴合这个阶段；亲密程度由状态值自然累积，不会因为一句话突然跳级。"
        )
    }
}
