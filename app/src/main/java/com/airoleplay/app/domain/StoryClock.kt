package com.airoleplay.app.domain

import java.util.Locale

/**
 * 剧情时钟：第 N 天 + 当天的第几分钟。
 *
 * 和现实时间**完全无关**：不读系统时钟，也不在后台走字。关掉 App 十天再打开，
 * 还是离开时那一刻——剧情时间只属于剧情。时间只在两种时候前进：
 *
 *  1. 模型在状态块里给 `t`（这一轮过去多少分钟）或 `at`（把钟点说定了）；
 *  2. 模型漏了，用 [parseDuration] / [parseClockMinute] 从台词与旁白里兜底。
 *
 * 兜底只认明确的说法（「15 分钟过去」「一小时后」「现在是下午三点」），
 * 宁可少走也不乱走：把「还有 15 分钟」当成流逝，比不走更糟。
 */
object StoryClock {

    const val DAY_MINUTES = 24 * 60

    /** 新存档与跨日的默认钟点：07:20。 */
    const val DEFAULT_MINUTE = 7 * 60 + 20

    /** 存档里表示「还没定过钟点」。对外一律按 [DEFAULT_MINUTE] 算。 */
    const val UNKNOWN = -1

    /** 单轮最多推进 30 天。再长就不是「聊着聊着过了几天」，该另起存档了。 */
    const val MAX_ADVANCE_MINUTES = 30 * DAY_MINUTES

    /** 兜底解析最多认 30 天，防止一句「十年后」把存档冲掉。 */
    private const val MAX_FALLBACK_MINUTES = 30 * DAY_MINUTES

    /**
     * 模型给的 `t` 单轮上限：12 小时。
     *
     * 3.27.0 只做了 30 天的总封顶，等于没封。实测模型很爱在普通一轮里写
     * 「三天后」「一周后」来推进剧情，一句话就把存档从第 1 天甩到第 8 天，
     * 玩家根本没这个意图。真要跳更久，得由玩家自己说「三天后」——
     * 那种情况走跨日词，不受这个上限约束。
     */
    const val MAX_MODEL_STEP_MINUTES = 12 * 60

    /**
     * 玩家把钟点说死了（「晚上六点」），这一轮就不再叠加流逝量。
     *
     * 3.32.0 之前两者是叠加的：玩家说「晚上六点」= 18:00，模型台词里再来一句
     * 「十八个小时过去了」，时间就被推到第二天 12:00。玩家说钟点的意思是
     * 「现在就是六点」，不是「六点之后再过多久」——钟点已经包含了全部信息，
     * 再叠加就是把两个互斥的设定加在一起。
     *
     * 玩家真想说「六点，然后过了三小时」，会写成两句，第二句才会走流逝量。
     */
    fun resolveStated(
        day: Int,
        minuteOfDay: Int,
        statedMinute: Int?,
        advance: Int?
    ): Pair<Int, Int> {
        if (statedMinute != null) return day.coerceAtLeast(1) to minute(statedMinute)
        if (advance == null || advance <= 0) return day.coerceAtLeast(1) to minute(minuteOfDay)
        return plus(day, minuteOfDay, advance)
    }

    /**
     * 时间只许往前走，不许往回拨。
     *
     * 「现在是下午三点」如果出现在已经 21:40 的剧情里，多半是模型在回顾、
     * 在假设、或者干脆在编。往回拨会让约定、跨日结算、羞耻减半全部错乱。
     * 玩家真想回到某个钟点，重开一局比拨回去合理。
     */
    fun forwardOnly(day: Int, minuteOfDay: Int, nextDay: Int, nextMinute: Int): Pair<Int, Int> {
        val cur = (day.coerceAtLeast(1) - 1) * DAY_MINUTES + minute(minuteOfDay)
        val nxt = (nextDay.coerceAtLeast(1) - 1) * DAY_MINUTES + minute(nextMinute)
        return if (nxt >= cur) nextDay.coerceAtLeast(1) to minute(nextMinute)
        else day.coerceAtLeast(1) to minute(minuteOfDay)
    }

    fun minute(minuteOfDay: Int): Int =
        if (minuteOfDay in 0 until DAY_MINUTES) minuteOfDay else DEFAULT_MINUTE

    fun clock(day: Int, minuteOfDay: Int): Pair<Int, Int> =
        day.coerceAtLeast(1) to minute(minuteOfDay)

    /** 加分钟，跨零点自动进到下一天。 */
    fun plus(day: Int, minuteOfDay: Int, addMinutes: Int): Pair<Int, Int> {
        val total = (day.coerceAtLeast(1) - 1) * DAY_MINUTES + minute(minuteOfDay) + addMinutes
        val d = Math.floorDiv(total, DAY_MINUTES) + 1
        val m = Math.floorMod(total, DAY_MINUTES)
        return d.coerceAtLeast(1) to m
    }

    /** 把钟点定死在某一天的某一刻。 */
    fun at(day: Int, hour: Int, minuteOfHour: Int): Pair<Int, Int> =
        day.coerceAtLeast(1) to (hour.coerceIn(0, 23) * 60 + minuteOfHour.coerceIn(0, 59))

    fun hhmm(minuteOfDay: Int): String {
        val m = minute(minuteOfDay)
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
    }

    /** 时段。给提示词和界面共用一套口径，避免「晚上」和「夜里」两种说法打架。 */
    fun phase(minuteOfDay: Int): String = when (minute(minuteOfDay) / 60) {
        in 0..4 -> "凌晨"
        in 5..7 -> "清晨"
        in 8..10 -> "上午"
        in 11..12 -> "中午"
        in 13..16 -> "下午"
        in 17..18 -> "黄昏"
        in 19..22 -> "夜"
        else -> "深夜"
    }

    /**
     * 顶栏用的短格式：「第 3 天 21:40」。
     *
     * 时段不带了：320dp 的机器上标题列只剩九十来 dp，多一个「· 夜」
     * 就会把右边的数值整段挤掉，而时段从钟点本身也看得出来。
     */
    fun short(day: Int, minuteOfDay: Int): String =
        "第 ${day.coerceAtLeast(1)} 天 ${hhmm(minuteOfDay)}"

    /** 「第 3 天 · 21:40 · 夜」。提示词用这份，信息更全。 */
    fun label(day: Int, minuteOfDay: Int): String =
        "第 ${day.coerceAtLeast(1)} 天 · ${hhmm(minuteOfDay)} · ${phase(minuteOfDay)}"

    // ---------- 兜底解析 ----------

    private const val NUM = "[0-9]{1,3}|[零〇一二两三四五六七八九十]{1,3}|半"
    private const val UNIT = "分钟|分|小时|钟头|刻钟|天"

    /**
     * 「又过了 15 分钟」「过了半个小时」「过了整整两小时」。
     *
     * 「整整 / 足足」不能单独当前缀 —— 那是数量修饰，不是「时间在走」。
     * 3.37.0 把它当独立前缀，于是「还陪我看了整整一天的电影」被算成又过了一天，
     * 玩家看完一场电影从第 2 天跳到第 3 天。只有跟在「过了」后面才算。
     */
    private val durationAfter = Regex(
        "(?:又)?(?:过了|过去了|经过了|隔了)\\s*(?:整整|足足)?\\s*($NUM)\\s*(?:个)?\\s*($UNIT)"
    )

    /**
     * 「整整两个小时」「足足三刻钟」—— 只有数量词，没有「过了 / 之后」。
     *
     * 小时级这样说是时间真的过去了，照认；但「天」不行：
     * 「还陪我看了整整一天的电影」是在说今天这一天怎么过的，不是「又过了一天」。
     * 天数必须带明确标记（见 [parseDuration]），差一天和差两小时不是一个量级。
     */
    private val durationQuantity = Regex("(?:整整|足足)\\s*($NUM)\\s*(?:个)?\\s*($UNIT)")

    /** 「15 分钟过去了」「一小时后」「三天后」。 */
    private val durationBefore = Regex("($NUM)\\s*(?:个)?\\s*($UNIT)\\s*(?:过去|过去了|之后|以后|后)")

    /** 出现这些词的分句不是「时间在走」，是剩余量、迟到或提前。 */
    private val durationBlockers = listOf(
        "还有", "还剩", "剩", "差", "不到", "迟到", "提前", "需要", "再过", "只要", "还要"
    )

    private val clockRe = Regex(
        "(凌晨|清晨|早上|早晨|上午|中午|下午|傍晚|黄昏|晚上|夜里|深夜)?\\s*" +
            "([0-9]{1,2}|[零〇一二两三四五六七八九十]{1,3})\\s*[点時时]\\s*" +
            "(半|一刻|三刻|[0-9]{1,2}\\s*分?|[零〇一二两三四五六七八九十]{1,3}\\s*分)?"
    )

    private val hhmmRe = Regex("([01]?[0-9]|2[0-3])\\s*[:：]\\s*([0-5][0-9])")

    private val clauseBreaks = charArrayOf(
        '，', '。', '；', '！', '？', '、', '…', '—', '\n',
        ',', '.', ';', '!', '?'
    )

    /**
     * 这一轮过去了多少分钟。
     *
     * 只认明确说法；「还有 15 分钟」「他迟到了 15 分钟」「15 分钟的路」都不算。
     * 返回 null 表示看不出来，调用方保持原时间不动。
     */
    fun parseDuration(
        text: String,
        allowDays: Boolean = true,
        capMinutes: Int = MAX_FALLBACK_MINUTES
    ): Int? {
        if (text.isBlank()) return null
        val explicit = durationAfter.find(text) ?: durationBefore.find(text)
        // 只有数量词、没有「过了 / 之后」的那种（「整整两个小时」）
        val byQuantityOnly = explicit == null
        val hit = explicit ?: durationQuantity.find(text) ?: return null
        if (blocked(text, hit.range.first)) return null
        val n = parseNumber(hit.groupValues[1]) ?: return null
        val unit = hit.groupValues[2]
        // 模型的台词里不认「天」：一句「三天后」能把存档甩出去三天，
        // 而玩家根本没这个意图。日期推进权归玩家，模型最多推进 12 小时。
        if (unit == "天" && !allowDays) return null
        // 天数必须带「过了 / 之后」，光有「整整」不算 —— 「看了整整一天电影」是回顾。
        if (unit == "天" && byQuantityOnly) return null
        val minutes = when (unit) {
            "分钟", "分" -> if (hit.groupValues[1] == "半") null else n
            "刻钟" -> n * 15
            "小时", "钟头" -> if (hit.groupValues[1] == "半") 30 else n * 60
            "天" -> n * DAY_MINUTES
            else -> null
        } ?: return null
        if (minutes <= 0) return null
        return minutes.coerceAtMost(capMinutes)
    }

    /**
     * 把「现在是下午三点」「晚上八点半」解析成当天的第几分钟。
     *
     * 要求句子里有「现在 / 已经 / 此刻 / 到了 / 改到」这类明确的定调词，
     * 或者时间就在句首。否则「他三点就走了」会被当成现在三点。
     */
    fun parseClockMinute(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty()) return null
        hhmmRe.find(t)?.let { m ->
            return intOf(m.groupValues[1]) * 60 + intOf(m.groupValues[2])
        }
        for (m in clockRe.findAll(t)) {
            val phase = m.groupValues[1]
            if (!clockContextOk(t, m.range.first, phase.isNotEmpty())) continue
            val hour = parseNumber(m.groupValues[2]) ?: continue
            if (hour !in 0..23) continue
            val minuteOfHour = when (val tail = m.groupValues[3].trim()) {
                "" -> 0
                "半" -> 30
                "一刻" -> 15
                "三刻" -> 45
                else -> parseNumber(tail.removeSuffix("分").trim()) ?: 0
            }
            if (minuteOfHour !in 0..59) continue
            val h = withPhase(phase, hour)
            return h * 60 + minuteOfHour
        }
        return null
    }

    private fun intOf(s: String): Int = s.toIntOrNull() ?: 0

    private fun withPhase(phase: String, hour: Int): Int = when (phase) {
        "凌晨" -> if (hour == 12) 0 else hour
        "清晨", "早上", "早晨", "上午" -> hour
        "中午" -> if (hour in 1..5) hour + 12 else hour
        "下午", "傍晚", "黄昏" -> if (hour < 12) hour + 12 else hour
        "晚上", "夜里" -> if (hour == 12) 0 else if (hour < 12) hour + 12 else hour
        "深夜" -> if (hour == 12) 0 else hour
        else -> hour
    }

    /** 分句里有「还有 / 剩 / 迟到」这类词，就不是时间在往前走。 */
    private fun blocked(text: String, at: Int): Boolean {
        val head = text.substring(maxOf(0, at - 12), at)
        val cut = head.indexOfLast { ch -> ch in clauseBreaks }
        val clause = if (cut >= 0) head.substring(cut + 1) else head
        return durationBlockers.any { clause.contains(it) }
    }

    /** 钟点前面得有定调词，或者本来就在句首。 */
    private fun clockContextOk(text: String, at: Int, hasPhase: Boolean): Boolean {
        // 句首的「三点」可能是「三点建议」，只有带了上午/晚上这类时段词才算钟点
        if (at == 0) return hasPhase
        val head = text.substring(maxOf(0, at - 12), at)
        val cut = head.indexOfLast { ch -> ch in clauseBreaks }
        val clause = if (cut >= 0) head.substring(cut + 1) else head
        if (clause.isBlank()) return true
        return listOf("现在是", "现在", "已经", "此刻", "此时", "时间", "到了", "改到", "设为", "就是")
            .any { clause.contains(it) }
    }

    /** 阿拉伯数字与常见中文数字（十 / 二十 / 十二 / 二十一）→ 整数；「半」= 30。 */
    fun parseNumber(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        s.toIntOrNull()?.let { return it }
        if (s == "半") return 30
        var total = 0
        var cur = 0
        for (ch in s) {
            when {
                ch == '十' -> {
                    total += (if (cur == 0) 1 else cur) * 10
                    cur = 0
                }
                ch in DIGITS -> cur = DIGITS.getValue(ch)
                else -> return null
            }
        }
        return total + cur
    }

    private val DIGITS: Map<Char, Int> = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )
}
