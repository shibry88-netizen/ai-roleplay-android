package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.AppData
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.CharacterDedupe
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.SaveSlot
import com.airoleplay.app.data.Store
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * 模板重复取用留下的同名同设定副本要合并；合并必须把所有引用一起改写，
 * 不能留下指向已删副本的群聊成员、存档、状态值、消息说话人或记忆归属。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class CharacterDedupeTest {

    private fun character(
        id: String,
        name: String,
        persona: String = "嘴硬心软，越在意越装作不在意。",
        tplId: Long = 7L,
        builtIn: Boolean = false,
        state: CharState = CharState()
    ) = Character(
        id = id,
        name = name,
        tagline = "例子",
        desc = "她总在放学后等我回家。",
        persona = persona,
        scenario = "周五傍晚，家里没人。",
        greeting = "「哥，你又在写代码？」",
        example = "你：今天怎么这么晚？",
        appearance = "栗色短发，齐刘海",
        appearanceTags = "1girl, short hair",
        quickReplies = listOf("先喝口奶茶"),
        tplId = tplId,
        builtIn = builtIn,
        state = state,
        createdAt = 100L
    )

    @Test
    fun mergesDuplicatesAndRewritesEveryReference() {
        val a = character("c1", "沈慕清")
        val b = a.copy(id = "c2")
        // 同名但改过人设：用户有意保留的另一个版本，不能合并
        val sameNameDifferent = character("c3", "沈慕清", persona = "完全不同的人设")
        val d = character("c4", "苏蔓")
        val e = d.copy(id = "c5")
        // 内置角色不参与合并
        val builtIn = a.copy(id = "c_livia", name = "莉薇娅", builtIn = true)
        val importedSameAsBuiltIn = builtIn.copy(id = "c6", builtIn = false)

        val snapshotA = a.copy(id = "c2", state = CharState(m = 70, scene = "医院走廊"))
        val snapshotB = d.copy(id = "c5", state = CharState(m = 30))
        val progressed = CharState(m = 70, d = 35)
        val data = AppData(
            characters = listOf(a, b, sameNameDifferent, d, e, builtIn, importedSameAsBuiltIn),
            groups = listOf(GroupChat(id = "g1", name = "值班室", memberIds = listOf("c2", "c5", "c1"))),
            saves = listOf(
                SaveSlot(
                    id = "sv1",
                    ownerId = "c2",
                    characters = listOf(snapshotA, snapshotB),
                    memberStates = mapOf("c2" to progressed, "c5" to CharState(m = 30)),
                    group = GroupChat(id = "g_snap", name = "快照", memberIds = listOf("c5", "c1"))
                )
            ),
            chats = listOf(
                ChatSession(
                    id = "ch1",
                    ownerId = "c2",
                    ownerName = "沈慕清",
                    title = "第 1 段对话",
                    messages = listOf(
                        ChatMessage(id = "m1", role = "user", text = "你好"),
                        ChatMessage(id = "m2", role = "ai", text = "嗯。", speakerId = "c5")
                    )
                )
            ),
            memories = listOf(MemoryNode(id = "mem1", ownerId = "c2", chatId = "ch1", text = "答应周末看海"))
        )

        val merged = CharacterDedupe.dedupe(data)

        // 重复副本 c2 / c5 被移除，保留最先出现的 c1 / c4；不同人设、内置角色及其同名导入副本保留
        assertEquals(
            listOf("c1", "c3", "c4", "c_livia", "c6"),
            merged.characters.map { it.id }
        )

        // 群聊成员改写并去重
        assertEquals(listOf("c1", "c4"), merged.groups[0].memberIds)

        // 存档归属、快照、双人状态表、存档内群聊快照全部改写
        val save = merged.saves[0]
        assertEquals("c1", save.ownerId)
        assertEquals(listOf("c1", "c4"), save.characters.map { it.id })
        assertEquals("医院走廊", save.characters[0].state.scene)
        assertEquals(setOf("c1", "c4"), save.memberStates.keys)
        assertEquals(70, save.memberStates["c1"]?.m ?: -1)
        assertEquals(listOf("c4", "c1"), save.group?.memberIds)

        // 对话归属与消息说话人改写
        assertEquals("c1", merged.chats[0].ownerId)
        assertEquals("c5", data.chats[0].messages[1].speakerId)
        assertEquals("c4", merged.chats[0].messages[1].speakerId)
        // 记忆归属改写
        assertEquals("c1", merged.memories[0].ownerId)

        // 再跑一次是幂等的
        val again = CharacterDedupe.dedupe(merged)
        assertSame(merged, again)
    }

    @Test
    fun keepsDistinctCharactersUntouched() {
        val data = AppData(
            characters = listOf(
                character("c2", "苏蔓", tplId = 7),
                character("c5", "苏蔓", tplId = 8), // 来自另一个模板
                character("c9", "")
            )
        )
        // 同模板同内容的只有一份时原样返回
        val same = CharacterDedupe.dedupe(data.copy(
            characters = listOf(character("c2", "苏蔓", tplId = 7))
        ))
        assertSame(same, CharacterDedupe.dedupe(same))

        // 同模板 id 但设定内容完全一致的重复才合并；tplId 不同的苏蔓内容一致，也属于重复
        val merged = CharacterDedupe.dedupe(data)
        assertEquals(listOf("c2", "c9"), merged.characters.map { it.id })
    }

    @Test
    fun storeLoadsAndMergesLegacyDuplicatesOnDisk() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(app.filesDir, "jing_v3.json")
        val a = character("c1", "江屿")
        val b = a.copy(id = "c2")
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        file.writeText(
            json.encodeToString(
                AppData.serializer(),
                AppData(
                    characters = listOf(a, b),
                    groups = listOf(GroupChat(id = "g1", name = "检查室", memberIds = listOf("c1", "c2")))
                )
            )
        )
        try {
            val store = Store(app)
            val data = store.data.value
            assertEquals(listOf("c1"), data.characters.map { it.id })
            assertEquals(listOf("c1"), data.groups[0].memberIds)
            assertEquals("江屿", data.characters.single().name)
        } finally {
            file.delete()
        }
    }
}
