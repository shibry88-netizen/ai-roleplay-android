package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Backup
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 全量导出 / 导入。
 *
 * 验收口径只有一条：导出 → 清空 → 导入，这台手机上的东西要完全回来。
 * 用户不敢在软件里投入长期剧情，最大的原因就是「带不走」。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BackupTest {

    private lateinit var app: Application
    private lateinit var store: Store

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        store = Store(app)
        store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    /** 造一份「玩过一阵」的数据：存档、对话、记忆（含钉住）、设置、前置文档。 */
    private fun seed(): String {
        val chatId = store.data.value.chats.firstOrNull()?.id ?: run {
            val c = store.data.value.characters.first()
            val saveId = "sv_test"
            store.upsertSave(
                com.airoleplay.app.data.SaveSlot(
                    id = saveId,
                    ownerId = c.id,
                    title = "存档 1",
                    summary = "她答应过陪我去看海。",
                    summarizedCount = 3
                )
            )
            store.upsertChat(
                com.airoleplay.app.data.ChatSession(
                    id = "ch_test", ownerId = c.id, ownerName = c.name, title = "第 1 段对话", saveId = saveId,
                    messages = listOf(
                        ChatMessage(id = "m1", role = "user", text = "你的眼睛是什么颜色", ts = 1),
                        ChatMessage(id = "m2", role = "ai", text = "是蓝色的。", ts = 2, edited = true),
                        ChatMessage(id = "m3", role = "ai", text = "", image = "/data/user/0/nope.jpg", ts = 3)
                    )
                )
            )
            store.addMemory(MemoryNode(id = "n1", ownerId = c.id, chatId = "ch_test", saveId = saveId, text = "她答应过陪我去看海", ts = 1, pinned = true))
            store.addMemory(MemoryNode(id = "n2", ownerId = c.id, chatId = "ch_test", saveId = saveId, text = "今天一起吃了饭", ts = 2))
            "ch_test"
        }
        store.saveConfig(store.config.value.copy(key = "sk-chat", model = "gpt-4o"))
        store.saveImageConfig(store.imageConfig.value.copy(key = "sk-image"))
        store.saveSummaryConfig(store.summaryConfig.value.copy(key = "sk-summary"))
        store.saveProfile(store.profile.value.copy(name = "阿澈"))
        store.savePreDoc("设定.txt", "她不会主动说「我爱你」。")
        return chatId
    }

    @Test
    fun roundTripRestoresEverything() {
        seed()
        val text = store.exportBackup(withSecrets = false)

        // 清空：换手机 / 清数据之后的样子
        val fresh = Store(app)
        fresh.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
        assertTrue(fresh.data.value.memories.isEmpty())

        val report = fresh.importBackup(text, keepSecrets = false).getOrThrow()

        assertEquals(1, report.chats)
        assertEquals(2, report.memories)
        assertEquals(1, report.pinned)
        val chat = fresh.data.value.chats.first { it.id == "ch_test" }
        assertEquals(3, chat.messages.size)
        assertTrue("改过的标记要带回来", chat.messages.first { it.id == "m2" }.edited)
        assertEquals("她答应过陪我去看海。", fresh.data.value.saves.first { it.id == "sv_test" }.summary)
        assertTrue(fresh.data.value.memories.first { it.id == "n1" }.pinned)
        assertEquals("阿澈", fresh.profile.value.name)
        assertEquals("她不会主动说「我爱你」。", fresh.preDocText())
        assertEquals("gpt-4o", fresh.config.value.model)
    }

    @Test
    fun secretsAreScrubbedByDefault() {
        seed()

        val text = store.exportBackup(withSecrets = false)
        val parsed = Backup.parse(text)!!

        assertFalse(parsed.withSecrets)
        assertEquals("", parsed.config.key)
        assertEquals("", parsed.imageConfig.key)
        assertEquals("", parsed.summaryConfig.key)
        assertFalse("备份文本里不该出现密钥", text.contains("sk-chat"))
    }

    @Test
    fun secretsComeAlongWhenExplicitlyAsked() {
        seed()

        val parsed = Backup.parse(store.exportBackup(withSecrets = true))!!

        assertTrue(parsed.withSecrets)
        assertEquals("sk-chat", parsed.config.key)
        assertEquals("sk-image", parsed.imageConfig.key)
        assertEquals("sk-summary", parsed.summaryConfig.key)
    }

    @Test
    fun importKeepsLocalSecretsWhenBackupHasNone() {
        seed()
        val text = store.exportBackup(withSecrets = false)

        val fresh = Store(app)
        fresh.saveConfig(fresh.config.value.copy(key = "sk-local"))
        fresh.importBackup(text, keepSecrets = true).getOrThrow()

        assertEquals("备份没带密钥时沿用本机的", "sk-local", fresh.config.value.key)
    }

    @Test
    fun imageMessagesAreDowngradedNotLeftBlank() {
        seed()

        val parsed = Backup.parse(store.exportBackup(withSecrets = false))!!
        val msg = parsed.data.chats.first { it.id == "ch_test" }.messages.first { it.id == "m3" }

        assertNull("画面文件带不走，路径留着只会变成空白框", msg.image)
        assertTrue("要留下一句说明", msg.text.isNotBlank())
    }

    @Test
    fun foreignFilesAreRejected() {
        val r = store.importBackup("{\"hello\":\"world\"}", keepSecrets = true)

        assertTrue(r.isFailure)
        assertEquals("这不是「境」的备份文件", r.exceptionOrNull()?.message)
    }

    @Test
    fun garbageDoesNotWipeLocalData() {
        seed()
        val before = store.data.value.memories.size

        val r = store.importBackup("not json at all", keepSecrets = true)

        assertTrue(r.isFailure)
        assertEquals("解析失败不能把本机数据清掉", before, store.data.value.memories.size)
    }

    @Test
    fun reportDescribesWhatCameBack() {
        seed()

        val report = store.importBackup(store.exportBackup(withSecrets = false), keepSecrets = true).getOrThrow()

        assertNotNull(report.describe())
        assertTrue(report.describe().contains("钉住"))
    }
}
