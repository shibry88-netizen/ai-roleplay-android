package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.airoleplay.app.data.AppData
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.Defaults
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.data.Store
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 旧版本存下来的乱码，应该在下次启动时被就地清洗。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StoreMigrationTest {

    private fun mojibake(s: String): String =
        String(s.toByteArray(Charsets.UTF_8), charset("windows-1252"))

    @Test
    fun repairsLegacyMojibakeOnLoad() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(app.filesDir, "jing_v3.json")
        file.delete()

        val broken = mojibake("她抬了下眼，什么都没说。")
        val base = Defaults.freshData()
        val dirty = base.copy(
            chats = listOf(
                ChatSession(
                    id = "c_dirty",
                    ownerId = "c_livia",
                    ownerName = "莉薇娅",
                    title = "旧对话",
                    messages = listOf(
                        ChatMessage(id = "m1", role = "user", text = "我走了", ts = 1),
                        ChatMessage(
                            id = "m2", role = "ai", text = broken, ts = 2,
                            card = StateCard(
                                m = 45, d = 20, de = 10, shame = 48,
                                dm = -5, reason = broken,
                                scene = broken, thought = broken
                            )
                        )
                    )
                )
            )
        )
        file.writeText(Json.encodeToString(AppData.serializer(), dirty))

        val store = Store(app)
        val msg = store.data.value.chats.first().messages[1]
        assertEquals("她抬了下眼，什么都没说。", msg.text)
        assertEquals("她抬了下眼，什么都没说。", msg.card!!.reason)
        assertTrue("落盘后文件里也应是正常中文", file.readText().contains("她抬了下眼"))
        assertTrue("盘上不该再有拉丁乱码", !file.readText().contains("å¥¹"))
    }
}
