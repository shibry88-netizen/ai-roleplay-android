package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.data.StateDelta
import com.airoleplay.app.data.World
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object StateText {
    fun moodLabel(v: Int) = when {
        v >= 80 -> "心情很好"
        v >= 60 -> "心情平稳"
        v >= 40 -> "有些低落"
        v >= 20 -> "明显不快"
        else -> "几乎不想说话"
    }

    fun depLabel(v: Int) = when {
        v >= 80 -> "高度依赖，会主动寻找你"
        v >= 55 -> "开始在意你的回应"
        v >= 30 -> "保持距离，但愿意听"
        else -> "疏离，不期待你留下"
    }

    fun devLabel(v: Int) = when {
        v >= 75 -> "亲密尺度很高，会主动试探"
        v >= 50 -> "允许更近的身体距离"
        v >= 25 -> "偶尔松口，仍会收回"
        else -> "守着界限，回避亲密话题"
    }

    fun shameLabel(v: Int) = when {
        v >= 75 -> "极度羞耻，口头否认，身体诚实"
        v >= 50 -> "口是心非，被看穿会恼"
        v >= 25 -> "略不自在，但能承认"
        else -> "坦然，不避讳"
    }
}

object Prompt {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // Android 的 java.util.regex 走 ICU 实现（Android 9+），未转义的 `}` 会被当成
    // 孤立的量词边界，直接抛 "Syntax error in regexp pattern"。
    // OpenJDK 对此宽容，所以 JVM 单测全绿、真机却崩。花括号必须成对转义。
    private val stateRe = Regex(
        "<state>\\s*(\\{[\\s\\S]*?\\})\\s*</state>",
        RegexOption.IGNORE_CASE
    )
    private val looseRe = Regex("\\{\\s*\"m\"\\s*:[\\s\\S]*?\\}")
    private val fenceRe = Regex("^\\s*```(json)?", RegexOption.IGNORE_CASE)

    fun build(
        name: String,
        desc: String,
        persona: String,
        scenario: String,
        greeting: String,
        example: String,
        state: CharState,
        worlds: List<World>,
        memories: List<MemoryNode>,
        isGroup: Boolean,
        memberNames: List<String> = emptyList(),
        appearance: String = "",
        looks: Map<String, String> = emptyMap(),
        supplement: String = "",
        supplements: Map<String, String> = emptyMap(),
        player: PlayerProfile = PlayerProfile()
    ): String = buildString {
        appendLine("你正在参与一场沉浸式中文角色扮演。不得跳出角色，不得提及自己是 AI、模型或程序，不得解释设定。")
        if (isGroup) {
            appendLine("你同时扮演：${memberNames.joinToString("、")}。每位角色有自己的性格、口吻与立场，彼此可以互动、分歧或沉默。")
        }
        appendLine()

        appendLine("【角色描述】")
        appendLine(desc.ifBlank { "（未填写）" })
        appendLine()

        appendLine("【角色设定】")
        appendLine("姓名：$name")
        if (appearance.isNotBlank()) appendLine("外貌：$appearance")
        if (persona.isNotBlank()) appendLine("性格：$persona")
        if (scenario.isNotBlank()) appendLine("场景：$scenario")
        if (example.isNotBlank()) appendLine("对话示例：\n$example")
        if (greeting.isNotBlank()) appendLine("开场白：\n$greeting")
        appendLine()

        // 玩家画像紧跟角色设定：先说清「她是谁」，再说清「我是谁」。
        // 放在状态值之前，是因为它是事实设定而不是本轮指令，不需要靠后的位置去压谁。
        if (!player.isBlank) {
            appendLine("【玩家设定】（玩家就是屏幕前这个人，按此演绎；没写明的部分留白，不要编造）")
            if (player.name.isNotBlank()) appendLine("称呼：${player.name.trim().take(24)}")
            if (player.appearance.isNotBlank()) appendLine("外貌：${player.appearance.trim().take(300)}")
            if (player.persona.isNotBlank()) appendLine("性格与身份：${player.persona.trim().take(300)}")
            if (player.note.isNotBlank()) appendLine("补充：${player.note.trim().take(300)}")
            appendLine()
        }

        if (isGroup && looks.isNotEmpty()) {
            appendLine("【各人外貌】（写谁就让谁的样子对上，不要串）")
            looks.forEach { (who, look) -> appendLine("- $who：$look") }
            appendLine()
        }

        appendLine("【当前状态值】（0-100，数值决定她的态度与身体距离，必须严格体现）")
        appendLine("[m] 心情 ${state.m} —— ${StateText.moodLabel(state.m)}")
        appendLine("[d] 依赖度 ${state.d} —— ${StateText.depLabel(state.d)}")
        appendLine("[de] 开发度 ${state.de} —— ${StateText.devLabel(state.de)}")
        appendLine("[shame] 羞耻度 ${state.shame} —— ${StateText.shameLabel(state.shame)}")
        if (state.scene.isNotBlank()) appendLine("当前场景：${state.scene}")
        if (state.thought.isNotBlank()) appendLine("她上一轮没说完的心里话：${state.thought}")
        appendLine()

        if (worlds.isNotEmpty()) {
            appendLine("【世界模板】")
            worlds.forEach { w ->
                appendLine("《${w.name}》${w.desc}")
                if (w.base.isNotBlank()) appendLine("基础设定：${w.base}")
                if (w.era.isNotBlank()) appendLine("时代：${w.era}")
                if (w.rule.isNotBlank()) appendLine("规则：\n${w.rule}")
                appendLine()
            }
        }

        if (memories.isNotEmpty()) {
            appendLine("【记忆】（你们之间已经发生过的事，不要重复询问）")
            memories.takeLast(8).forEach { appendLine("- ${it.text}") }
            appendLine()
        }

        // 补充设定放在靠后的位置：模型对末尾指令更敏感，用户想压过的旧设定才压得住
        if (supplement.isNotBlank()) {
            appendLine("【补充设定】（用户追加，优先级高于上面的描述；两者冲突时以此为准）")
            appendLine(supplement.trim())
            appendLine()
        }
        if (isGroup && supplements.isNotEmpty()) {
            appendLine("【各人补充设定】（优先级高于上面各自的描述）")
            supplements.forEach { (who, s) -> appendLine("《$who》：${s.trim()}") }
            appendLine()
        }

        appendLine("【表演要求】")
        appendLine("1. 用动作、停顿、视线和环境细节代替直白抒情；对白用「」包裹，动作描写用 *斜体* 包裹。")
        appendLine("2. 圆括号（）里的内容一律是旁白：写场景、动作或心理，不是她说出口的话，不要再用「」包起来；玩家发的（）同样按旁白理解。")
        appendLine("3. 回复 2-5 句，不要长篇独白，不要替玩家行动或决定。")
        appendLine("4. m 低时冷淡、句子变短；d 高时会主动靠近、追问；de 高时允许更近的身体距离；shame 高时口是心非、被戳穿会恼。")
        appendLine("5. 玩家的言行必须先被「感受」，再被回应；被冒犯时不要立刻原谅。")
        var rule = 5
        if (appearance.isNotBlank()) {
            rule++
            appendLine("$rule. 描写可以落在具体的身体细节上——发梢、指尖、衣料、鞋跟的声音，但不要整段复述外貌设定。")
        }
        if (isGroup) {
            rule++
            appendLine("$rule. 多人场景：只让本次应当回应的人说话（通常 1-2 人），每行以「角色名：」开头，例如「沈夜：……」。不要替玩家说话。")
        }
        if (!player.isBlank) {
            rule++
            appendLine("$rule. 玩家就是【玩家设定】里那个人：称呼、外貌与身份以它为准，没写明的不要替玩家编造，也不要反复追问。")
        }
        appendLine()

        appendLine("【输出格式】")
        appendLine("第一行必须是状态块，只输出 JSON，不要代码块标记：")
        appendLine("<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0,\"scene\":\"当前场景，可留空\",\"thought\":\"一句没说完的心里话\",\"reason\":\"用一句话说明本轮数值变化的依据\"}</state>")
        appendLine("四项均为**本轮增量**，整数，范围 -8 到 8，没有变化写 0。")
        appendLine("状态块之后换行，再输出角色台词。")
    }

    /** 从模型输出里剥离状态块，返回 [纯文本, 增量]。任何解析异常都不应中断这一轮对话。 */
    fun splitState(raw: String): Pair<String, StateDelta?> {
        var delta: StateDelta? = null
        var text = raw
        try {
            val block = stateRe.find(raw)
            if (block != null) {
                delta = parseDelta(block.groupValues[1])
                text = raw.removeRange(block.range)
            } else {
                // 模型偶尔漏掉标签，直接给 JSON
                val loose = looseRe.find(raw)
                if (loose != null && (raw.contains("\"shame\"") || raw.contains("\"d\""))) {
                    delta = parseDelta(loose.value)
                    text = raw.removeRange(loose.range)
                }
            }
            // 标签在、但 JSON 不合法或没闭合时，不能把 <state> 残片留给用户
            val open = text.indexOf("<state>", ignoreCase = true)
            if (open >= 0) {
                val endTag = text.indexOf("</state>", open, ignoreCase = true)
                val close = text.indexOf('}', open)
                if (delta == null && close > open) {
                    delta = parseDelta(text.substring(open + 7, close + 1))
                }
                text = if (endTag > open) {
                    text.removeRange(open, endTag + 8)
                } else if (close > open) {
                    text.removeRange(open, close + 1)
                } else {
                    text.substring(0, open)
                }
            }
        } catch (t: Throwable) {
            return raw to null
        }
        text = fenceRe.replace(text, "")
            .replace("```", "")
            .trim()
        // 网关把 UTF-8 当 cp1252 解码时，正文会整体变成 å¥¹æŠ¬ 这种形态
        return TextRepair.fixLines(text) to delta
    }

    fun parseDelta(jsonText: String): StateDelta? {
        return try {
            val obj: JsonObject = json.parseToJsonElement(jsonText).jsonObject
            fun v(key: String): Int = obj[key]?.jsonPrimitive?.intOrNull ?: 0
            fun s(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { TextRepair.fix(it) }
            StateDelta(
                m = v("m").coerceIn(-8, 8),
                d = v("d").coerceIn(-8, 8),
                de = v("de").coerceIn(-8, 8),
                shame = v("shame").coerceIn(-8, 8),
                reason = s("reason") ?: "",
                scene = s("scene"),
                thought = s("thought")
            )
        } catch (t: Throwable) {
            null
        }
    }

    /** 模型没给状态块时的语义兜底。 */
    fun fallbackDelta(userText: String, state: CharState): StateDelta {
        val t = userText
        var m = 0
        var d = 0
        var de = 0
        var shame = 0
        var reason = ""

        val warm = listOf("谢谢", "喜欢", "在意", "关心", "陪你", "辛苦", "温柔", "好看", "厉害", "想你", "抱", "别怕", "我在")
        val cold = listOf("滚", "讨厌", "烦", "闭嘴", "蠢", "恶心", "恨你", "废物", "无聊", "随便")
        val intimate = listOf("亲", "吻", "靠近", "抱紧", "腰", "耳", "想你", "喜欢你", "单独")
        val command = listOf("命令", "必须", "听话", "不许", "跪下", "求我")
        val fragile = listOf("难过", "累", "害怕", "哭", "孤独", "撑不住", "对不起")

        fun hits(list: List<String>) = list.count { t.contains(it) }

        val w = hits(warm)
        val c = hits(cold)
        val i = hits(intimate)
        val cmd = hits(command)
        val f = hits(fragile)

        if (w > 0) { m += minOf(2 + w, 5); d += minOf(1 + w / 2, 3); reason = "你表达了善意" }
        if (f > 0) { m += 1; d += minOf(2 + f, 4); reason = "你露出了脆弱的一面" }
        if (c > 0) { m -= minOf(3 + c * 2, 8); d -= minOf(1 + c, 4); reason = "你的话刺伤了她" }
        if (i > 0) {
            de += minOf(1 + i, 3)
            shame += if (state.shame > 50) 2 else -1
            if (state.d < 35) { m -= 1; reason = "过于亲密的试探让她退了一步" }
        }
        if (cmd > 0) {
            if (state.d >= 55) { de += 2; shame += 1; m += 1 } else { m -= 3; d -= 1 }
            reason = "你在试探她的服从边界"
        }
        if (t.length > 80) { d += 1; reason = reason.ifBlank { "你认真说了很长一段话" } }
        if (t.contains("?") || t.contains("？")) d += 1

        // 关系阶段修正：疏离时正向收益衰减，羞耻高时开发度更难涨
        if (state.d < 30 && m > 0) m = (m * 0.6f).toInt().coerceAtLeast(1)
        if (state.shame > 70 && de > 0) de = minOf(de, 1)
        if (d > 0 && state.d > 85) d = 0

        if (m == 0 && d == 0 && de == 0 && shame == 0) {
            m = 1
            reason = "平静的交流"
        }
        return StateDelta(m = m, d = d, de = de, shame = shame, reason = reason)
    }

    fun apply(state: CharState, delta: StateDelta): CharState = state.copy(
        m = (state.m + delta.m).coerceIn(0, 100),
        d = (state.d + delta.d).coerceIn(0, 100),
        de = (state.de + delta.de).coerceIn(0, 100),
        shame = (state.shame + delta.shame).coerceIn(0, 100),
        scene = delta.scene ?: state.scene,
        thought = delta.thought ?: state.thought
    )
}
