package com.airoleplay.app.domain

/**
 * 把一条回复洗成适合朗读的文本。
 *
 * 要读的是「她说了什么」，不是「文本长什么样」：markdown 的星号、状态块残留、
 * 网关标记都该在出声前处理掉。动作描写保留内容，只去掉包裹的星号 ——
 * 系统语音读到「她低下头」本身是加分的，读到「星号 她低下头 星号」才是事故。
 */
object ReadAloud {

    /** 单条最长朗读字数。再长就不像一句回复，用户也没耐心听完。 */
    const val MAX = 1500

    fun speakable(raw: String): String {
        if (raw.isBlank()) return ""
        var text = TextRepair.fixLines(Prompt.stripResidue(raw))
        // 代码块与行内代码读出来毫无意义，整段去掉
        text = text.replace(Regex("""```[\s\S]*?```"""), " ")
        text = text.replace(Regex("""`([^`]*)`"""), "$1")
        // 加粗/斜体标记：只去符号，保留文字
        text = text.replace(Regex("""\*{3}(.+?)\*{3}"""), "$1")
        text = text.replace(Regex("""\*{2}(.+?)\*{2}"""), "$1")
        text = text.replace(Regex("""\*([^*\n]+)\*"""), "$1")
        // 标题井号、引用号
        text = text.replace(Regex("""(?m)^\s{0,3}#{1,6}\s*"""), "")
        text = text.replace(Regex("""(?m)^\s{0,3}>\s?"""), "")
        // 列表符号
        text = text.replace(Regex("""(?m)^\s*[-*+]\s+"""), "")
        // 多余空行压成一个停顿
        text = text.replace(Regex("""\n{3,}"""), "\n\n")
        text = text.replace(Regex("""[ \t]{2,}"""), " ")
        text = text.trim()
        if (text.none { it.isLetterOrDigit() }) return ""
        if (text.length > MAX) {
            val head = text.take(MAX)
            val cut = head.lastIndexOfAny(charArrayOf('。', '！', '？', '…', '\n'))
            text = if (cut >= MAX / 2) head.substring(0, cut + 1) else head.trimEnd() + "…"
        }
        return text
    }
}
