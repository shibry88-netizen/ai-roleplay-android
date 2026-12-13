package com.airoleplay.app

import com.airoleplay.app.net.SLOW_PROBE_MAX_BYTES
import com.airoleplay.app.net.hopelesslySlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 慢源熔断的判定。
 *
 * 这套判定的作用是「遇到龟速通道尽快换源」，但不能误伤正常连接：
 * 刚连上的几百毫秒速度本来就低，网速中途抖一下也不该把已经下了一半的包掐掉。
 */
class UpdateSpeedTest {

    @Test
    fun probeWindowIsNotSlow() {
        // 才过了 3.9 秒，哪怕只下了 10KB 也再等等——刚建连还在慢启动
        assertFalse(hopelesslySlow(done = 10_000, elapsedMs = 3_999))
    }

    @Test
    fun clearlySlowHopIsDropped() {
        // 6 秒只下了 100KB，约 16KB/s，这种通道等下去就是半小时
        assertTrue(hopelesslySlow(done = 100_000, elapsedMs = 6_000))
    }

    @Test
    fun enoughBytesIsNeverSlow() {
        // 已经下了 1.5MB，说明通道是通的，后面慢了也让它下完
        assertFalse(hopelesslySlow(done = SLOW_PROBE_MAX_BYTES, elapsedMs = 20_000))
    }

    @Test
    fun healthySpeedIsNotSlow() {
        // 4 秒 1MB，约 250KB/s，高于阈值
        assertFalse(hopelesslySlow(done = 1_000_000, elapsedMs = 4_000))
    }
}
