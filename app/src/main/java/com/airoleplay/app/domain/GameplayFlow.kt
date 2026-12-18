package com.airoleplay.app.domain

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.GameplayStage

/**
 * 循序渐进玩法的阶段推进口径。
 *
 * 把「哪些角色已登场、本阶段新解锁谁、什么时候进入下一阶段」收在一处，
 * 提示词、运行时校验、首页/群聊展示都走同一套计算，避免各自数阶段数对不上。
 *
 * 设计参考：
 *  - SillyTavern 群聊 + World Info Delay：未到条件的人不进上下文，到轮数才解锁；
 *  - Yarn Spinner / Ink 的 when 条件节点与变量门控：谁出场由阶段状态决定；
 *  - Teasa 分幕与角色登场：先认识谁再认识谁，未登场角色不剧透。
 */
object GameplayFlow {

    /** 这一局当前阶段的快照。 */
    data class Active(
        /** 当前阶段索引（0 起）；== total 表示全部阶段已走完。 */
        val stageIndex: Int,
        /** 总阶段数；0 表示不是分阶段玩法。 */
        val total: Int,
        /** 当前阶段定义；走完或非分阶段为 null。 */
        val stage: GameplayStage?,
        /** 当前已登场的角色名（按角色表顺序）。 */
        val activeNames: List<String>,
        /** 本阶段新解锁/新认识的角色名（第一阶段即初始在场角色）。 */
        val newNames: List<String>,
        /** 所有阶段都已走完。 */
        val done: Boolean
    )

    fun staged(gameplay: Gameplay?): Boolean {
        val g = gameplay?.clean() ?: return false
        return g.stages.isNotEmpty()
    }

    /**
     * 计算某一阶段此刻在场的角色。
     *
     * 未写过 [GameplayStage.cast] 的第一阶段回落到角色表第一位，保证至少有人在场；
     * 阶段里写了但不在角色表里的名字会被忽略，不让脏数据凭空造人。
     */
    fun active(gameplay: Gameplay?, rosterNames: List<String>, stageIndex: Int): Active {
        val names = rosterNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val stages = gameplay?.clean()?.stages.orEmpty()
        if (stages.isEmpty()) {
            return Active(0, 0, null, names, names, false)
        }
        val idx = stageIndex.coerceIn(0, stages.size)
        // 含当前阶段：进了第 idx 阶段，这一幕新登场的人就已经在场。
        val reached = stages.take((idx + 1).coerceAtMost(stages.size))
        val unlocked = linkedSetOf<String>()
        // 第一阶段没写 cast 时回落到角色表首位；这个默认主角往后每一幕都在场。
        if (stages.firstOrNull()?.cast.isNullOrEmpty() && names.isNotEmpty()) {
            unlocked.add(names.first())
        }
        reached.forEach { st -> st.cast.forEach { n -> if (n in names) unlocked.add(n) } }
        if (unlocked.isEmpty() && names.isNotEmpty()) unlocked.add(names.first())
        val activeNames = names.filter { it in unlocked }

        val stage = stages.getOrNull(idx)
        val newNames = if (stage == null) {
            emptyList()
        } else {
            val before = stages.take(idx).flatMap { it.cast }.toSet()
            stage.cast.filter { it in names && it !in before }.distinct()
        }
        return Active(
            stageIndex = idx,
            total = stages.size,
            stage = stage,
            activeNames = activeNames,
            newNames = newNames,
            done = idx >= stages.size
        )
    }

    /** 从整张成员卡里筛出已登场的人，顺序保持角色表顺序。 */
    fun activeMembers(members: List<Character>, gameplay: Gameplay?, stageIndex: Int): List<Character> {
        val info = active(gameplay, members.map { it.name }, stageIndex)
        if (info.total == 0) return members
        val allow = info.activeNames.toSet()
        return members.filter { it.name in allow }
    }

    /**
     * 这一轮结束后应进入的阶段索引。
     *
     * 模型判定目标达成（stageDone）且在阶段里至少聊过 1 轮就提前推进；
     * 否则聊满 [GameplayStage.rounds] 轮自动推进。没有阶段或已走完时原样返回。
     */
    fun nextStageIndex(
        stages: List<GameplayStage>,
        current: Int,
        roundsInStage: Int,
        doneByModel: Boolean
    ): Int {
        if (stages.isEmpty()) return 0
        val idx = current.coerceIn(0, stages.size)
        if (idx >= stages.size) return stages.size
        val maxRounds = stages[idx].clean().rounds.coerceAtLeast(1)
        val reached = roundsInStage >= maxRounds || (doneByModel && roundsInStage >= 1)
        return if (reached) idx + 1 else idx
    }

    /** 聊天顶栏/列表上的一句话进度。非分阶段玩法返回空串。 */
    fun progressLabel(gameplay: Gameplay?, stageIndex: Int): String {
        val g = gameplay?.clean() ?: return ""
        val stages = g.stages
        if (stages.isEmpty()) return ""
        val idx = stageIndex.coerceIn(0, stages.size)
        if (idx >= stages.size) return "全部 ${stages.size} 阶段已完成"
        val title = stages[idx].title
        return if (title.isNotBlank()) "第 ${idx + 1}/${stages.size} 阶段 · $title"
        else "第 ${idx + 1}/${stages.size} 阶段"
    }
}
