package com.airoleplay.app.domain

import java.time.LocalDate

/**
 * 从玩家这句话里认出「他指的是哪一天」，供记忆按日召回。
 *
 * 记忆节点本来就带 [com.airoleplay.app.data.MemoryNode.day]（游戏内第几天），
 * 以前却只按关键词捞，于是玩家问「昨天那家店叫什么」时，昨天的记忆如果
 * 没撞上二元组、又已经被挤出最近 6 条，就会答不上来。
 *
 * 这里只认**明确指向过去某一天**的说法，宁可漏也不误召回：
 *  - 相对日：昨天 / 昨日 / 昨儿、前天、大前天、N 天前（含中文数字）；
 *  - 具体公历日期：12月25日、2024年12月25日、12/25、2024-12-25（须启用剧情日历）；
 *  - 剧情日：第 3 天、第三天。
 *
 * 「今天」不单独处理：今天的记忆本就在最近窗口里，单独召回只会挤占关键词名额。
 * 明天 / 后天 / 三天后这类未来日期没有记忆，也不召回。
 */
object MemoryDate {

    private const val NUM = "[0-9]{1,4}|[零〇一二两三四五六七八九十]{1,3}"

    /** 昨天 / 昨日 / 昨儿、大前天、前天，长的排前面。 */
    private val RELATIVE = listOf(
        Regex("大前天") to 3,
        Regex("前天|前儿") to 2,
        Regex("昨天|昨日|昨儿") to 1
    )

    /** 「三天前」「3 天前」「两天前」。 */
    private val DAYS_AGO = Regex("($NUM)\\s*天\\s*前")

    /** 「第 3 天」「第三天」。 */
    private val DAY_INDEX = Regex("第\\s*($NUM)\\s*天")

    /** 「2024年12月25日」「12月25日/号」「12月25」（中文数字也认）。 */
    private val YMD_CN = Regex("(?:(\\d{4})\\s*年\\s*)?($NUM)\\s*月\\s*($NUM)\\s*[日号]?")

    /** 「2024/12/25」「2024-12-25」「12/25」「12-25」。 */
    private val YMD_SLASH = Regex("(?:(\\d{4})\\s*[/\\-]\\s*)?(\\d{1,2})\\s*[/\\-]\\s*(\\d{1,2})")

    /** 出现这些词的分句是在说剩余量 / 假设 / 未来，不是「某天发生过的事」。 */
    private val BLOCKERS = listOf("还有", "还剩", "剩", "差", "不到", "迟到", "提前", "需要", "再过", "只要", "还要", "如果", "要是", "假如", "假如是")

    private val CLAUSE_BREAKS = charArrayOf(
        '，', '。', '；', '！', '？', '、', '…', '—', '\n', ',', '.', ';', '!', '?'
    )

    /**
     * 这句话指向的游戏日集合（只含 1..[today]）。
     *
     * @param today 当前剧情第几天
     * @param anchorEpochDay 剧情日历起点（第 1 天对应的 epochDay）；null 时无法解析公历日期
     */
    fun referencedDays(query: String, today: Int, anchorEpochDay: Int?): Set<Int> {
        val cur = today.coerceAtLeast(1)
        if (query.isBlank()) return emptySet()
        val out = mutableSetOf<Int>()
        val clauses = splitClauses(query)

        for (clause in clauses) {
            val blocked = BLOCKERS.any { clause.contains(it) }
            if (blocked) continue

            var consumedRelative = false
            for ((re, offset) in RELATIVE) {
                if (re.containsMatchIn(clause)) {
                    val d = cur - offset
                    if (d >= 1) out += d
                    consumedRelative = true
                    break
                }
            }
            if (consumedRelative) continue

            // 「三天前」和「第 3 天」可能出现在同一句里，分别匹配
            DAYS_AGO.findAll(clause).forEach { m ->
                val n = StoryClock.parseNumber(m.groupValues[1]) ?: return@forEach
                if (n in 1..30) {
                    val d = cur - n
                    if (d >= 1) out += d
                }
            }
            DAY_INDEX.findAll(clause).forEach { m ->
                val n = StoryClock.parseNumber(m.groupValues[1]) ?: return@forEach
                if (n in 1..cur) out += n
            }

            // 具体公历日期：没设日历起点就无法映射到游戏日
            val anchor = StoryCalendar.validAnchor(anchorEpochDay)
            if (anchor != null) {
                ymdDate(YMD_CN.find(clause), anchor, cur)?.let { out += it }
                ymdDate(YMD_SLASH.find(clause), anchor, cur)?.let { out += it }
            }
        }
        return out
    }

    /** 把匹配到的年月日换算成不晚于 [today] 的最近一次游戏日。 */
    private fun ymdDate(m: MatchResult?, anchor: Int, today: Int): Int? {
        if (m == null) return null
        val g = m.groupValues
        val yearStr = g[1]
        val month = StoryClock.parseNumber(g[2]) ?: return null
        val day = StoryClock.parseNumber(g[3]) ?: return null
        if (month !in 1..12 || day !in 1..31) return null

        val anchorDate = StoryCalendar.dateOfEpochDay(anchor) ?: return null
        val todayDate = StoryCalendar.dateOf(today, anchor) ?: return null
        // 指定了年份：只在那一年里找；没指定：从当前年往回找最近一个不晚于今天的日期
        val years = if (yearStr.isNotBlank()) {
            val y = yearStr.toIntOrNull() ?: return null
            listOf(y)
        } else {
            todayDate.year downTo maxOf(StoryCalendar.MIN_YEAR, anchorDate.year, todayDate.year - 10)
        }
        for (y in years) {
            val date = runCatching { LocalDate.of(y, month, day) }.getOrNull() ?: continue
            val d = StoryCalendar.dayOf(date, anchor) ?: continue
            if (d in 1..today) return d
        }
        return null
    }

    /** 按标点切分，让「还有三天」这种分句不污染同句里「昨天」的判定。 */
    private fun splitClauses(text: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (ch in text) {
            if (ch in CLAUSE_BREAKS) {
                if (sb.isNotBlank()) out += sb.toString()
                sb.clear()
            } else sb.append(ch)
        }
        if (sb.isNotBlank()) out += sb.toString()
        return out
    }
}
