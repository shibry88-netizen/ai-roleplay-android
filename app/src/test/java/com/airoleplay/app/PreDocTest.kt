package com.airoleplay.app

import com.airoleplay.app.domain.PreDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * 前置文档导入。
 *
 * 这段文本会被拼到所有 prompt 最前面，一旦乱码，破坏力比正文乱码大得多。
 * 国内很多编辑器默认存 GBK，所以不能假设用户给的是 UTF-8。
 */
class PreDocTest {

    @Test
    fun plainUtf8IsDecoded() {
        val src = "你是一名小说助手。"

        assertEquals(src, PreDoc.decode(src.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun utf8BomIsDropped() {
        val body = "角色说话要短。".toByteArray(Charsets.UTF_8)
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body

        val out = PreDoc.decode(bytes)

        assertEquals("角色说话要短。", out)
        assertFalse(out.startsWith("\uFEFF"))
    }

    @Test
    fun gbkIsDecodedInsteadOfBecomingGarbage() {
        val src = "这是一份中文设定文档。"
        val bytes = src.toByteArray(Charset.forName("GB18030"))

        assertEquals(src, PreDoc.decode(bytes))
    }

    @Test
    fun utf16LittleEndianWithBomIsDecoded() {
        val body = "设定".toByteArray(Charsets.UTF_16LE)
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + body

        assertEquals("设定", PreDoc.decode(bytes))
    }

    @Test
    fun emptyInputGivesEmptyString() {
        assertEquals("", PreDoc.decode(ByteArray(0)))
    }

    @Test
    fun sanitizeDropsControlCharsAndNormalizesNewlines() {
        val src = "第一行\r\n第\u0000二行\r第三行\u0001"

        val out = PreDoc.sanitize(src)

        assertEquals("第一行\n第二行\n第三行", out)
    }

    @Test
    fun sanitizeKeepsTabs() {
        assertTrue(PreDoc.sanitize("标题\n\t缩进内容").contains("\t"))
    }

    @Test
    fun binaryContentIsRejected() {
        // 选错文件（比如一张图）时不能把二进制当文本塞进 prompt
        val bytes = ByteArray(64) { (it % 8).toByte() }

        assertTrue(PreDoc.import(bytes, 30000).isBlank())
    }

    @Test
    fun importTruncatesToLimit() {
        val src = "字".repeat(500)

        val out = PreDoc.import(src.toByteArray(Charsets.UTF_8), 100)

        assertEquals(100, out.length)
    }

    @Test
    fun utf8ChineseIsNotMisreadAsGbk() {
        // 反过来也成立：合法 UTF-8 必须先按 UTF-8 解，否则中文会变乱码
        val src = "她从来不吃香菜"

        assertEquals(src, PreDoc.decode(src.toByteArray(Charsets.UTF_8)))
    }
}
