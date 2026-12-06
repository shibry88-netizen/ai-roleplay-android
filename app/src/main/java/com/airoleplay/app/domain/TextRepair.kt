package com.airoleplay.app.domain

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * 修复「多字节字节流被当作单字节代码页解码」造成的乱码。
 *
 * 现象：`她抬了下眼` 变成 `å¥¹æŠ¬äº†ä¸‹çœ¼`（UTF-8 字节被当 cp1252 读），
 * 或者变成 `ËýÇáÇáºô³ö`（GBK 字节被当 Latin-1 读）。
 *
 * 成因多半在网关侧：它把响应体按某个单字节代码页解码，再以 UTF-8 发出来。
 * 客户端拿到的已经是「合法但错误」的字符，只能反向还原 —— 编回字节，再按正确的编码解码。
 *
 * 三条硬规矩，违反任何一条都宁可不修：
 *  1. 只动「整段都能用单字节表示」的文本。汉字、假名、emoji 混在里面说明是正常文本，不碰。
 *  2. 候选解码必须让文本变短（多字节还原成单字符），且丢字节不能太多。
 *  3. 最终结果必须真的含汉字。否则就算中间某层「看起来有进展」，也整体放弃 —— 宁可留着乱码，
 *     也不能把正常文本改成另一种乱码。
 *
 * 注意 cp1252 的 0x81 / 0x8D / 0x8F / 0x90 / 0x9D 五个位置是未定义的，
 * 网关若用 `errors=replace` 解码，这几个字节会变成 U+FFFD —— 那部分信息确实丢了，
 * 还原时只能保留一个占位符，其余字符照常恢复。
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

    /** 网关可能套了两三层，按顺序剥。 */
    private const val MAX_LAYERS = 3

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

    private fun toBytes(s: String): ByteArray? {
        val out = ByteArrayOutputStream(s.length + 4)
        for (c in s) {
            when {
                c.code <= 0xFF -> out.write(c.code)
                CP1252_REVERSE.containsKey(c) -> out.write(CP1252_REVERSE.getValue(c))
                c == LOST -> out.write(0x3F) // 已丢失的字节，占位，避免错拼成别的字
                else -> return null
            }
        }
        return out.toByteArray()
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

        runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()?.let { out ->
            if (out.length < s.length && out.count { it == LOST } <= s.length / 3) return out
        }

        for (cs in listOfNotNull(gbk(), gb18030())) {
            val out = runCatching { String(bytes, cs) }.getOrNull() ?: continue
            if (out.length >= s.length) continue
            if (out.any { it == LOST }) continue
            if (cjkCount(out) * 5 < out.length * 3) continue
            return out
        }
        return null
    }

    fun fix(s: String): String {
        if (s.isEmpty()) return s
        if (s.any { it.isSurrogate() }) return s

        var cur = s
        var fixed: String? = null
        for (layer in 0 until MAX_LAYERS) {
            val next = stepOnce(cur) ?: break
            cur = next
            if (cjkCount(cur) > 0) {
                fixed = cur
                break
            }
        }
        // 剥完仍然没有汉字，说明判断错了，原样还回去
        return fixed ?: s
    }

    /**
     * 一段文本里可能只有一部分坏了（比如中文正文后面跟着一段乱码）。
     * 按「连续的单字节可表示字符」切段，逐段单独尝试，正常的部分原样保留。
     */
    fun fixRuns(s: String): String {
        if (s.isEmpty()) return s
        if (!s.any { it.code in 0x80..0xFF || it.code > 0xFF && it in CP1252_REVERSE }) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (!representable(s[i])) {
                sb.append(s[i]); i++; continue
            }
            var j = i
            while (j < s.length && representable(s[j])) j++
            val run = s.substring(i, j)
            sb.append(if (run.length >= 4) fix(run) else run)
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
