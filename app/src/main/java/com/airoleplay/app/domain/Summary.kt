package com.airoleplay.app.domain

import com.airoleplay.app.data.KeyEvent
import com.airoleplay.app.data.MemoryNode

/**
 * 核心记忆（旧名「剧情摘要」）。
 *
 * 分两层：
 *  - 对话记忆 = 每 N 轮一条的原始碎片，会被淘汰、按相关度召回；
 *  - 核心记忆 = 碎片反复折叠成的一条主线，只有一条，永不淘汰，整段注入。
 *
 * 做法取自 RisuAI 的 SuperMemory / MemGPT 的 core memory：不追求「记住每一句」，
 * 而是把旧内容反复重写成一段越写越准的主线。区别在于这里不让模型自己决定何时改，
 * 而是由 [com.airoleplay.app.data.SummaryConfig.everyMemories] 定量触发，行为可预测。
 *
 * 核心记忆刻意不带数值（m/d/de/shame）。数值是当下的状态，写进历史只会让模型
 * 拿旧数值当现状，反而更容易串。
 */
object Summary {

    /** 分节式核心记忆的四个小节，顺序即注入顺序。 */
    val SECTIONS = listOf("人物与关系", "已发生的事", "约定与承诺", "未解悬念")

    /** 事件簿条数上限。超了由旧到新挤掉，手动加的除外。 */
    const val EVENTS_MAX = 16

    /** 事件簿小节标题。模型偶尔写成「事件簿」，两种都认。 */
    private val EVENT_HEAD = Regex("(?m)^#{2,4}\\s*(关键事件|事件簿)\\s*$")

    /** 超过这个字数就必须分节，否则模型会写成流水账并靠重复凑字数。 */
    private const val STRUCTURED_FROM = 1500

    /** 允许用户填的上限。再高已经超过多数模型的单次输出能力。 */
    const val MAX_CHARS_LIMIT = 12000

    fun system(maxChars: Int): String {
        val target = maxChars.coerceIn(300, MAX_CHARS_LIMIT)
        return if (target <= STRUCTURED_FROM) narrative(target) else structured(target)
    }

    /** 短核心记忆：一段话叙述就够，分节反而浪费 token。 */
    private fun narrative(target: Int): String = buildString {
        appendLine("你是剧情记录员。任务是把「已有记忆」和「新增记忆」合并成一段更完整的新记忆。")
        appendLine("要求：")
        appendLine("1. 不超过 $target 字，写不满就写短，不要凑字数。")
        appendLine("2. 按时间顺序叙述已经发生的事，用「他/她/名字」指人，不要用「玩家」「用户」。")
        appendLine("3. 必须保住这些：人物与称呼、地点、约定与承诺、关系的变化、还没解决的悬念。")
        appendLine("4. 只写发生过的事。不写评价、不写心理分析、不推测后续、不编造没出现过的细节。")
        appendLine("5. 正文写完后空一行，再写一节「## 关键事件」，用「- 」列出 6 到 12 条。")
        appendLine("   每条一句话，写清谁做了什么、结果如何；同样只写发生过的事，不写心理活动。")
        appendLine("6. 除这一节之外不要写别的标题，不要写「摘要：」前缀，不要解释你做了什么。")
    }

    /** 长核心记忆：固定四节，按比例分配预算。 */
    private fun structured(target: Int): String = buildString {
        appendLine("你是剧情记录员。任务是把「已有核心记忆」和「新增记忆」合并重写成一份完整的核心记忆。")
        appendLine("这份记忆会整段注入角色扮演，是她记得的全部过往，必须准确、可查、不重复。")
        appendLine()
        appendLine("严格按下面五节输出，标题一字不改：")
        appendLine("## 人物与关系")
        appendLine("## 已发生的事")
        appendLine("## 约定与承诺")
        appendLine("## 未解悬念")
        appendLine("## 关键事件")
        appendLine()
        appendLine("要求：")
        appendLine("1. 前四节总长不超过 $target 字。建议占比：人物与关系 20%，已发生的事 55%，约定与承诺 15%，未解悬念 10%。")
        appendLine("2. 「已发生的事」按时间顺序写，每件事一到三句，写清谁做了什么、结果如何。")
        appendLine("3. 用名字或「他/她」指人，不要写「玩家」「用户」。")
        appendLine("4. 已有核心记忆里的事实默认全部保留。只有与新记忆冲突时才改，改的时候以新记忆为准。")
        appendLine("5. 写不满就写短。禁止为凑字数重复、扩写、补充没出现过的细节。")
        appendLine("6. 不要写心理分析、不要评价人物、不要推测后续。")
        appendLine("7. 「关键事件」用「- 」一行一条，写最关键的 8 到 16 条：谁做了什么、结果如何，一句话说完。")
        appendLine("   这一节要保住原话级别的细节（答应过什么、谁先走、丢了什么），不要写成概括。")
        appendLine("8. 直接输出正文。不要开场白，不要「核心记忆：」前缀，不要解释你做了什么。")
    }

    fun user(oldCore: String, memories: List<MemoryNode>, oldEvents: List<KeyEvent> = emptyList()): String = buildString {
        if (oldCore.isNotBlank()) {
            appendLine("【已有核心记忆】")
            appendLine(oldCore.trim())
            appendLine()
        } else {
            appendLine("【已有核心记忆】（还没有，这是第一次整理）")
            appendLine()
        }
        if (oldEvents.isNotEmpty()) {
            appendLine("【已有事件簿】（重写时默认保留，除非与新记忆冲突）")
            oldEvents.forEach { appendLine("- ${it.text}") }
            appendLine()
        }
        appendLine("【新增记忆】")
        memories.forEach { appendLine("- ${it.text}") }
        if (oldCore.isNotBlank() && memories.size <= 3) {
            appendLine()
            appendLine("（新增内容很少：只修改受影响的小节和事件，其余原文照抄，不要重写全文。）")
        }
    }

    /**
     * 把模型输出拆成「核心记忆正文」和「关键事件列表」。
     *
     * 事件单独存：正文会按 4 节预算裁剪，事件簿不能跟着被砍，
     * 否则刚记下的约定下一轮就被 fit 掉了。
     */
    fun splitEvents(text: String): Pair<String, List<String>> {
        val m = EVENT_HEAD.find(text) ?: return text.trim() to emptyList()
        val body = text.substring(0, m.range.first).trim()
        val events = text.substring(m.range.last + 1)
            .lines()
            .map { it.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.take(80) }
        // 正文被模型吃掉了（只输出了事件）：宁可留下原文，也不要让核心记忆变空
        if (body.isBlank()) return text.trim() to emptyList()
        return body to events.take(EVENTS_MAX)
    }

    /**
     * 事件簿的注入文本。
     *
     * 条数固定、每条完整，所以不用像正文那样按节裁剪，只在总预算不够时从后往前丢。
     */
    fun eventsBlock(
        events: List<KeyEvent>,
        budgetChars: Int,
        calendarStart: Int? = null
    ): String {
        if (events.isEmpty() || budgetChars <= 40) return ""
        val head = "## 关键事件\n"
        val sb = StringBuilder(head)
        for (e in events) {
            // 带日期的旧事件前加 [2024-12-23 周一 · 第 3 天]；旧数据 day=0 保持原样。
            val stamp = StoryCalendar.stamp(e.day, calendarStart)
            val prefix = if (stamp.isBlank()) "" else "[$stamp] "
            val line = "- $prefix${e.text.trim()}\n"
            if (sb.length + line.length > budgetChars) break
            sb.append(line)
        }
        return if (sb.length <= head.length) "" else sb.toString().trim()
    }

    /**
     * 合并一次摘要产出的新事件与旧事件。
     *
     * 规则：手动加的永远在；自动生成的整批换新（摘要是全量重写，旧事件已经进正文了）；
     * 新的一批如果模型偷懒没给，就沿用上一批，不能因为一次失败把事件簿清空。
     *
     * 日期不能整批刷成「今天」：模型重写摘要时会把大部分旧事件原样抄回来，
     * 每条都改成当前游戏日的话，昨天的约定第二天就变成今天发生的事了。
     * 文字没变的沿用旧事件原来的 day，只有真正新出现的条目才记当前 [day]。
     */
    fun mergeEvents(old: List<KeyEvent>, fresh: List<String>, now: Long, day: Int = 0): List<KeyEvent> {
        val manual = old.filter { it.manual }
        val manualTexts = manual.map { eventKey(it.text) }.toHashSet()
        val oldAuto = old.filterNot { it.manual }.associateBy { eventKey(it.text) }
        val seen = HashSet<String>()
        val generated = fresh
            .filter { it.isNotBlank() }
            .filter { seen.add(eventKey(it)) && eventKey(it) !in manualTexts }
            .mapIndexed { i, t ->
                val prev = oldAuto[eventKey(t)]
                KeyEvent(
                    id = "ev_${now}_$i",
                    text = t,
                    day = prev?.day ?: day,
                    ts = now,
                    manual = false
                )
            }
        val auto = if (generated.isNotEmpty()) generated else old.filterNot { it.manual }
        // 手动的一直在，自动的按时间取最新的补位
        return (manual + auto).takeLast(EVENTS_MAX)
    }

    /** 事件文本比对键：忽略首尾空白与句末标点，模型多加一个句号不算改过。 */
    private fun eventKey(s: String): String =
        s.trim().trimEnd('。', '.', '；', ';', '！', '!', '？', '?').replace(Regex("\\s+"), " ")

    /** 该不该重写一次。 */
    fun needsSummary(totalMemories: Int, summarizedCount: Int, every: Int): Boolean {
        if (every <= 0) return false
        if (totalMemories <= 0) return false
        return totalMemories - summarizedCount.coerceAtLeast(0) >= every
    }

    /** 中文按 1 字 ≈ 1.5 token 估，宁可高估。 */
    fun estimateTokens(text: String): Int = (text.length * 1.5f).toInt()

    /**
     * 按上下文预算裁剪核心记忆。
     *
     * 8000 字核心记忆 ≈ 12000 token，塞进 8K 上下文的模型会直接把 prompt 撑爆，
     * 表现是接口报错或者模型开始胡说。这里按节裁剪：人物与约定优先保住，
     * 「已发生的事」丢掉最早的段落——近的事比远的事更有用。
     *
     * @param budgetChars 允许占用的字数
     */
    fun fit(core: String, budgetChars: Int): String {
        val text = core.trim()
        if (text.isEmpty()) return text
        if (text.length <= budgetChars) return text
        if (budgetChars <= 0) return ""

        val parts = splitSections(text)
        // 没有节结构（短记忆或老数据）：按段落保留尾部，近的事更重要
        if (parts.size <= 1) return tailFit(text, budgetChars)

        val head = parts.firstOrNull { it.first == "人物与关系" }?.second.orEmpty()
        val events = parts.firstOrNull { it.first == "已发生的事" }?.second.orEmpty()
        val promises = parts.firstOrNull { it.first == "约定与承诺" }?.second.orEmpty()
        val open = parts.firstOrNull { it.first == "未解悬念" }?.second.orEmpty()

        // 四个标题 + 空行的固定开销
        val bodyBudget = (budgetChars - 48).coerceAtLeast(80)

        // 人物、约定、悬念各自设上限，剩下的全给「已发生的事」。
        // 不能按注入顺序先到先得：事件一节往往最长，会把约定和悬念挤成零。
        fun clamp(src: String, ratio: Float): String {
            if (src.isEmpty()) return ""
            val cap = (bodyBudget * ratio).toInt().coerceAtLeast(60)
            return if (src.length <= cap) src else headFit(src, cap)
        }

        val headOut = clamp(head, 0.30f)
        val promiseOut = clamp(promises, 0.18f)
        val openOut = clamp(open, 0.12f)
        val fixed = headOut.length + promiseOut.length + openOut.length
        val eventRoom = (bodyBudget - fixed).coerceAtLeast(0)
        val eventOut = when {
            events.isEmpty() || eventRoom < 80 -> ""
            events.length <= eventRoom -> events
            else -> tailFit(events, eventRoom)
        }

        return buildString {
            if (headOut.isNotBlank()) appendLine("## 人物与关系").appendLine(headOut).appendLine()
            if (eventOut.isNotBlank()) appendLine("## 已发生的事").appendLine(eventOut).appendLine()
            if (promiseOut.isNotBlank()) appendLine("## 约定与承诺").appendLine(promiseOut).appendLine()
            if (openOut.isNotBlank()) appendLine("## 未解悬念").appendLine(openOut)
        }.trim()
    }

    /** 按 `## 标题` 切节。没有标题就返回单节，title 为空。 */
    fun splitSections(text: String): List<Pair<String, String>> {
        val lines = text.lines()
        val out = mutableListOf<Pair<String, String>>()
        var title: String? = null
        val buf = StringBuilder()
        fun flush() {
            val body = buf.toString().trim()
            if (title != null || body.isNotEmpty()) out += (title ?: "") to body
            buf.clear()
            title = null
        }
        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("##")) {
                flush()
                title = t.removePrefix("##").trim()
            } else {
                buf.appendLine(line)
            }
        }
        flush()
        return out.filter { it.first.isNotEmpty() || it.second.isNotEmpty() }
    }

    /** 保留尾部（最近的内容），在开头标一句省略提示。 */
    private fun tailFit(text: String, budget: Int): String {
        if (text.length <= budget) return text
        val note = "（早期内容已省略）\n"
        val room = (budget - note.length).coerceAtLeast(60)
        var cut = text.length - room
        // 尽量从段落开头切，避免半句话
        val nl = text.indexOf('\n', cut)
        if (nl in 0 until text.length - 40) cut = nl + 1
        return note + text.substring(cut).trimStart()
    }

    /** 保留头部，末尾标省略。 */
    private fun headFit(text: String, budget: Int): String {
        if (text.length <= budget) return text
        val note = "\n（下略）"
        val room = (budget - note.length).coerceAtLeast(40)
        var cut = room
        val stop = text.lastIndexOfAny(charArrayOf('。', '！', '？', '\n'), cut)
        if (stop > room / 2) cut = stop + 1
        return text.substring(0, cut).trimEnd() + note
    }

    /**
     * 清洗模型返回的核心记忆。
     *
     * 模型偶尔会自作主张加标题、加代码块、把「核心记忆：」写出来，甚至会先解释一遍
     * 自己做了什么。这些都直接进 prompt，必须在这里挡住。
     */
    fun clean(raw: String, maxChars: Int): String {
        val limit = maxChars.coerceIn(300, MAX_CHARS_LIMIT)
        var t = raw.trim()
        // 去掉 ``` 围栏。去完可能又露出前导换行，必须再 trim 一次，
        // 否则下面的 ^ 前缀匹配会落空（^ 只认字符串开头）。
        t = t.replace(Regex("(?m)^\\s*```[a-zA-Z]*\\s*$"), "").trim()
        // 去掉常见的自述开头
        t = t.replace(Regex("^(好的|好，|以下是|这是|我为你|已为你)[^\\n]{0,40}\\n+"), "").trim()
        t = t.replace(Regex("^(剧情)?(核心记忆|摘要)[:：]\\s*"), "")
        t = TextRepair.fixLines(t)
        // 压掉连续空行
        t = t.replace(Regex("\\n{3,}"), "\n\n").trim()
        // 保护性截断：模型不听话时兜底。允许 1.4 倍余量，再把尾巴切在段落边界上。
        val cap = (limit * 1.4f).toInt()
        if (t.length > cap) {
            val para = t.lastIndexOf("\n\n", cap)
            val sentence = t.lastIndexOfAny(charArrayOf('。', '！', '？', '\n'), cap)
            t = when {
                para > cap / 2 -> t.substring(0, para)
                sentence > cap / 2 -> t.substring(0, sentence + 1)
                else -> t.substring(0, cap)
            }
        }
        return t.trim()
    }
}
