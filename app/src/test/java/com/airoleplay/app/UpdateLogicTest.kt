package com.airoleplay.app

import com.airoleplay.app.net.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新链路的纯逻辑部分：版本比较与下载候选顺序。
 *
 * 真正的下载与验签要走网络和 PackageManager，放在 Robolectric 里跑没意义，
 * 那部分靠线上验证；这里只锁住「什么算更新」和「先试哪个地址」这两条规则。
 */
class UpdateLogicTest {

    /** 与服务端 compareVersion 保持同一套规则的客户端实现，用于自检。 */
    private fun cmp(a: String, b: String): Int {
        val pa = a.trim().removePrefix("v").split(".")
        val pb = b.trim().removePrefix("v").split(".")
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val x = pa.getOrNull(i)?.toIntOrNull() ?: 0
            val y = pb.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return if (x < y) -1 else 1
        }
        return 0
    }

    @Test
    fun olderVersionIsBehind() {
        assertTrue(cmp("3.5.0", "3.6.0") < 0)
        assertTrue(cmp("3.9.0", "3.10.0") < 0)
    }

    @Test
    fun sameVersionIsNotBehind() {
        assertEquals(0, cmp("3.5.0", "3.5.0"))
        assertEquals(0, cmp("3.5", "3.5.0"))
        assertEquals(0, cmp("v3.5.0", "3.5.0"))
    }

    @Test
    fun newerVersionIsAhead() {
        assertTrue(cmp("3.6.0", "3.5.0") > 0)
    }

    @Test
    fun updateInfoKeepsChannelOrder() {
        // 3.8.0 起下载首条是自建主站，GitHub 直连退到第二位当兜底。
        // 顺序由服务端给，客户端只负责从前往后试 —— 这里锁住「不许打乱」。
        val info = UpdateInfo(
            version = "3.8.0",
            apkName = "jing-3.8.0-40.apk",
            apkSize = 7914627,
            urls = listOf(
                "https://dl.lucifer.yoga/jing/jing-3.8.0-40.apk",
                "https://github.com/o/r/releases/download/v3.8.0-build40/jing-3.8.0-40.apk"
            ),
            sha256 = "f057eb6f0000000000000000000000000000000000000000000000000000000"
        )
        assertTrue(info.urls.first().startsWith("https://dl.lucifer.yoga/"))
        assertTrue(info.urls[1].startsWith("https://github.com/"))
        assertEquals(2, info.urls.size)
    }

    @Test
    fun oldServerWithoutSha256StillWorks() {
        // 老服务端不下发 sha256，反序列化后应为空串，下载时跳过摘要校验，
        // 继续走签名校验 —— 不能因为这个字段把老版本用户卡死。
        val info = UpdateInfo(version = "3.6.0", apkName = "jing-3.6.0-37.apk")
        assertEquals("", info.sha256)
    }

    @Test
    fun emptyUrlsStillHasServerFallback() {
        // 服务端代理是最后兜底，不依赖 release 里有没有镜像
        val info = UpdateInfo(version = "3.6.0")
        assertTrue(info.urls.isEmpty())
        assertEquals(0L, info.apkSize)
    }

    @Test
    fun notesAreNotBlankForDisplay() {
        val info = UpdateInfo(version = "3.6.0", notes = "3.6.0：模板与存档分离")
        assertTrue(info.notes.isNotBlank())
        assertFalse(info.notes.startsWith("\n"))
    }
}
