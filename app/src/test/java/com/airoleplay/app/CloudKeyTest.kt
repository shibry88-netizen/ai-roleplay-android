package com.airoleplay.app

import com.airoleplay.app.data.CloudSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云同步 key 的本地规整。
 *
 * 服务端只认 `^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$`，不合法就整次同步 400，
 * 报的还是「key 不合法」——从文案根本看不出是哪个对象、哪个字符。
 * 所以这里必须把所有非 ASCII 都压掉。
 */
class CloudKeyTest {

    @Test
    fun plainIdKeepsSameKey() {
        // 已有对象的 key 必须一字不变：变了就等于「云端是旧的、本地全是新的」，
        // 会白传一遍，旧对象还会变成没人管的孤儿
        assertEquals("c_livia", CloudSync.safeId("c_livia"))
        assertEquals("9f3a1b2c4d5e", CloudSync.safeId("9f3a1b2c4d5e"))
        assertEquals("w_night.city-2", CloudSync.safeId("w_night.city-2"))
    }

    @Test
    fun chineseIdBecomesAscii() {
        val out = CloudSync.safeId("对话_1")
        assertTrue("还留着非 ASCII：$out", out.all { it.code < 128 })
        assertFalse(out.contains("对话"))
        // 「对话」两个字各换一个下划线，原来的 `_` 保留，所以是三个
        assertEquals("x___1", out)
    }

    @Test
    fun fullWidthAndSpaceAreReplaced() {
        // 全角字母、假名、空格：isLetterOrDigit() 都返回 true，正是老实现漏掉的那批
        assertEquals("a__c", CloudSync.safeId("aｂ　c"))
        assertEquals("x___", CloudSync.safeId("あア漢"))
    }

    @Test
    fun leadingBadCharGetsPrefix() {
        // 首字符必须是字母或数字，否则服务端连长度都不看就拒
        assertEquals("x__1", CloudSync.safeId("__1"))
        assertEquals("x-a", CloudSync.safeId("-a"))
    }

    @Test
    fun longIdIsTrimmedTo72() {
        val out = CloudSync.safeId("9" + "a".repeat(200))
        assertEquals(72, out.length)
        assertTrue(out.all { it.code < 128 })
    }

    @Test
    fun everyKeyTheManifestCanProducePassesTheServerRule() {
        // 与 storage.go 的 keyRe 同一条规则，逐条对账
        val serverRe = Regex("""^[A-Za-z0-9][A-Za-z0-9._\-]{0,127}$""")
        val ids = listOf(
            "c_livia", "9f3a1b2c4d5e", "对话_1", "__x", "", "あア漢", "a b", "x".repeat(300),
            "存档·第三章", "a/b\\c", "a+b", "a&b", "100%"
        )
        for (id in ids) {
            for (prefix in listOf("c_", "a_", "s_", "w_", "g_", "t_", "n_")) {
                val key = prefix + CloudSync.safeId(id)
                assertTrue("id=$id prefix=$prefix → $key 服务端会拒", serverRe.matches(key))
                assertTrue("超长：$key", key.length <= 128)
            }
        }
    }
}
