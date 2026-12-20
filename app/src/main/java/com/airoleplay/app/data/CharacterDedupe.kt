package com.airoleplay.app.data

/**
 * 角色去重：同一套设定被模板重复导入后，人物列表里会出现多个同名同设定的副本。
 *
 * ## 为什么只在这里做，不靠界面判断
 *
 * 副本的 id 各不相同，但群聊成员、存档里的角色快照、`memberStates`、对话消息的
 * `speakerId`、记忆的 `ownerId` 都可能指着其中任意一份。单纯从列表里删掉副本会留下
 * 悬空引用：群聊少一个人、双人模式少一份状态值、她说过的话认不出是谁说的。
 *
 * 所以这里做的是「合并」而不是删除：按内容指纹找出重复组，保留最早出现的那份，
 * 再把所有引用统一改写到保留者的 id 上；同一份存档里如果两个快照都指向同一个人，
 * 优先保留原本就属于保留者 id 的那份。
 *
 * 判定条件刻意收得很窄：
 *  - 不碰内置角色（`builtIn`）：用户即使导入了同名同设定的模板，也不该被并进内置角色；
 *  - 名字必须非空且内容指纹完全一致（简介、人设、场景、开场白、示例、补充设定、
 *    外貌、出图标签、世界书引用、快捷回复、事实卡、自定义数值）。
 *    名字相同但改过任何一个设定字段的，视为用户有意保留的两个版本，不合并。
 */
object CharacterDedupe {

    private data class Fingerprint(
        val name: String,
        val tagline: String,
        val desc: String,
        val persona: String,
        val scenario: String,
        val greeting: String,
        val example: String,
        val supplement: String,
        val appearance: String,
        val appearanceTags: String,
        val worldRefs: List<String>,
        val quickReplies: List<String>,
        val facts: List<Fact>,
        val stats: List<StatDef>
    )

    private fun fingerprint(c: Character): Fingerprint? {
        if (c.builtIn) return null
        val name = c.name.trim()
        if (name.isEmpty()) return null
        return Fingerprint(
            name = name,
            tagline = c.tagline.trim(),
            desc = c.desc.trim(),
            persona = c.persona.trim(),
            scenario = c.scenario.trim(),
            greeting = c.greeting.trim(),
            example = c.example.trim(),
            supplement = c.supplement.trim(),
            appearance = c.appearance.trim(),
            appearanceTags = c.appearanceTags.trim(),
            worldRefs = c.worldRefs,
            quickReplies = c.quickReplies,
            facts = c.facts,
            stats = c.stats
        )
    }

    /**
     * 返回把重复角色合并、引用一并改写后的数据。
     * 没有重复时原样返回（`===` 同一对象），调用方可以直接用相等性判断要不要落盘。
     */
    fun dedupe(d: AppData): AppData {
        if (d.characters.size < 2) return d

        val keeperByKey = LinkedHashMap<Fingerprint, String>()
        // 被合并的副本 id → 保留者 id
        val remap = HashMap<String, String>()
        for (c in d.characters) {
            val key = fingerprint(c) ?: continue
            val keeper = keeperByKey[key]
            if (keeper == null) {
                keeperByKey[key] = c.id
            } else if (keeper != c.id) {
                remap[c.id] = keeper
            }
        }
        if (remap.isEmpty()) return d

        fun fix(id: String): String = remap[id] ?: id

        val characters = d.characters.filterNot { it.id in remap }

        val groups = d.groups.map { g ->
            val ids = g.memberIds.map(::fix).distinct()
            if (ids == g.memberIds) g else g.copy(memberIds = ids)
        }

        val saves = d.saves.map { s ->
            val fixedOwner = fix(s.ownerId)
            // 快照 id 改写；同一个人被并成多份时，优先留原本就是保留者 id 的那份
            val snapById = LinkedHashMap<String, Character>()
            for (c in s.characters) {
                val target = fix(c.id)
                val existing = snapById[target]
                if (existing == null || c.id == target) {
                    snapById[target] = c.copy(id = target)
                }
            }
            val fixedChars = s.characters.map { fix(it.id) }.distinct().mapNotNull { snapById[it] }

            val fixedStates = LinkedHashMap<String, CharState>()
            s.memberStates.forEach { (id, st) ->
                val target = fix(id)
                if (target !in fixedStates) fixedStates[target] = st
            }

            val fixedGroup = s.group?.let { g ->
                val ids = g.memberIds.map(::fix).distinct()
                if (ids == g.memberIds) g else g.copy(memberIds = ids)
            }

            if (fixedOwner == s.ownerId && fixedChars == s.characters &&
                fixedStates == s.memberStates && fixedGroup == s.group
            ) {
                s
            } else {
                s.copy(
                    ownerId = fixedOwner,
                    characters = fixedChars,
                    memberStates = fixedStates,
                    group = fixedGroup
                )
            }
        }

        val chats = d.chats.map { ch ->
            val owner = fix(ch.ownerId)
            val messages = ch.messages.map { m ->
                val speaker = m.speakerId?.let(::fix)
                if (speaker == m.speakerId) m else m.copy(speakerId = speaker)
            }
            if (owner == ch.ownerId && messages == ch.messages) ch
            else ch.copy(ownerId = owner, messages = messages)
        }

        val memories = d.memories.map { m ->
            val owner = fix(m.ownerId)
            if (owner == m.ownerId) m else m.copy(ownerId = owner)
        }

        return d.copy(
            characters = characters,
            groups = groups,
            saves = saves,
            chats = chats,
            memories = memories
        )
    }
}
