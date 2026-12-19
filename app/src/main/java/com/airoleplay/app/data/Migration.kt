package com.airoleplay.app.data

/**
 * 把 3.5.0 及以前的数据（模板与进度混在一起）拆成「模板 + 存档」两套。
 *
 * ## 旧数据长什么样
 * `Character.state` 既是「初始状态」也是「玩到哪了」——玩一局就改一局，
 * 所以模板里存着上一局的进度和内心独白，上传模板才会把这些泄露出去。
 *
 * ## 怎么区分哪些是「玩过的」
 * 旧数据里没有存档标记，只能靠痕迹反推：
 *  1. 有对话（`chats.ownerId` 指向它）；
 *  2. 有记忆节点（`memories.ownerId` 指向它）；
 *  3. state 里的 `scene` 或 `thought` 非空。
 *
 * 第 3 条是兜底「玩过但对话被删了」的情况。这两个字段只有对话才会写，
 * 编辑页的滑块只管 m/d/de/shame。
 *
 * **故意不用「数值偏离默认档」当判据**：编辑页本来就允许用户把初始状态调成
 * m=70，数值偏离分不清是「玩家设的初始值」还是「玩出来的进度」。误判的代价不对称——
 * 把没玩过的角色当成玩过的，会凭空建一份存档、还把它精心设的初始状态洗成默认档，
 * 这是破坏性的；而漏判只是模板里留着一组旧数值，新版本发模板时仍会被 [Character.forTemplate] 抹掉。
 * 两害相权取其轻。
 *
 * ## 玩过的怎么处理
 * 建一份存档：进度 = 当前 state，设定快照 = 当前角色/群聊。
 * 然后把模板的 state 洗回初始值——内置角色用 [Defaults] 里设计好的那套，
 * 自建角色用 [CharState] 默认档（原来的初始值已经被进度覆盖，无从恢复）。
 *
 * 没玩过的不建存档，state 原样留着当模板的初始状态。
 */
object Migration {

    /** 判定「这个 state 是不是已经玩过了」。 */
    private fun isPlayedState(s: CharState): Boolean =
        s.scene.isNotBlank() || s.thought.isNotBlank()

    /** 模板的初始状态该恢复成什么。 */
    private fun initialStateOf(c: Character): CharState =
        Defaults.characters.firstOrNull { it.id == c.id }?.state ?: CharState()

    private fun initialStateOf(g: GroupChat): CharState =
        Defaults.groups.firstOrNull { it.id == g.id }?.state ?: CharState()

    /**
     * 版本 1 → 2。已经是 2 的原样返回，重复调用不会二次迁移。
     */
    fun toV2(d: AppData): AppData {
        if (d.version >= 2) return d

        val saves = mutableListOf<SaveSlot>()
        val chatSave = mutableMapOf<String, String>()
        val memSave = mutableMapOf<String, String>()
        val now = System.currentTimeMillis()

        val charsById = d.characters.associateBy { it.id }

        // ---- 角色 ----
        val newChars = d.characters.map { c ->
            val chats = d.chats.filter { it.ownerId == c.id }
            val mems = d.memories.filter { it.ownerId == c.id }
            val played = chats.isNotEmpty() || mems.isNotEmpty() || isPlayedState(c.state)
            if (!played) return@map c

            val save = SaveSlot(
                id = newId("sv_"),
                ownerId = c.id,
                title = "存档 1",
                state = c.state,
                characters = listOf(c),
                group = null,
                createdAt = chats.minOfOrNull { it.createdAt } ?: now,
                updatedAt = chats.maxOfOrNull { it.updatedAt } ?: now
            )
            saves += save
            chats.forEach { chatSave[it.id] = save.id }
            mems.forEach { memSave[it.id] = save.id }
            c.copy(state = initialStateOf(c))
        }

        // ---- 多人对话 ----
        val newGroups = d.groups.map { g ->
            val chats = d.chats.filter { it.ownerId == g.id }
            val mems = d.memories.filter { it.ownerId == g.id }
            val played = chats.isNotEmpty() || mems.isNotEmpty() || isPlayedState(g.state)
            if (!played) return@map g

            val save = SaveSlot(
                id = newId("sv_"),
                ownerId = g.id,
                title = "存档 1",
                state = g.state,
                characters = g.memberIds.mapNotNull { charsById[it] },
                group = g,
                createdAt = chats.minOfOrNull { it.createdAt } ?: now,
                updatedAt = chats.maxOfOrNull { it.updatedAt } ?: now
            )
            saves += save
            chats.forEach { chatSave[it.id] = save.id }
            mems.forEach { memSave[it.id] = save.id }
            g.copy(state = initialStateOf(g))
        }

        val newChats = d.chats.map { c -> chatSave[c.id]?.let { c.copy(saveId = it) } ?: c }
        val newMems = d.memories.map { m -> memSave[m.id]?.let { m.copy(saveId = it) } ?: m }

        return d.copy(
            version = 2,
            characters = newChars,
            groups = newGroups,
            chats = newChats,
            memories = newMems,
            saves = saves
        )
    }

    /**
     * 从模板开一份新存档：快照取模板当前设定，进度取模板的初始状态。
     *
     * 群聊的快照要把成员一起带上，否则玩到一半改模板会改掉这一局的人设。
     */
    fun newSaveFromTemplate(d: AppData, ownerId: String, title: String): SaveSlot? {
        val now = System.currentTimeMillis()
        val c = d.characters.find { it.id == ownerId }
        if (c != null) {
            return SaveSlot(
                id = newId("sv_"),
                ownerId = ownerId,
                title = title,
                state = c.state,
                characters = listOf(c),
                group = null,
                createdAt = now,
                updatedAt = now
            )
        }
        val g = d.groups.find { it.id == ownerId } ?: return null
        val members = g.memberIds.mapNotNull { id -> d.characters.find { it.id == id } }
        return SaveSlot(
            id = newId("sv_"),
            ownerId = ownerId,
            title = title,
            state = g.state,
            // 多角色从第一轮起就各用各自的初始状态，不能都拿群聊共享的默认值。
            memberStates = members.associate { it.id to it.state },
            characters = members,
            group = g,
            createdAt = now,
            updatedAt = now
        )
    }
}
