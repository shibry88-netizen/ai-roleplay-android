package com.airoleplay.app.domain

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 前置文档的导入。
 *
 * 用户从系统文件选择器挑一个 txt/md，我们不知道它是 UTF-8 还是 GBK——
 * 国内很多编辑器和 Windows 记事本默认存 GBK，直接按 UTF-8 读会整篇乱码，
 * 而这段文本会被拼到所有 prompt 最前面，乱码的破坏力比正文乱码更大。
 *
 * 所以按 BOM → UTF-8 严格解码 → GB18030 → 兜底的顺序试，只认「没有替换字符」的结果。
 */
object PreDoc {

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // BOM 优先，它能一锤定音
        if (bytes.size >= 3 && u(bytes[0]) == 0xEF && u(bytes[1]) == 0xBB && u(bytes[2]) == 0xBF) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && u(bytes[0]) == 0xFF && u(bytes[1]) == 0xFE) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && u(bytes[0]) == 0xFE && u(bytes[1]) == 0xFF) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        strictUtf8(bytes)?.let { return it }

        val gb = runCatching { String(bytes, Charset.forName("GB18030")) }.getOrNull()
        if (gb != null && gb.none { it == '\uFFFD' }) return gb

        // 两条都不干净：说明它多半不是文本文件。原样交给上层，由上层判空。
        return gb ?: String(bytes, Charsets.ISO_8859_1)
    }

    private fun strictUtf8(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    /**
     * 清掉 BOM 残留、NUL、其他控制字符，统一换行。
     * 制表符保留——它可能是文档里的层级结构。
     */
    fun sanitize(text: String): String {
        // 先把 CRLF 整体换成 LF，再单独处理孤立的 \r；
        // 反过来做会让每个 Windows 换行变成两个空行
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            when {
                ch == '\u0000' -> Unit
                ch == '\n' || ch == '\t' -> sb.append(ch)
                ch.code < 0x20 -> Unit
                ch == '\uFEFF' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    /** 是不是像文本。二进制的控制字符比例很高，用它挡掉「选错了文件」。 */
    fun looksBinary(text: String): Boolean {
        if (text.isEmpty()) return false
        val bad = text.count { it.code < 0x09 || (it.code in 0x0E..0x1F) }
        return bad.toFloat() / text.length > 0.05f
    }

    /** 导入入口：解码 → 清洗 → 截断。返回空串表示这个文件不能用。 */
    fun import(bytes: ByteArray, maxChars: Int): String {
        val decoded = decode(bytes)
        if (looksBinary(decoded)) return ""
        return sanitize(decoded).take(maxChars.coerceAtLeast(0))
    }

    private fun u(b: Byte): Int = b.toInt() and 0xFF
}
