package com.airoleplay.app.domain

/**
 * 一轮请求到底发了什么、各占多少。
 *
 * 为什么要量：用户看到「上下文快满了」时，唯一能做的决定是——删记忆、清历史、
 * 换更大的模型，还是把角色卡里那段两千字的设定砍掉。不知道谁占的，就只能瞎试。
 *
 * 量的是**真正发出去的字符串长度**，不是估算模型内部的 token。system 由
 * [Prompt.build] 拼成，这里按 `【段落名】` 切开，得到的数字和它拼的完全同源，
 * 不会出现「面板说 800 字、实际发了 1200 字」这种对不上的情况。
 */
object ContextMeter {

    /**
     * 1 token 大约等于多少汉字。
     *
     * 与 `coreBudgetChars` 保持一致：那里用 `tokens / 1.5` 算能放多少字，
     * 这里反过来用同一个系数，两处数字才能互相印证。只用于展示，不参与裁剪。
     */
    const val CHARS_PER_TOKEN = 1.5f

    /** 每条消息在接口层的角色标记（`role` + 分隔符）大约占的 token。 */
    private const val MESSAGE_OVERHEAD = 4

    private val markerRe = Regex("(?m)^【([^】\\n]{1,12})】")

    /**
     * 系统提示按段落切开。
     *
     * 第一个标记之前的内容（「你正在参与一场沉浸式中文角色扮演…」）算基础指令；
     * 标记行本身与它后面的正文都算进这一段，所以各段相加正好等于原文总长。
     */
    fun split(system: String): List<ContextSection> {
        if (system.isEmpty()) return emptyList()
        val marks = markerRe.findAll(system).toList()
        if (marks.isEmpty()) return listOf(ContextSection("系统提示", system.length))
        val out = mutableListOf<ContextSection>()
        val head = system.substring(0, marks.first().range.first)
        if (head.isNotBlank()) out += ContextSection("基础指令", head.length)
        marks.forEachIndexed { i, m ->
            val end = if (i + 1 < marks.size) marks[i + 1].range.first else system.length
            out += ContextSection(m.groupValues[1], system.substring(m.range.first, end).length)
        }
        return out
    }

    /**
     * 把十几个小段并成用户看得懂的几个大块。
     *
     * 「角色描述」「角色设定」「玩家设定」「各人外貌」「补充设定」分开列没有意义——
     * 用户要做的决定是「人设是不是写太多了」，不是「角色描述比角色设定多几行」。
     * 合并顺序按第一次出现的先后，和提示词里的位置一致。
     */
    fun bucket(sections: List<ContextSection>): List<ContextSection> {
        val order = mutableListOf<String>()
        val sums = mutableMapOf<String, Int>()
        sections.forEach { s ->
            val key = BUCKET[s.name] ?: s.name
            if (key !in sums) order += key
            sums[key] = (sums[key] ?: 0) + s.chars
        }
        return order.map { ContextSection(it, sums[it] ?: 0) }
    }

    private val BUCKET = mapOf(
        "基础指令" to "基础指令",
        "技能" to "技能",
        "前置文档" to "前置文档",
        "角色描述" to "人设与设定",
        "角色设定" to "人设与设定",
        "各人设定" to "人设与设定",
        "玩家设定" to "人设与设定",
        "各人外貌" to "人设与设定",
        "补充设定" to "人设与设定",
        "各人补充设定" to "人设与设定",
        "当前状态值" to "状态与日程",
        "自定义数值" to "状态与日程",
        "今天" to "状态与日程",
        "明天" to "状态与日程",
        "世界模板" to "世界书",
        "核心记忆" to "核心记忆",
        "对话记忆" to "对话记忆",
        // 事实卡单独成块，不并进「人设与设定」：它和记忆一样是「用户会盯着看占比」的东西，
        // 而且只有 8 条，一眼就能看出有没有被挤掉。
        "事实" to "事实",
        "任务玩法" to "人设与设定",
        "表演要求" to "规则与格式",
        "输出格式" to "规则与格式"
    )

    /** 粗估 token。中文按 1.5 字一个，另加每条消息的角色标记开销。 */
    fun estimateTokens(chars: Int, messages: Int = 0): Int =
        (chars / CHARS_PER_TOKEN).toInt() + messages * MESSAGE_OVERHEAD

    /**
     * 量一轮。
     *
     * 只在真正发请求前调用：数字来自拼好的 system、裁好的 history 和最终发出去的
     * user 文本，所以「面板上看到的就是这一轮实际发出去的」。
     */
    fun measure(
        chatId: String,
        model: String,
        contextTokens: Int,
        system: String,
        history: List<Pair<String, String>>,
        historyDropped: Int,
        userText: String,
        noteText: String,
        memoryCount: Int,
        pinnedCount: Int,
        coreChars: Int,
        coreBudget: Int
    ): ContextReport {
        val parts = mutableListOf<ContextSection>()
        bucket(split(system)).filter { it.chars > 0 }.forEach { parts += it }

        val historyChars = history.sumOf { (role, text) -> role.length + text.length + 4 }
        if (history.isNotEmpty()) {
            val note = buildString {
                append("${history.size} 条")
                if (historyDropped > 0) append(" · 另有 $historyDropped 条被窗口挤掉")
            }
            parts += ContextSection("历史对话", historyChars, note)
        }
        if (noteText.isNotBlank()) {
            parts += ContextSection("作者注释", noteText.length, "只影响接下来的轮次")
        }
        if (userText.isNotBlank()) parts += ContextSection("本条消息", userText.length)

        val total = parts.sumOf { it.chars }
        val messages = history.size + 1 + if (noteText.isNotBlank()) 1 else 0
        return ContextReport(
            chatId = chatId,
            model = model,
            contextTokens = contextTokens,
            parts = parts,
            historyCount = history.size,
            historyDropped = historyDropped,
            memoryCount = memoryCount,
            pinnedCount = pinnedCount,
            coreChars = coreChars,
            coreBudget = coreBudget,
            totalChars = total,
            estTokens = estimateTokens(total, messages)
        )
    }
}

/** 一个可测量的段落：名字、字符数、括号里的小字补充。 */
data class ContextSection(
    val name: String,
    val chars: Int,
    val note: String = ""
)

/** 某一轮请求的构成快照。只活在内存里——它描述的是「刚才那一次」，不是长期状态。 */
data class ContextReport(
    val chatId: String,
    val model: String,
    /** 模型上下文窗口，未知时按 8192 算（与预算裁剪同一口径）。 */
    val contextTokens: Int,
    val parts: List<ContextSection>,
    val historyCount: Int,
    /** 因为只带最近 24 条而没发出去的消息数：这是用户最需要知道的一项。 */
    val historyDropped: Int,
    val memoryCount: Int,
    val pinnedCount: Int,
    val coreChars: Int,
    /** 核心记忆本轮的字数预算；关掉自动裁剪时是 [Int.MAX_VALUE]。 */
    val coreBudget: Int,
    val totalChars: Int,
    val estTokens: Int
) {
    /** 估算占用比例。上限未知时按 8K 算，宁可高估也别让人以为还很空。 */
    val percent: Int
        get() = if (contextTokens <= 0) 0 else (estTokens * 100 / contextTokens).coerceIn(0, 999)

    /**
     * 展示用的百分比。
     *
     * 128K 上下文里发 900 token，整数算是 0%——一个「0%」会让整个面板看着像坏了。
     * 不足 10% 时保留一位小数，超过就取整：小数值看趋势，大数值看压力。
     */
    fun percentText(): String {
        if (contextTokens <= 0) return "—"
        val p = estTokens * 100.0 / contextTokens
        return if (p < 10) String.format(java.util.Locale.US, "%.1f%%", p) else "${p.toInt()}%"
    }

    val nearLimit: Boolean get() = percent >= 80

    /** 核心记忆是不是已经顶到预算上限——超出的部分这一轮根本没发出去。 */
    val coreCapped: Boolean
        get() = coreBudget != Int.MAX_VALUE && coreChars >= (coreBudget * 0.95f).toInt()
}
