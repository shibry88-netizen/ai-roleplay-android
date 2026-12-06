package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState

/**
 * 跨日结算：剧情推进到「第二天 / 次日」时，羞耻度自动减半。
 *
 * 为什么放代码里而不是写进 prompt：
 * 「减一半」是算术，模型算不准；而且它给的 shame 增量被 -8..8 卡着，
 * 40 的羞耻想降到 20 得横跨好几轮。放这里就是确定性的——命中一次，结算一次。
 *
 * 判定是启发式的，认的是字面词，不理解语义。宁可少认，不要错砍：
 *  - 「明天」不在表里（那是还没到）；
 *  - 假设句里的「第二天」不结算（「如果第二天他没来」）；
 *  - 回头看的「第二天」不结算（「我想起第二天的事」「我记得次日下过雨」）。
 *
 * 关键区别在**分句**：回溯词与关键词同处一个分句才算回忆；
 * 「我们在海边坐到很晚，然后到了第二天」隔着逗号，是时间真的往前走了。
 */
object DaySkip {

    /** 明确指向「下一天」的词。 */
    private val marks = listOf(
        "第二天", "次日", "翌日", "隔天", "转天", "下一天", "隔日",
        "一夜过去", "一夜过后", "一觉醒来"
    )

    /**
     * 假设句里的「第二天」只是设想，不构成时间推进。
     *
     * 注意这里没有「等到」：「等到第二天他才回来」是叙述真的到了第二天，
     * 早先把它列进来是错的。带假设的「要是等到第二天」由「要是」拦住。
     */
    private val hedges = listOf("如果", "要是", "假如", "万一", "若是", "倘若", "除非")

    /**
     * 这些词后面跟「第二天」，说的都是回头看，不是时间在往前走。
     *
     * 「他也没想到第二天会下雪」是转折不是回忆，由 [NOT_RECALL] 单独放行。
     */
    private val recalls = listOf(
        "想起", "想到", "回想", "回忆", "记起", "记得", "忆起",
        "梦见", "梦到", "说起", "提起", "聊起", "讲到", "怀念"
    )

    /** 去掉这个组合后再找回溯词，避免把叙述转折误判成回忆。 */
    private const val NOT_RECALL = "没想到"

    /** 假设词 / 回溯词只在同一个分句里才算数，跨了标点就是另一句。 */
    private val clauseBreaks = charArrayOf(
        '，', '。', '；', '！', '？', '、', '…', '—', '\n',
        ',', '.', ';', '!', '?'
    )

    /** 单个分句最多往回看这么多字，避免整段扫描把远处的词也算进来。 */
    private const val LOOK_BACK = 16

    /** 玩家消息与角色回复任意一处命中即算跨日。 */
    fun hit(vararg texts: String): Boolean = texts.any { hitOne(it) }

    /**
     * 这一轮该不该结算。
     *
     * 刚结算过的相邻轮次（差 0 或 1）跳过：模型常在下一轮复述「第二天早上」，
     * 不拦的话 40 会被连砍成 10。
     *
     * 差值为负也要放行——用户清空对话重开时轮次会退回 0，卡住就再也不结算了。
     */
    fun shouldSettle(rounds: Int, lastSettled: Int?): Boolean =
        lastSettled == null || (rounds - lastSettled) !in 0..1

    private fun hitOne(text: String): Boolean {
        if (text.isBlank()) return false
        for (mark in marks) {
            var from = 0
            while (true) {
                val at = text.indexOf(mark, from)
                if (at < 0) break
                if (!blocks(clauseBefore(text, at))) return true
                from = at + mark.length
            }
        }
        return false
    }

    /**
     * 关键词所在分句的前半截。
     *
     * 「我想起第二天的事」——回溯词和关键词同处一个分句，是回忆；
     * 「我们在海边坐到很晚，然后到了第二天」——逗号隔开，是推进。
     */
    private fun clauseBefore(text: String, at: Int): String {
        val head = text.substring(maxOf(0, at - LOOK_BACK), at)
        val cut = head.indexOfLast { it in clauseBreaks }
        return if (cut >= 0) head.substring(cut + 1) else head
    }

    /** 这一段是在设想，还是在回头看？两种都不算时间推进。 */
    private fun blocks(clause: String): Boolean {
        if (hedges.any { clause.contains(it) }) return true
        val plain = clause.replace(NOT_RECALL, "")
        return recalls.any { plain.contains(it) }
    }

    /**
     * 把羞耻度减半，返回「结算后的状态 to 实际变化量」。
     *
     * 变化量必须一起返回：状态卡上的 dshame 是增量，不并进去的话，
     * 用户会看到 40 直接变成 20，旁边却还写着 +2。
     */
    fun settle(state: CharState): Pair<CharState, Int> {
        val halved = (state.shame / 2).coerceIn(0, 100)
        return state.copy(shame = halved) to (halved - state.shame)
    }
}
