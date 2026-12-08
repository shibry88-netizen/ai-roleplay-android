package com.airoleplay.app.domain

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * 修复「多字节字节流被当作单字节代码页解码」造成的乱码。
 *
 * 现象：`她抬了下眼` 变成 `å¥¹æŠ¬äº†ä¸‹çœ¼`（UTF-8 字节被当 cp1252 读），
 * 也可能套了两层，变成 `Ã¥Â¥Â¹Ã¦Å Â¬`；或者 `ËýÇáÇáºô³ö`（GBK 字节被当 Latin-1 读）。
 *
 * 成因在网关侧：它把响应体按某个单字节代码页解码，再以 UTF-8 发出来。
 * 客户端拿到的已经是「合法但错误」的字符，只能反向还原 —— 编回字节，再按正确的编码解码。
 *
 * 三条硬规矩，违反任何一条都宁可不修：
 *  1. 只动「整段都能用单字节表示」的文本。汉字、假名、emoji 混在里面说明是正常文本，不碰。
 *  2. 候选解码必须让文本变短（多字节还原成单字符），且丢字符不能太多。
 *  3. 最终结果必须真的含汉字。否则就算中间某层「看起来有进展」，也整体放弃 —— 宁可留着乱码，
 *     也不能把正常文本改成另一种乱码。
 *
 * cp1252 的 0x81 / 0x8D / 0x8F / 0x90 / 0x9D 五个位置没有定义。网关用 `errors=replace`
 * 解码时这几个字节会变成 U+FFFD —— 那一个字确实救不回来了，但它只该带走自己：
 * 之前的实现一遇到 U+FFFD 就把整段判死，结果一条 40 字的消息里丢了 2 个字，
 * 剩下 38 个字陪着一起烂在屏幕上。现在按 UTF-8 的规则把这个字整字丢掉、接着往下解，
 * 同一段里没坏的九成照常还原。
 */
object TextRepair {

    /** cp1252 里 0x80–0x9F 被映射到了别的区，反查表用于编回字节。 */
    private val CP1252_REVERSE: Map<Char, Int> = mapOf(
        '\u20AC' to 0x80, '\u201A' to 0x82, '\u0192' to 0x83, '\u201E' to 0x84,
        '\u2026' to 0x85, '\u2020' to 0x86, '\u2021' to 0x87, '\u02C6' to 0x88,
        '\u2030' to 0x89, '\u0160' to 0x8A, '\u2039' to 0x8B, '\u0152' to 0x8C,
        '\u017D' to 0x8E, '\u2018' to 0x91, '\u2019' to 0x92, '\u201C' to 0x93,
        '\u201D' to 0x94, '\u2022' to 0x95, '\u2013' to 0x96, '\u2014' to 0x97,
        '\u02DC' to 0x98, '\u2122' to 0x99, '\u0161' to 0x9A, '\u203A' to 0x9B,
        '\u0153' to 0x9C, '\u017E' to 0x9E, '\u0178' to 0x9F
    )

    private const val LOST = '\uFFFD'
    private const val LOST_STR = "\uFFFD"

    /** 网关可能套了两三层，按顺序剥。 */
    private const val MAX_LAYERS = 4

    /** 缺字节的位置最多容忍这个比例；再高说明不是在剥壳，是在瞎猜。 */
    private const val MAX_LOST_RATIO = 8

    /** 单个字符能否编回一个字节。 */
    private fun representable(c: Char): Boolean {
        if (c.code <= 0xFF) return c.code >= 0x20 || c == '\n' || c == '\t'
        return c == LOST || c in CP1252_REVERSE
    }

    /** 整段都由「单字节可表示」的字符构成，才有还原的可能。 */
    private fun allRepresentable(s: String): Boolean {
        for (c in s) if (!representable(c)) return false
        return true
    }

    fun looksBroken(s: String): Boolean {
        if (s.length < 3) return false
        if (!allRepresentable(s)) return false
        var high = 0
        for (c in s) if (c.code in 0x80..0xFF) high++
        return high >= 3
    }

    /**
     * 编回字节。U+FFFD 记成 -1：它代表「这个字节在上游就丢了」，
     * 不是问号，也不是 0x3F —— 早先按 0x3F 写，等于往一串合法 UTF-8 里
     * 硬塞一个 ASCII 字节，把它后面的整段都撞成非法序列，所以才一坏坏一片。
     */
    private fun toBytes(s: String): IntArray? {
        val out = IntArray(s.length)
        var n = 0
        for (c in s) {
            when {
                c.code <= 0xFF -> out[n++] = c.code
                CP1252_REVERSE.containsKey(c) -> out[n++] = CP1252_REVERSE.getValue(c)
                c == LOST -> out[n++] = -1
                else -> return null
            }
        }
        return if (n == out.size) out else out.copyOf(n)
    }

    /**
     * 按 UTF-8 规则解一遍，缺字节的字符整个丢掉。
     *
     * 丢掉而不是吐一个 `?`，是因为丢的位置本来就该少一个字：
     * `伸出一[只]白皙的手腕` 读得下去，`伸出一?白皙的手腕` 每段都插一个问号，
     * 反而像整条消息都坏了。
     */
    private fun decodeUtf8(bytes: IntArray): String {
        val sb = StringBuilder(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i]
            if (b < 0) { i++; continue }                       // 上游已丢的字节
            if (b < 0x80) { sb.append(b.toChar()); i++; continue }
            val need = when (b) {
                in 0xC2..0xDF -> 1
                in 0xE0..0xEF -> 2
                in 0xF0..0xF4 -> 3
                else -> -1
            }
            if (need < 0 || i + need >= bytes.size) {
                // 首字节本身不合法，或尾巴被截断：这个字废了，跳过首字节继续找下一个
                sb.append(LOST); i++; continue
            }
            var cp = b and (0xFF shr (need + 1))
            var missing = false
            var bad = false
            for (k in 1..need) {
                val cb = bytes[i + k]
                if (cb < 0) { missing = true; break }
                if (cb < 0x80 || cb > 0xBF) { bad = true; break }
                cp = (cp shl 6) or (cb and 0x3F)
            }
            if (missing) { i += need + 1; continue }            // 整字丢弃，不留痕
            if (bad) { sb.append(LOST); i++; continue }
            val min = when (need) { 1 -> 0x80; 2 -> 0x800; else -> 0x10000 }
            if (cp < min || cp in 0xD800..0xDFFF || cp > 0x10FFFF) {
                sb.append(LOST); i++; continue
            }
            sb.appendCodePoint(cp)
            i += need + 1
        }
        return sb.toString()
    }

    private fun cjkCount(s: String): Int =
        s.count { it.code in 0x3000..0x9FFF || it.code in 0xFF00..0xFFEF }

    private fun gbk(): Charset? = runCatching { Charset.forName("GBK") }.getOrNull()
    private fun gb18030(): Charset? = runCatching { Charset.forName("GB18030") }.getOrNull()

    /**
     * 剥一层。UTF-8 优先（绝大多数网关是这种），
     * 只有它解不出汉字时才退到 GBK —— GBK 解码器很宽松，乱试会把 UTF-8 乱码改成另一种乱码，
     * 所以给它加了「零丢字节 + 汉字过半」的硬门槛。
     */
    private fun stepOnce(s: String): String? {
        if (!looksBroken(s)) return null
        val bytes = toBytes(s) ?: return null

        val utf8 = decodeUtf8(bytes)
        if (utf8.length < s.length) {
            val lost = utf8.count { it == LOST }
            // 中间层解出来全是拉丁字母（汉字为 0）是正常的，两层 mojibake 就是这样；
            // 只要这一层确实变短、丢字比例可控，就交回去再剥一层。
            if (lost * MAX_LOST_RATIO <= utf8.length) return utf8
        }

        // GBK 那条路要求字节齐全：有一个洞就会解成问号，不如不试
        if (bytes.none { it < 0 }) {
            val raw = ByteArray(bytes.size) { bytes[it].toByte() }
            for (cs in listOfNotNull(gbk(), gb18030())) {
                val out = runCatching { String(raw, cs) }.getOrNull() ?: continue
                if (out.length >= s.length) continue
                if (out.any { it == LOST }) continue
                if (cjkCount(out) * 5 < out.length * 3) continue
                return out
            }
        }
        return null
    }

    fun fix(s: String): String {
        if (s.isEmpty()) return s
        if (s.any { it.isSurrogate() }) return s

        var cur = s
        var best = s
        var bestCjk = cjkCount(s)
        for (layer in 0 until MAX_LAYERS) {
            val next = stepOnce(cur) ?: break
            cur = next
            val c = cjkCount(cur)
            if (c > bestCjk) { best = cur; bestCjk = c }
            // 剥出中文且不再缺字，就是到底了；再剥会把正常汉字当成乱码
            if (c > 0 && cur.none { it == LOST }) break
        }
        if (bestCjk == 0) return s
        // 只掉几个字时直接抹掉：少一个字读得下去，一串 � 会让人以为整条都废了
        val lost = best.count { it == LOST }
        return if (lost > 0 && lost * MAX_LOST_RATIO <= best.length) {
            best.replace(LOST_STR, "")
        } else {
            best
        }
    }

    /**
     * 一段文本里可能只有一部分坏了（比如中文正文后面跟着一段乱码）。
     * 按「连续的单字节可表示字符」切段，逐段单独尝试，正常的部分原样保留。
     */
    fun fixRuns(s: String): String {
        if (s.isEmpty()) return s
        val maybe = s.any { it.code in 0x80..0xFF || (it.code > 0xFF && it in CP1252_REVERSE) }
        if (!maybe) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (!representable(s[i])) {
                sb.append(s[i]); i++; continue
            }
            var j = i
            while (j < s.length && representable(s[j])) j++
            val run = s.substring(i, j)
            // 门槛 3：`å¥¹` 这种三字符正好是一个汉字，再短就没有还原价值
            sb.append(if (run.length >= 3) fix(run) else run)
            i = j
        }
        return sb.toString()
    }

    /** 一段文本里可能只坏了一部分（比如中英混排），按行逐段尝试。 */
    fun fixLines(s: String): String {
        if (!s.contains('\n')) return fixRuns(s)
        return s.split('\n').joinToString("\n") { fixRuns(it) }
    }
}
