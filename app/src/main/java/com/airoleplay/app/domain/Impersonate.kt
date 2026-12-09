package com.airoleplay.app.domain

import com.airoleplay.app.data.PlayerProfile

/**
 * 替玩家写下一句。
 *
 * 和 SillyTavern 的 Impersonate 一个思路：让模型站在**玩家**的视角写一句话，
 * 只写这一句，不替角色回应。不同点是我们不把它直接发出去 —— 填进输入框，
 * 用户可以改，也可以不发。生成的东西不该替用户做主。
 *
 * 提示词只放两条硬约束：
 *  1. 只写玩家这一句，不写角色的台词和动作（否则模型很爱顺手把整段对戏写完）；
 *  2. 长度压在一到三句，太长就不像聊天了。
 */
object Impersonate {

    /** 生成结果的最长字数。超过这个长度基本是模型开始写小说了。 */
    const val MAX = 220

    /**
     * 末尾追加的任务说明。
     *
     * 位置放在历史之后、作为 system 消息注入：越靠近生成位置，指令权重越高。
     * 不用 user 消息是因为「替我说」本身不是剧情里的一句话，混进对话会被模型
     * 当成玩家真的说了「请替我写」。
     */
    fun task(playerName: String): String = buildString {
        append("【写作任务】现在不要扮演角色。请以玩家")
        append(if (playerName.isBlank()) "" else "「$playerName」")
        append("的口吻，写出玩家接下来最可能说的一句话，或一个简短的动作。")
        append("只输出这一句本身：不要写角色的台词、动作或心理，不要解释，不要加引号，不要写「我说：」这类前缀。")
        append("长度一到三句，和上面的聊天记录保持同样的语气与称呼。")
    }

    /**
     * 发给模型的用户侧指令。
     *
     * 单独一条 user 消息，内容明确是「旁白指令」；括号是给模型的信号，
     * 不是给角色看的台词。带上玩家的人设摘要，写出来才像本人。
     */
    fun instruction(player: PlayerProfile): String = buildString {
        append("（旁白指令，不是对话）请替我写下一句。")
        val name = player.name.trim()
        if (name.isNotEmpty()) append("我的名字是「$name」。")
        val persona = player.persona.trim()
        if (persona.isNotEmpty()) append("我的性格与说话方式：${persona.take(120)}。")
        val note = player.note.trim()
        if (note.isNotEmpty()) append("补充：${note.take(80)}。")
        append("只写我会说的这一句。")
    }

    /**
     * 把模型的输出洗成「可以直接填进输入框」的一句话。
     *
     * 模型常见的三种跑偏，都在这里拦：
     *  - 用引号把台词包起来（填进输入框会多一层引号）；
     *  - 加「我会说：」「玩家：」这种前缀；
     *  - 写完玩家的话，顺手接着写角色的反应（从角色名 + 冒号那一行截断）。
     */
    fun clean(raw: String, charName: String, playerName: String): String {
        // 系统提示要求每轮带 <state>，模型替写时也可能顺手附一个。
        // 先把状态块剥掉，否则输入框里会出现一段 JSON。
        var text = Prompt.splitState(raw).first.trim()
        if (text.isEmpty()) return ""

        // 只取第一段：模型偶尔会给出两三个备选，用空行隔开
        text = text.split(Regex("""\n\s*\n""")).firstOrNull().orEmpty().trim()

        // 去掉整体包裹的引号（成对才去，避免把角色台词里的引号误删）
        text = stripWrapper(text)

        // 去掉「我：」「我说：」「玩家：」「<name>：」这类前缀
        val prefixes = listOf("我会说", "我说", "我", "玩家", "你", playerName)
            .filter { it.isNotBlank() }
            .map { Regex("""^\s*${Regex.escape(it)}\s*[:：]\s*""") }
        for (re in prefixes) text = re.replaceFirst(text, "")

        // 角色抢写：从「她的名字 + 冒号」开头的行截断
        if (charName.isNotBlank()) {
            val takeOver = Regex("""\n\s*(?:\*{0,2})${Regex.escape(charName)}(?:\*{0,2})\s*[:：]""")
            takeOver.find(text)?.let { text = text.substring(0, it.range.first) }
        }

        text = text.trim().trim('"', '“', '”', '「', '」', '『', '』').trim()
        if (text.length > MAX) {
            // 在句末截断，读起来不像被刀切
            val head = text.take(MAX)
            val cut = head.lastIndexOfAny(charArrayOf('。', '！', '？', '…', '\n'))
            text = if (cut >= MAX / 2) head.substring(0, cut + 1) else head.trimEnd() + "…"
        }
        return text
    }

    private fun stripWrapper(text: String): String {
        val pairs = listOf('"' to '"', '“' to '”', '「' to '」', '『' to '』', '\'' to '\'')
        for ((open, close) in pairs) {
            if (text.length >= 2 && text.first() == open && text.last() == close) {
                return text.substring(1, text.length - 1).trim()
            }
        }
        return text
    }
}
