package com.airoleplay.app.domain

import java.io.ByteArrayOutputStream

/**
 * 修复「UTF-8 字节被当作 Windows-1252 解码」造成的乱码。
 *
 * 现象：`她抬了下眼` 变成 `å¥¹æŠ¬äº†ä¸‹çœ¼`。
 * 成因多半在网关侧（把响应体按系统默认代码页解码后再以 UTF-8 发出），
 * 客户端收到的就已经是这串「合法但错误」的字符，只能反向还原：
 * 编回字节，再按 UTF-8 解码。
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

    /** 整段都由「单字节可表示」的字符构成，才有还原的可能。 */
    private fun allRepresentable(s: String): Boolean {
        for (c in s) {
            if (c.code <= 0xFF) {
                if (c.code < 0x20 && c != '\n' && c != '\t') return false
            } else if (c != LOST && c !in CP1252_REVERSE) {
                // 汉字、假名、emoji、全角标点 —— 说明正常文本混在里面，不动
                return false
            }
        }
        return true
    }

    fun looksBroken(s: String): Boolean {
        if (s.length < 3) return false
        var high = 0
        for (c in s) {
            if (c.code <= 0xFF) {
                if (c.code < 0x20 && c != '\n' && c != '\t') return false
                if (c.code >= 0x80) high++
            } else if (c != LOST && c !in CP1252_REVERSE) {
                return false
            }
        }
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

    fun fix(s: String): String {
        if (s.isEmpty()) return s
        if (s.any { it.isSurrogate() }) return s
        if (!allRepresentable(s)) return s
        if (!looksBroken(s)) return s

        val bytes = toBytes(s) ?: return s
        val out = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return s
        if (out.length >= s.length) return s

        val cjk = out.count { it.code in 0x3000..0x9FFF || it.code in 0xFF00..0xFFEF }
        if (cjk == 0) return s
        // 丢字节太多说明判断错了，保持原样
        val lost = out.count { it == LOST }
        if (lost > s.length / 3) return s
        return out
    }

    /** 一段文本里可能只坏了一部分（比如中英混排），按行逐段尝试。 */
    fun fixLines(s: String): String {
        if (!s.contains('\n')) return fix(s)
        return s.split('\n').joinToString("\n") { fix(it) }
    }
}
