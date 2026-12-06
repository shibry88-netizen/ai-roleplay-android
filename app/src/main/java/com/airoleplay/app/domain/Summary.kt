package com.airoleplay.app.domain

import com.airoleplay.app.data.MemoryNode

/**
 * 剧情摘要。
 *
 * 做法取自 RisuAI 的 SuperMemory：不追求「记住每一句」，而是把旧内容反复折叠成一段
 * 越写越准的主线摘要，再和新增记忆合并重写。这样聊到几百轮，开头发生的事仍然在。
 *
 * 和记忆条目的分工：
 *  - 记忆条目 = 原始素材，随时间被淘汰；
 *  - 摘要 = 折叠后的主线，永不淘汰，每次整段注入。
 *
 * 摘要刻意不带数值（m/d/de/shame）。数值是当下的状态，写进历史摘要只会让模型
 * 拿旧数值当现状，反而更容易串。
 */
object Summary {

    fun system(maxChars: Int): String = buildString {
        appendLine("你是剧情记录员。任务是把「已有摘要」和「新增记忆」合并成一段更完整的新摘要。")
        appendLine("要求：")
        appendLine("1. 不超过 ${maxChars.coerceIn(200, 2000)} 字，写不满就写短，不要凑字数。")
        appendLine("2. 按时间顺序叙述已经发生的事，用「他/她/名字」指人，不要用「玩家」「用户」。")
        appendLine("3. 必须保住这些：人物与称呼、地点、约定与承诺、关系的变化、还没解决的悬念。")
        appendLine("4. 只写发生过的事。不写评价、不写心理分析、不推测后续、不编造没出现过的细节。")
        appendLine("5. 直接输出摘要正文。不要标题、不要「摘要：」前缀、不要解释你做了什么。")
    }

    fun user(oldSummary: String, memories: List<MemoryNode>): String = buildString {
        if (oldSummary.isNotBlank()) {
            appendLine("【已有摘要】")
            appendLine(oldSummary.trim())
            appendLine()
        } else {
            appendLine("【已有摘要】（还没有，这是第一次整理）")
            appendLine()
        }
        appendLine("【新增记忆】")
        memories.forEach { appendLine("- ${it.text}") }
    }

    /** 该不该压一次。 */
    fun needsSummary(totalMemories: Int, summarizedCount: Int, every: Int): Boolean {
        if (every <= 0) return false
        if (totalMemories <= 0) return false
        return totalMemories - summarizedCount.coerceAtLeast(0) >= every
    }

    /**
     * 清洗模型返回的摘要。
     *
     * 模型偶尔会自作主张加标题、加代码块、把「摘要：」写出来，甚至会先解释一遍
     * 自己做了什么。这些都直接进 prompt，必须在这里挡住。
     */
    fun clean(raw: String, maxChars: Int): String {
        var t = raw.trim()
        // 去掉 ``` 围栏。去完可能又露出前导换行，必须再 trim 一次，
        // 否则下面的 ^ 前缀匹配会落空（^ 只认字符串开头）。
        t = t.replace(Regex("(?m)^\\s*```[a-zA-Z]*\\s*$"), "").trim()
        // 去掉常见的自述开头
        t = t.replace(Regex("^(好的|好，|以下是|这是|我为你|已为你)[^\\n]{0,30}\\n+"), "").trim()
        t = t.replace(Regex("^(剧情)?摘要[:：]\\s*"), "")
        t = TextRepair.fixLines(t)
        // 压掉连续空行
        t = t.replace(Regex("\\n{3,}"), "\n\n").trim()
        // 保护性截断：模型不听话时兜底，宁可少一句也不要几千字灌进 prompt
        val cap = (maxChars.coerceIn(200, 2000) * 1.6f).toInt()
        if (t.length > cap) {
            val cut = t.lastIndexOfAny(charArrayOf('。', '！', '？', '\n'), cap)
            t = if (cut > cap / 2) t.substring(0, cut + 1) else t.substring(0, cap)
        }
        return t.trim()
    }
}
