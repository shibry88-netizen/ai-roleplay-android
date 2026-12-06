package com.airoleplay.app

import com.airoleplay.app.data.AppData
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.Defaults
import com.airoleplay.app.data.GroupChat
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.Migration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旧数据（模板与进度混在一起）拆成「模板 + 存档」的迁移。
 *
 * 这里全部走纯数据，不起 Robolectric —— 迁移是纯函数，出错应该在这里就被拦住。
 */
class MigrationTest {

    private fun played(m: Int = 80, scene: String = "超市调料区", thought: String = "他怎么能说得这么自然") =
        CharState(m = m, d = 90, de = 70, shame = 100, scene = scene, thought = thought)

    private fun chat(id: String, ownerId: String, saveId: String? = null) = ChatSession(
        id = id, ownerId = ownerId, ownerName = ownerId, title = "第 1 段对话",
        messages = listOf(ChatMessage(id = "m_$id", role = "user", text = "你好", ts = 1L)),
        createdAt = 10L, updatedAt = 20L, saveId = saveId
    )

    private fun old(
        chars: List<Character> = emptyList(),
        groups: List<GroupChat> = emptyList(),
        chats: List<ChatSession> = emptyList(),
        memories: List<MemoryNode> = emptyList()
    ) = AppData(version = 1, characters = chars, worlds = Defaults.worlds, groups = groups, chats = chats, memories = memories)

    // ---------- 判定「玩过没有」 ----------

    @Test
    fun playedCharacterGetsSaveAndTemplateIsWashed() {
        val c = Character(id = "c_x", name = "九条雪乃", state = played())
        val d = Migration.toV2(old(chars = listOf(c), chats = listOf(chat("t1", "c_x"))))

        assertEquals(2, d.version)
        assertEquals(1, d.saves.size)
        val save = d.saves.first()
        assertEquals("c_x", save.ownerId)
        // 进度搬进存档
        assertEquals(80, save.state.m)
        assertEquals("超市调料区", save.state.scene)
        assertEquals("他怎么能说得这么自然", save.state.thought)
        // 设定快照带上
        assertEquals("九条雪乃", save.primary!!.name)
        // 模板洗回初始值
        val tpl = d.characters.first()
        assertEquals(CharState(), tpl.state)
        // 对话挂到存档上
        assertEquals(save.id, d.chats.first().saveId)
    }

    @Test
    fun untouchedCharacterKeepsItsInitialStateAndGetsNoSave() {
        // 玩家在编辑页设过初始状态，但一次都没玩
        val c = Character(id = "c_x", name = "新角色", state = CharState(m = 70, d = 30, de = 10, shame = 40))
        val d = Migration.toV2(old(chars = listOf(c)))

        assertTrue("没玩过不该建存档", d.saves.isEmpty())
        assertEquals(70, d.characters.first().state.m)
    }

    @Test
    fun playedByChatOnlyStillMigrates() {
        // 聊过但状态没被模型改动过（scene/thought 都空），靠对话记录判定
        val c = Character(id = "c_x", name = "她")
        val d = Migration.toV2(old(chars = listOf(c), chats = listOf(chat("t1", "c_x"))))

        assertEquals(1, d.saves.size)
        assertEquals(d.saves.first().id, d.chats.first().saveId)
    }

    @Test
    fun playedOnlyBySceneStillMigrates() {
        // 对话被删了，但 scene/thought 还留在 state 里 —— 只有对话才会写这两个字段
        val c = Character(id = "c_x", name = "她", state = played())
        val d = Migration.toV2(old(chars = listOf(c)))

        assertEquals(1, d.saves.size)
        assertEquals(80, d.saves.first().state.m)
        assertEquals(CharState(), d.characters.first().state)
    }

    @Test
    fun numbersAloneDoNotCountAsPlayed() {
        // 编辑页允许把初始状态调成 m=80。数值偏离分不清是玩家设的还是玩出来的，
        // 误判会凭空建存档并洗掉玩家设的初始值 —— 所以宁可不搬。
        val c = Character(id = "c_x", name = "她", state = CharState(m = 80, d = 90, de = 70, shame = 100))
        val d = Migration.toV2(old(chars = listOf(c)))

        assertTrue("仅数值偏离不该建存档", d.saves.isEmpty())
        assertEquals(80, d.characters.first().state.m)
        assertEquals(100, d.characters.first().state.shame)
    }

    @Test
    fun memoriesAreBoundToTheSave() {
        val c = Character(id = "c_x", name = "她", state = played())
        val mem = MemoryNode(id = "mem_1", ownerId = "c_x", chatId = "t1", text = "第 6 次交谈", ts = 5L)
        val d = Migration.toV2(old(chars = listOf(c), chats = listOf(chat("t1", "c_x")), memories = listOf(mem)))

        assertEquals(d.saves.first().id, d.memories.first().saveId)
    }

    @Test
    fun builtInCharacterRestoresDesignedInitialState() {
        // 内置角色的初始状态是设计好的（莉薇娅 m=58），不能被进度覆盖后回落到默认档
        val livia = Defaults.characters.first { it.id == "c_livia" }.copy(state = played(m = 99))
        val d = Migration.toV2(old(chars = listOf(livia), chats = listOf(chat("t1", "c_livia"))))

        assertEquals(58, d.characters.first().state.m)
        assertEquals(99, d.saves.first().state.m)
    }

    // ---------- 群聊 ----------

    @Test
    fun playedGroupSnapshotsItsMembers() {
        val a = Character(id = "c_a", name = "甲")
        val b = Character(id = "c_b", name = "乙")
        val g = GroupChat(id = "g_x", name = "夜航船", memberIds = listOf("c_a", "c_b"), state = played())
        val d = Migration.toV2(old(chars = listOf(a, b), groups = listOf(g), chats = listOf(chat("t1", "g_x"))))

        val save = d.saves.first()
        assertTrue(save.isGroup)
        assertEquals(listOf("甲", "乙"), save.characters.map { it.name })
        assertEquals("夜航船", save.group!!.name)
        // 群成员本身没单独玩过，不该各得一份存档
        assertEquals(1, d.saves.size)
    }

    // ---------- 幂等 ----------

    @Test
    fun migratingTwiceChangesNothing() {
        val c = Character(id = "c_x", name = "她", state = played())
        val once = Migration.toV2(old(chars = listOf(c), chats = listOf(chat("t1", "c_x"))))
        val twice = Migration.toV2(once)

        assertEquals(once, twice)
        assertEquals(1, twice.saves.size)
    }

    @Test
    fun alreadyV2DataIsUntouched() {
        val d = AppData(
            version = 2,
            characters = listOf(Character(id = "c_x", name = "她")),
            worlds = Defaults.worlds,
            saves = emptyList()
        )
        assertEquals(d, Migration.toV2(d))
    }

    // ---------- 从模板开新存档 ----------

    @Test
    fun newSaveTakesTemplateStateAndSnapshot() {
        val c = Character(id = "c_x", name = "她", state = CharState(m = 70))
        val d = AppData(version = 2, characters = listOf(c), worlds = Defaults.worlds)
        val save = Migration.newSaveFromTemplate(d, "c_x", "存档 1")!!

        assertEquals(70, save.state.m)
        assertEquals("她", save.primary!!.name)
        assertNull(save.group)
        assertTrue(save.id.startsWith("sv_"))
    }

    @Test
    fun newGroupSaveCarriesMembers() {
        val a = Character(id = "c_a", name = "甲")
        val g = GroupChat(id = "g_x", name = "群", memberIds = listOf("c_a"))
        val d = AppData(version = 2, characters = listOf(a), worlds = Defaults.worlds, groups = listOf(g))
        val save = Migration.newSaveFromTemplate(d, "g_x", "存档 1")!!

        assertNotNull(save.group)
        assertEquals(1, save.characters.size)
    }

    @Test
    fun newSaveForMissingOwnerIsNull() {
        val d = AppData(version = 2, worlds = Defaults.worlds)
        assertNull(Migration.newSaveFromTemplate(d, "nope", "存档 1"))
    }
}
