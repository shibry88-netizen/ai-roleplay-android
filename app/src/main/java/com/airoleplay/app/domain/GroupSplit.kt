package com.airoleplay.app.domain

/**
 * 多人对话的一段：谁说的，以及去掉协议标记后的正文。
 *
 * [speaker] 为 null 表示旁白/未归属文本，**绝不**拿它冒充某个成员。
 * 以前 `splitGroup` 遇到不认识的前缀会并进上一位发言者，模型写错一个名字
 * 整段就串到别人头上；这里把「认不出」和「旁白」都显式留在 null 上。
 */
data class GroupSegment(
    val speaker: String?,
    val text: String
)

data class GroupSplitResult(
    val segments: List<GroupSegment>,
    /** 输出了成员名单之外的说话人前缀（如「路人甲：」），用于触发一次重试。 */
    val unknownSpeakers: List<String> = emptyList(),
    /** 这一段是否来自 <turn name="..."> 协议。 */
    val usedTurnTags: Boolean = false
)

/**
 * 多人对话（三人及以上）的发言切分。
 *
 * 优先认 `<turn name="角色名">…</turn>`；模型没照做时回退到宽容的「角色名：」行前缀：
 * 支持 Markdown 加粗/标题/列表/引用、方括号、括号里的动作、全角半角冒号、名字后空格。
 * 名字按长度倒序匹配，避免「林夏」抢走「林夏夏」。
 */
object GroupSplit {

    private val turnOpenRe = Regex(
        """<turn\b[^>]*?\bname\s*=\s*(?:"([^"]+)"|“([^”]+)”|'([^']+)'|([^\s>"“”']+))[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val turnCloseRe = Regex("""</turn\s*>""", RegexOption.IGNORE_CASE)
    private val anyTurnTagRe = Regex("""</?turn\b[^>]*>""", RegexOption.IGNORE_CASE)

    private val leadingMarkRe = Regex("""^[\s#>\-*_~•·]+""")
    private val numberedPrefixRe = Regex("""^\d{1,2}\s*[.、)）]\s*""")

    /** 这些是叙述标签，不是人名；出现「时间：深夜」不该当成不存在的角色。 */
    private val nonSpeakerLabels = setOf(
        "旁白", "系统", "时间", "场景", "背景", "注", "提示", "说明", "画面", "镜头",
        "群聊", "众人", "大家", "所有人", "玩家", "你"
    )

    private val unknownHeadRe = Regex(
        """^([^\s：:，。！？、；「」『』（）()\[\]【】*_`]{1,12})\s*(?:（[^）]{0,20}）|\([^)]{0,20}\))?\s*[：:]"""
    )

    /**
     * 切分一段模型输出。调用方应传已经剥掉 <state> 的正文；
     * 这里仍会再洗一次残片，防止直接调用时把状态块当成旁白。
     */
    fun parse(raw: String, memberNames: List<String>, playerName: String = ""): GroupSplitResult {
        val names = memberNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val sorted = names.sortedByDescending { it.length }
        var text = Prompt.stripResidue(trimPartialTurnTail(raw.trim())).replace("```", "").trim()
        if (text.isEmpty()) return GroupSplitResult(emptyList())

        // 1) 协议优先：<turn name="角色名">…</turn>，漏闭合标签也能吃。
        val opens = turnOpenRe.findAll(text).toList()
        if (opens.isNotEmpty()) {
            val segments = mutableListOf<GroupSegment>()
            val unknown = mutableListOf<String>()
            opens.forEachIndexed { i, m ->
                val spokenName = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                val start = m.range.last + 1
                val end = if (i + 1 < opens.size) opens[i + 1].range.first else text.length
                var body = text.substring(start, end)
                body = turnCloseRe.replace(body, "")
                body = anyTurnTagRe.replace(body, "")
                body = Prompt.stripResidue(body).trim()
                if (body.isBlank()) return@forEachIndexed
                val canonical = findMember(spokenName, names)
                if (canonical != null) {
                    addSegment(segments, canonical, body)
                } else {
                    if (spokenName.isNotBlank()) unknown += spokenName
                    val prefix = if (spokenName.isBlank()) "" else "$spokenName："
                    addSegment(segments, null, (prefix + body).trim())
                }
            }
            return GroupSplitResult(segments, unknown.distinct(), usedTurnTags = true)
        }

        // 2) 回退：宽容的「角色名：」行前缀。
        val segments = mutableListOf<GroupSegment>()
        val unknown = mutableListOf<String>()
        var current: String? = null
        var buffer = StringBuilder()
        var previousBlank = false

        fun flush() {
            val body = buffer.toString().trim()
            buffer = StringBuilder()
            if (body.isNotEmpty()) {
                if (current != null) addSegment(segments, current, body)
                else addSegment(segments, null, body)
            }
            current = null
        }

        for (rawLine in text.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                previousBlank = true
                continue
            }
            val norm = normalizePrefix(trimmed)
            if (norm.isEmpty()) continue

            val hit = matchKnown(norm, sorted)
            if (hit != null) {
                flush()
                current = hit.first
                buffer.append(hit.second)
                previousBlank = false
                continue
            }

            val headLabel = unknownHeadRe.find(norm)?.groupValues?.get(1)?.trim()
            if (headLabel != null && headLabel in nonSpeakerLabels) {
                // 「旁白：」「时间：」是叙述标签：另起一段旁白，不并进上一位成员的台词。
                flush()
                current = null
                buffer = StringBuilder(trimmed)
                previousBlank = false
                continue
            }

            val unknownName = matchUnknown(norm, names, playerName)
            if (unknownName != null) {
                flush()
                current = null
                buffer = StringBuilder(trimmed)
                unknown += unknownName
                previousBlank = false
                continue
            }

            if (buffer.isNotEmpty()) {
                if (previousBlank) buffer.append("\n\n") else buffer.append("\n")
            }
            buffer.append(trimmed)
            previousBlank = false
        }
        flush()

        if (segments.isEmpty()) segments += GroupSegment(null, text)
        return GroupSplitResult(segments, unknown.distinct(), usedTurnTags = false)
    }

    /**
     * 体检三人以上群聊的输出，返回 null 表示合格。
     * 只拦确定的问题：切不出任何成员、出现名单外的名字/玩家名、被 @ 的人漏段。
     */
    fun problem(
        raw: String,
        memberNames: List<String>,
        mentioned: List<String> = emptyList(),
        playerName: String = "",
        /** 场上只有一个人时允许不带 <turn> 的纯正文，视作这个唯一在场的人开口。 */
        allowPlainSingle: Boolean = false
    ): String? {
        val names = memberNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (names.isEmpty()) return null
        val result = parse(raw, names, playerName)
        val parsedSpeakers = result.segments.mapNotNull { it.speaker }.distinct()
        val speakers = if (parsedSpeakers.isEmpty() && allowPlainSingle && names.size == 1 && result.unknownSpeakers.isEmpty()) {
            names
        } else parsedSpeakers
        val unknown = result.unknownSpeakers

        if (unknown.isNotEmpty()) {
            val p = playerName.trim()
            if (p.isNotEmpty() && unknown.any { it.equals(p, ignoreCase = true) }) {
                return "出现了玩家名「$p」：不要替玩家说话，也不要给玩家写台词"
            }
            return "出现了不存在的角色名：${unknown.joinToString("、")}（本轮只有 ${names.joinToString("、")}）"
        }
        if (parsedSpeakers.isEmpty() && !(allowPlainSingle && names.size == 1)) {
            return "没有按 <turn name=\"角色名\"> 的格式分段"
        }
        val need = mentioned.map { it.trim() }.filter { it.isNotEmpty() }
        val missing = need.filter { it !in speakers }
        if (missing.isNotEmpty()) {
            return "本轮点名了 ${missing.joinToString("、")}，但没有写出对应段落"
        }
        return null
    }

    private fun addSegment(list: MutableList<GroupSegment>, speaker: String?, body: String) {
        val text = body.trim()
        if (text.isEmpty()) return
        if (speaker != null) {
            val last = list.lastOrNull()
            if (last != null && last.speaker == speaker) {
                list[list.lastIndex] = GroupSegment(speaker, last.text + "\n" + text)
                return
            }
        }
        list += GroupSegment(speaker, text)
    }

    private fun findMember(spoken: String, names: List<String>): String? {
        val n = spoken.trim()
        if (n.isEmpty()) return null
        return names.firstOrNull { it == n }
            ?: names.firstOrNull { it.equals(n, ignoreCase = true) }
    }

    /** 流式阶段末尾可能停在半截 `<turn name="…`，先压掉，避免把标签当成旁白。 */
    private fun trimPartialTurnTail(text: String): String {
        val cut = text.lastIndexOf('<')
        if (cut < 0) return text
        val tail = text.substring(cut)
        if (tail.contains('>')) return text
        val low = tail.lowercase()
        val isTurnStart = low == "<" || "<turn".startsWith(low) || low.startsWith("<turn") ||
            low == "</" || "</turn".startsWith(low) || low.startsWith("</turn")
        return if (isTurnStart && tail.length <= 48) text.substring(0, cut).trimEnd() else text
    }

    private fun normalizePrefix(line: String): String {
        var s = line
        while (true) {
            val next = leadingMarkRe.replace(s, "")
            if (next == s) break
            s = next
        }
        s = numberedPrefixRe.replace(s, "")
        return s.trimStart()
    }

    private fun skipMarks(line: String, from: Int): Int {
        var p = from
        while (p < line.length && line[p] in "*_`】]》」』\"”’") p++
        return p
    }

    /** 识别行首的已知角色名，返回 (规范名字, 正文)。 */
    private fun matchKnown(line: String, sortedNames: List<String>): Pair<String, String>? {
        val openBracket = when {
            line.startsWith("【") -> '【'
            line.startsWith("[") -> '['
            else -> null
        }
        val closeBracket = when (openBracket) {
            '【' -> '】'
            '[' -> ']'
            else -> null
        }
        val offset = if (openBracket != null) 1 else 0

        for (name in sortedNames) {
            if (!line.startsWith(name, offset)) continue

            if (closeBracket != null) {
                // 方括号写法：【名字】正文 / 【名字】：正文 / 【名字】**：**正文
                var p = offset + name.length
                if (p >= line.length || line[p] != closeBracket) continue
                p++
                while (p < line.length && isSpace(line[p])) p++
                if (line.startsWith("**", p) &&
                    (p + 2 >= line.length || line[p + 2] == '：' || line[p + 2] == ':' || isSpace(line[p + 2]))
                ) {
                    p += 2
                    while (p < line.length && isSpace(line[p])) p++
                }
                if (p < line.length && (line[p] == '：' || line[p] == ':')) {
                    p++
                    while (p < line.length && isSpace(line[p])) p++
                    if (line.startsWith("**", p)) {
                        p += 2
                        while (p < line.length && isSpace(line[p])) p++
                    }
                }
                return name to line.substring(p).trim()
            }

            var p = offset + name.length
            p = skipMarks(line, p)
            while (p < line.length && isSpace(line[p])) p++

            if (p < line.length && (line[p] == '（' || line[p] == '(')) {
                val close = if (line[p] == '（') '）' else ')'
                val q = line.indexOf(close, p + 1)
                if (q > p && q - p <= 32) {
                    p = q + 1
                    p = skipMarks(line, p)
                    while (p < line.length && isSpace(line[p])) p++
                }
            }

            if (p >= line.length) return name to ""
            val ch = line[p]
            if (ch == '：' || ch == ':') {
                p++
                while (p < line.length && isSpace(line[p])) p++
                // 只剥「**名字：**正文」这种冒号在加粗里的收尾星号；
                // 单个 *动作* 是正文的斜体标记，不能误吃。
                if (line.startsWith("**", p)) {
                    p += 2
                    while (p < line.length && isSpace(line[p])) p++
                }
                return name to line.substring(p).trim()
            }
        }
        return null
    }

    private fun isSpace(ch: Char): Boolean = ch == ' ' || ch == '\t' || ch == '\u3000'

    private fun matchUnknown(line: String, names: List<String>, playerName: String): String? {
        val m = unknownHeadRe.find(line) ?: return null
        val label = m.groupValues[1].trim()
        if (label.isEmpty()) return null
        if (label in nonSpeakerLabels) return null
        if (names.any { it.equals(label, ignoreCase = true) }) return null
        if (playerName.isNotBlank() && label.equals(playerName.trim(), ignoreCase = true)) return label
        if (label.all { it.isDigit() }) return null
        return label
    }
}
