package com.airoleplay.app.domain

import com.airoleplay.app.data.IncidentState
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 亲密驱动的突发事件。
 *
 * 参考的两类做法：
 *  - SillyTavern 世界书的 Probability + Sticky/Cooldown/Delay，以及社区「随机事件导演」：
 *    事件池 + 隐藏注入模板，只规定「发生了什么事」，怎么反应仍交给角色；
 *  - 星野 / Replika 等陪伴产品的「关系等级解锁事件」：关系越近，事件越容易发生、尺度也越亲密。
 *
 * 这里做成纯本地规则，不额外调模型：
 *  - 按 [Intimacy] 的阶段取事件池，阶段越高基础概率越高（4% → 18%）；
 *  - 冷却按玩家轮次算（最近 [COOLDOWN_TURNS] 轮内不触发），同一天最多 [MAX_PER_DAY] 次；
 *  - 最近出现过的事件 id 进 [IncidentState.recent]，短期内不重复；
 *  - 随机数种子由存档、会话与轮次算出：同一轮重试得到同一个结果，不会靠重试刷事件。
 */
object Incident {

    /**
     * slots：0 上午（05–10）、1 中午（11–13）、2 下午（14–17）、3 晚上（18–22）、4 深夜（23–04）。
     * 空集合 = 不限时段。
     */
    data class Def(
        val id: String,
        val text: String,
        val kind: String,
        val minTier: Int,
        val maxTier: Int = 4,
        val slots: Set<Int> = emptySet(),
        val weight: Int = 1
    )

    const val COOLDOWN_TURNS = 6
    const val MAX_PER_DAY = 2
    const val RECENT_KEEP = 6

    private val ANY = emptySet<Int>()
    private val DAY = setOf(0, 1, 2)
    private val EVE = setOf(1, 2, 3)
    private val NIGHT = setOf(3, 4)

    private val CHANCES = doubleArrayOf(0.04, 0.07, 0.10, 0.14, 0.18)

    /** 各阶段每轮触发的基础概率。 */
    fun chanceFor(tier: Int): Double = CHANCES[tier.coerceIn(0, CHANCES.size - 1)]

    fun slotOf(minuteOfDay: Int): Int {
        val h = StoryClock.minute(minuteOfDay) / 60
        return when (h) {
            in 5..10 -> 0
            in 11..13 -> 1
            in 14..17 -> 2
            in 18..22 -> 3
            else -> 4
        }
    }

    val POOL: List<Def> = listOf(
        // ── 疏离 / 初识（0–1 阶段）────────────────────────────
        Def("ev_store", "在常去的店门口撞见她。她手里拎着东西，看见你时明显愣了一下。", "日常", 0, 2, ANY, 2),
        Def("ev_recall", "她的消息刚发过来又撤回了，聊天框里只剩一句「发错了」。", "关系", 0, 2, ANY, 2),
        Def("ev_rain", "突然下起雨，她没带伞，站在屋檐下皱着眉看天。", "意外", 0, 2, DAY + EVE, 2),
        Def("ev_spill", "她抱着一摞东西没拿稳，快要散落一地，你正好在旁边。", "意外", 0, 2, ANY, 1),
        Def("ev_item", "她发现自己的随身小物落在你这里（或你捡到了她的东西），有些不好意思地来拿。", "日常", 0, 2, ANY, 1),
        Def("ev_look", "她站在橱窗前看一样东西，回头问你：「你觉得哪个好看？」", "日常", 0, 2, DAY + EVE, 1),
        // ── 初识 / 熟稔（1–2 阶段）────────────────────────────
        Def("ev_snack", "她多买了一份吃的或喝的，递给你时只说了一句：「买多了。」", "关系", 1, 3, ANY, 2),
        Def("ev_remember", "她忽然问起你上次随口提过的一件小事，原来她一直记着。", "关系", 1, 3, ANY, 2),
        Def("ev_share", "她把一首歌（或一部电影）推给你，说：「看到这个，想到你了。」", "关系", 1, 3, ANY, 1),
        Def("ev_tired", "她昨晚没睡好，今天比平时安静，说话也慢半拍。", "状态", 1, 3, DAY, 1),
        Def("ev_awkward", "她做一件小事失了手（打翻饮料 / 弄坏东西），被你看见后有点窘迫。", "日常", 1, 3, ANY, 1),
        Def("ev_friend", "她的朋友或熟人碰见你，顺口提起她最近常挂在嘴边的一件事。", "关系", 1, 3, DAY + EVE, 1),
        // ── 熟稔 / 亲密（2–3 阶段）────────────────────────────
        Def("ev_jealous", "她看见你和别人聊得很开心，之后语气明显不对，话里带刺。", "情绪", 2, 4, ANY, 2),
        Def("ev_meal", "她准备了两份吃的，摆好之后叫你过来一起吃。", "日常", 2, 4, setOf(1, 2, 3), 2),
        Def("ev_storm", "夜里突然停电（或下起大雨），她下意识抓住你的衣袖，靠得很近。", "意外", 2, 4, NIGHT, 2),
        Def("ev_question", "她忽然认真地叫住你，问：「你现在到底怎么看我？」眼神没有躲开。", "关系", 2, 4, ANY, 2),
        Def("ev_afterbath", "她刚洗完澡出来，头发还湿着，叫住你帮她一个忙。", "日常", 2, 4, NIGHT, 1),
        Def("ev_news", "她遇到一件让她很开心（或很烦心）的事，第一时间跑来找你说。", "关系", 2, 4, ANY, 1),
        Def("ev_touch", "她不知什么时候走到你身后，试探着碰了碰你的手。", "亲密", 2, 4, ANY, 2),
        Def("ev_sick", "她有点发烧（或崴了脚），嘴上说没事，却明显需要人照顾。", "意外", 2, 4, ANY, 1),
        // ── 亲密 / 挚爱（3–4 阶段）────────────────────────────
        Def("ev_stay", "她主动说今晚不想一个人待着，问你能不能留下来陪陪她。", "亲密", 3, 4, NIGHT, 2),
        Def("ev_confess", "她吃醋吃到摊牌，承认自己很在意你和别人之间的距离。", "情绪", 3, 4, ANY, 2),
        Def("ev_future", "她认真地说起「以后」，想和你商量一件关于两个人的长期打算。", "关系", 3, 4, ANY, 2),
        Def("ev_meet", "她想带你去见一个对她很重要的人（或把你介绍给她的朋友）。", "关系", 3, 4, DAY + EVE, 1),
        Def("ev_night", "她半夜醒来，确认你还在旁边，忽然说了很多平时不会说的心里话。", "亲密", 3, 4, NIGHT, 1),
        Def("ev_gift", "她准备了一个小礼物（或纪念日惊喜），故作镇定地让你打开。", "关系", 3, 4, ANY, 1),
        Def("ev_past", "她第一次在你面前说起一段一直没提过的过去，声音很轻。", "关系", 3, 4, ANY, 1),
        // ── 挚爱（4 阶段）────────────────────────────────────
        Def("ev_key", "她把一件只交给最亲近之人的东西放到你手里，说：「放你那儿吧。」", "亲密", 4, 4, ANY, 2),
        Def("ev_together", "她提起想和你一起住（或一起过下一个重要的日子），语气很轻，却很认真。", "关系", 4, 4, ANY, 1),
        Def("ev_anxious", "她因为你晚归（或一时联系不上）明显不安，见到你后抱着你不肯松手。", "情绪", 4, 4, ANY, 1)
    )

    fun candidates(score: Int, minuteOfDay: Int, recent: List<String>): List<Def> {
        val tier = Intimacy.tierOf(score).index
        val slot = slotOf(minuteOfDay)
        return POOL.filter { d ->
            tier in d.minTier..d.maxTier &&
                (d.slots.isEmpty() || slot in d.slots) &&
                d.id !in recent
        }
    }

    /**
     * 纯判定：roll / pick 都在 0.0..1.0（不含 1），方便单测不依赖随机数实现。
     * 返回 null = 本轮没有突发事件。
     */
    fun decide(
        state: IncidentState,
        score: Int,
        day: Int,
        minuteOfDay: Int,
        turn: Int,
        roll: Double,
        pick: Double
    ): Def? {
        if (state.lastTurn > 0 && turn - state.lastTurn < COOLDOWN_TURNS) return null
        val countToday = if (state.lastDay == day) state.dayCount else 0
        if (countToday >= MAX_PER_DAY) return null
        val tier = Intimacy.tierOf(score).index
        if (roll < 0.0 || roll >= chanceFor(tier)) return null
        val pool = candidates(score, minuteOfDay, state.recent)
        if (pool.isEmpty()) return null
        val total = pool.sumOf { it.weight }
        if (total <= 0) return null
        var target = ((pick % 1.0 + 1.0) % 1.0) * total
        for (d in pool) {
            target -= d.weight
            if (target < 0.0) return d
        }
        return pool.last()
    }

    /**
     * 掷骰。种子只由存档 id、会话 id 与玩家轮次决定：同一轮重试结果一致，
     * 不会靠反复重试刷出想要的事件；换了轮次才是新的一次机会。
     */
    fun maybeTrigger(
        state: IncidentState,
        score: Int,
        day: Int,
        minuteOfDay: Int,
        turn: Int,
        saveId: String,
        chatId: String
    ): Def? {
        val rng = Random(seedOf(saveId, chatId, turn))
        val roll = rng.nextDouble()
        val pick = rng.nextDouble()
        return decide(state, score, day, minuteOfDay, turn, roll, pick)
    }

    fun seedOf(saveId: String, chatId: String, turn: Int): Long {
        val a = saveId.hashCode().toLong() and 0xFFFFFFFFL
        val b = chatId.hashCode().toLong() and 0xFFFFFFFFL
        return (a * 1_000_003L) xor (b * 31_337L) xor (turn.toLong() * 7_919L)
    }

    /** 触发后更新状态：记冷却、当天次数、最近出现过的事件。 */
    fun triggered(state: IncidentState, def: Def, turn: Int, day: Int): IncidentState {
        val sameDay = state.lastDay == day
        return state.copy(
            lastTurn = turn,
            lastDay = day,
            dayCount = if (sameDay) state.dayCount + 1 else 1,
            recent = (listOf(def.id) + state.recent).distinct().take(RECENT_KEEP),
            total = state.total + 1
        )
    }

    /** 供界面显示用：阶段名 + 事件类型（目前聊天里不主动展示，留给调试/测试）。 */
    fun describe(def: Def): String = "[${def.kind}] ${def.text}"
}
