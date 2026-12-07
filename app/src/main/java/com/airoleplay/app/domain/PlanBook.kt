package com.airoleplay.app.domain

import com.airoleplay.app.data.Plan

/**
 * 前瞻记忆：还没发生的约定。
 *
 * 和 [MemoryPick] 的分工：
 *  - 记忆池记「发生过什么」，靠二元组召回，会被最近 6 条挤掉；
 *  - 这里记「说好要做什么」，不进池子、不参与淘汰、不进摘要，只按天倒计时。
 *
 * 时间口径是游戏内天数（[com.airoleplay.app.data.SaveSlot.day]），不是真实日期：
 * 有人一晚聊三十轮，有人三天聊一轮，挂钟时间和剧情推进对不上。
 */
object PlanBook {

    /** 最强的一天，再远就不值得占 prompt 了。 */
    const val MAX_OFFSET = 30

    private val planRe = Regex(
        "(?<when>大后天|后天|明天|明日|明早|明晚|次日|隔天|\\d{1,2}\\s*天(?:之)?后|下周[一二三四五六日天])" +
            "(?<what>[^，。！？；\\n]{2,20})"
    )

    private val hedges = listOf("如果", "要是", "假如", "万一", "若是", "倘若")
    private val questions = listOf("哪", "什么", "干嘛", "干什么", "吗", "？", "?")
    private val negatives = listOf("不去", "取消", "算了", "再说", "没空", "改天")

    /** 抽出来的短语常带主语和语气词，去掉才像一件事。 */
    private val subject = Regex("^(我们|咱们|大家|我|你|他|她|一起)+")
    private val tail = Regex("[吧啊呀哦呢嘛]+$")

    /** 「明天会更好」「明天要下雨」不是约定，是陈述。宁可漏，也别把噪音塞进 prompt。 */
    private val statementHeads = listOf("会", "要", "是", "有", "很", "太", "真", "不", "没", "就", "还", "又", "再")

    data class Found(val whenText: String, val what: String, val offset: Int)

    /**
     * 从一句话里抽一个约定。抽不到返回 null。
     *
     * 这是模型没给 plan 时的兜底，所以刻意从严：疑问句、否定句、假设句、
     * 以及「明天会更好」这类陈述句全部放过，避免把闲聊当成日程。
     */
    fun extract(text: String): Found? {
        if (text.isBlank()) return null
        for (m in planRe.findAll(text)) {
            val at = m.range.first
            val head = text.substring(maxOf(0, at - 6), at)
            if (hedges.any { head.contains(it) }) continue

            val whenText = m.groups["when"]?.value ?: continue
            val raw = m.groups["what"]?.value ?: continue
            val what = cleanWhat(raw) ?: continue
            val offset = offsetOf(whenText) ?: continue
            if (offset > MAX_OFFSET) continue
            return Found(whenText, what, offset)
        }
        return null
    }

    /** 时间词 → 距今天几天。抽不出数字就返回 null。 */
    fun offsetOf(whenText: String): Int? {
        val w = whenText.replace(" ", "")
        return when {
            w == "大后天" -> 3
            w == "后天" -> 2
            w == "明天" || w == "明日" || w == "明早" || w == "明晚" -> 1
            w == "次日" || w == "隔天" -> 1
            // 没有星期概念，「下周六」只能按一周后近似
            w.startsWith("下周") -> 7
            w.contains("天后") || w.contains("天之后") ->
                Regex("(\\d{1,2})").find(w)?.groupValues?.get(1)?.toIntOrNull()
            else -> null
        }
    }

    private fun cleanWhat(raw: String): String? {
        var s = raw.trim()
        if (negatives.any { s.contains(it) }) return null
        if (questions.any { s.contains(it) }) return null
        s = subject.replace(s, "")
        s = tail.replace(s, "").trim(' ', '，', '、')
        if (s.length < 2 || s.length > 20) return null
        if (statementHeads.any { s.startsWith(it) }) return null
        return s
    }

    /**
     * 把模型给的 what 洗成和正则路径同一个形状，否则「去露营吧」和「去露营」
     * 会被当成两件事，去重失效。
     */
    fun normalize(raw: String): String? = cleanWhat(raw)

    /** 同一件事不重复建卡：短语相同、到期日接近就算同一条。 */
    fun add(plans: List<Plan>, plan: Plan): List<Plan> {
        val dup = plans.any {
            it.status == "active" && it.text == plan.text && kotlin.math.abs(it.dueDay - plan.dueDay) <= 1
        }
        return if (dup) plans else plans + plan
    }

    /** 今天到期、还没被强提过的。 */
    fun strongToday(plans: List<Plan>, day: Int): List<Plan> =
        plans.filter { it.status == "active" && it.dueDay == day && it.noticedDay != day }

    /** 今天到期的全部（含已经提过的）。 */
    fun today(plans: List<Plan>, day: Int): List<Plan> =
        plans.filter { it.status == "active" && it.dueDay == day }

    fun tomorrow(plans: List<Plan>, day: Int): List<Plan> =
        plans.filter { it.status == "active" && it.dueDay == day + 1 }

    /**
     * 过期的计划从列表里摘掉，并把该写进记忆的句子一起返回。
     *
     * 必须摘掉而不是改成 missed：存档是整份 JSON 反复写盘的，留一堆死卡片
     * 只会让 plans 随游戏时长无限长。记忆里已经有一段话替它留痕了。
     *
     * 到期当天不算过期——那一整天它都有效。
     */
    fun tick(plans: List<Plan>, day: Int): Pair<List<Plan>, List<Plan>> {
        val active = plans.filter { it.status == "active" }
        val missed = active.filter { it.dueDay < day }
        if (missed.isEmpty()) return active to emptyList()
        return active.filter { it.dueDay >= day } to missed
    }

    /**
     * 没去成的约定进记忆池时用的句子。
     *
     * 刻意不说「没去成」：代码只知道日期过了，不知道剧情里到底去没去。
     * 写成中性陈述，既不和剧情打架，也能被她以后翻出来。
     */
    fun missedMemory(plan: Plan): String = "你们之前约好${plan.text}，后来这件事没有再被提起。"

    /**
     * 这一轮做完了某件约定的事，把它摘掉。
     *
     * 为什么要单独一条通路：计划原本只能靠 [tick] 按天数过期，而天数只在玩家写
     * 「第二天」时才前进。玩家改用旁白推进场景（「东西都搬到新家了」）时，
     * 卡片会永远挂在「明天」，每轮往 prompt 里注入一句「你们约好明天搬家」，
     * 剧情就被锁死在搬家前一天。完成态是一条不依赖天数的出口。
     *
     * 匹配刻意宽松：模型可能把「搬家」写成「搬新家」「把家搬完」，精确相等会漏，
     * 卡片留着就继续污染下一轮。先用包含判断，再退到字符重叠率。
     */
    fun complete(plans: List<Plan>, what: String): Pair<List<Plan>, List<Plan>> {
        val key = what.trim()
        if (key.isEmpty()) return plans to emptyList()
        val hit = plans.filter { p ->
            if (p.status != "active" || p.text.isBlank()) return@filter false
            val a = p.text
            // 长度必须接近才允许「互相包含」：否则「搬家工具买好了」会把「搬家」摘掉。
            val ratio = key.length.toFloat() / a.length
            val near = ratio in 0.5f..2f && (key.contains(a) || a.contains(key))
            // 兜底走字符重叠，双向阈值：
            //  - 计划本身的字要有一半以上出现在「做完了什么」里
            //  - 反过来那句话也不能比计划长太多
            val overlap = a.count { it in key }
            val similar = overlap >= 2 &&
                overlap.toFloat() / a.length > 0.5f &&
                overlap.toFloat() / key.length >= 0.3f
            a == key || (a.length >= 2 && key.length >= 2 && (near || similar))
        }
        if (hit.isEmpty()) return plans to emptyList()
        val ids = hit.map { it.id }.toHashSet()
        return plans.filterNot { it.id in ids } to hit
    }

    /** 完成态的说法。只收具体动词，单字「完」会把「说完」「看完」全误判成完成。 */
    private val doneMarks = listOf(
        "搬完", "搬好", "搬到", "收拾完", "整理完", "吃完", "到了", "到家",
        "结束", "搞定", "办完", "见完", "去过", "出发", "抵达"
    )

    /** 「差点搬完」也是含「搬完」的，不能当成做完了。 */
    private val vetoes = listOf("差点", "几乎", "还没", "没有", "未能", "没来得及")

    /**
     * 模型没给 planDone 时的兜底：从这一轮的话里认出「哪件约定的事做完了」。
     *
     * 必须同时有完成态词和「了 / 已经」，否则「明天搬到新家」会被当成已经搬完，
     * 卡片提前摘掉，之后她再也不提这件事。
     */
    fun doneFrom(text: String, plans: List<Plan>): Plan? {
        if (text.isBlank()) return null
        if (vetoes.any { text.contains(it) }) return null
        if (!text.contains("了") && !text.contains("已经")) return null
        if (doneMarks.none { text.contains(it) }) return null
        return plans.firstOrNull { p ->
            if (p.status != "active" || p.text.length < 2) return@firstOrNull false
            p.text.count { it in text }.toFloat() / p.text.length >= 0.6f
        }
    }
}
