package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Fact
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.data.Plan
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.data.StateDelta
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.World
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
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

/**
 * 双人模式里的一个成员。
 *
 * 3.30.0 只带了名字、状态和自定义数值 —— 结果是**两个人的人设一个字都没进提示词**：
 * 群聊的 ownerId 是群 id，`store.character(ownerId)` 取不到角色，
 * 于是 desc / persona / scenario / greeting / example / supplement / facts 全是空串，
 * 提示词里只剩「你同时扮演 A、B」一句话。模型只能凭名字和关系说明瞎编，
 * 玩家在角色卡里写的性格、口吻、禁忌全部失效 —— 这就是「怪怪的」的来源。
 *
 * 所以这里必须把整张卡带上。宁可多占 token，也不能让人设缺席。
 */
data class DuoMember(
    val name: String,
    val state: CharState,
    val stats: List<StatDef> = emptyList(),
    val desc: String = "",
    val persona: String = "",
    val scenario: String = "",
    val greeting: String = "",
    val example: String = "",
    val appearance: String = "",
    val supplement: String = "",
    val facts: List<Fact> = emptyList()
)

object Prompt {

    /**
     * 模型没给 reason 时的占位文案。
     *
     * 出图时要把它当成「这一轮没有可用信息」：这不是剧情，画出来就是一句废话。
     */
    const val FALLBACK_REASON = "这一轮的情绪变化"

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

    /**
     * 网关的「防断续」控制标记。
     *
     * 用户的 API 站接了 Gemini 防截断代理，代理会在每次回答的首尾注入一对控制词，
     * 客户端要自己剥掉。线上实际吐出来的是 **`<<<AT_BEG>` / `<<<AT_END>`，右括号只有一个**；
     * 而这类代理的公开实现多写成 `<<<AT_BEG>>>` / `<<<AT_END>>>`（三个右括号），
     * 另一支（hzhq1255/gemini-anti-truncation）用 `[RESPONSE_BEGIN]` / `[RESPONSE_FINISHED]`。
     *
     * 3.15.2 的规则只认「三个右括号」，于是单括号那种从头到尾没被认出来，原样漏进气泡；
     * 夹在句子中间的 `包扔在<<<AT_BEG>` 更是连行首都算不上。这里按「左括号 2-4 个 +
     * 控制词 + 右括号 0-4 个」匹配：括号少一个、大小写、夹空格、被流式切掉半截，全都认。
     */
    private val atMarkRe = Regex(
        """<{2,4}\s*/?\s*(?:AT[\s_-]?(?:BEG|BEGIN|START|END|STOP|DONE|FINISH|FINISHED)|RESPONSE[\s_-]?(?:BEGIN|START|END|FINISHED|NOT_FINISHED))\s*>{0,4}""",
        RegexOption.IGNORE_CASE
    )

    /** 方括号样式的那一支：`[RESPONSE_BEGIN]`。 */
    private val bracketMarkRe = Regex(
        """\[\s*RESPONSE[\s_-]?(?:BEGIN|START|END|FINISHED|NOT_FINISHED)\s*\]""",
        RegexOption.IGNORE_CASE
    )

    /**
     * 兜底：任何 `<<<SOMETHING>>>` 形态的控制词。
     *
     * 网关改名（AT_ 换成别的缩写）时不用再发一版。三连尖括号在中文叙事里不可能出现，
     * 按控制标记处理是安全的。
     */
    private val genericMarkRe = Regex("""<{3,4}\s*/?\s*[A-Za-z][A-Za-z0-9_]{2,}\s*>{1,4}""")

    /**
     * 连括号都被吃掉的孤词：`AT_BEG` / `AT_END`。
     *
     * 只认大写 + 下划线/连字符，不动英文里的 "at end"。
     */
    private val orphanMarkRe = Regex("""(?<![A-Za-z0-9_])AT[_-](?:BEG|BEGIN|END|FINISH|FINISHED)(?![A-Za-z0-9_])""")

    /** 连续三个以上换行压成两个：剥掉标记后常留下成片空行。 */
    private val blankRunRe = Regex("\\n{3,}")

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
        player: PlayerProfile = PlayerProfile(),
        /** 用户上传的前置文档，拼在所有内容最前面。 */
        preDoc: String = "",
        /** 核心记忆：折叠后的主线，比单条对话记忆更早、更完整。 */
        summary: String = "",
        /** 今天到期的事，如「去露营」。 */
        plansToday: List<String> = emptyList(),
        /** 今天第一轮为 true：必须主动提；之后降为背景。 */
        planStrong: Boolean = false,
        /** 明天到期的事，只轻提一句。 */
        plansTomorrow: List<String> = emptyList(),
        /**
         * 本轮启用的技能：（名字, 正文）。
         *
         * 正文由调用方从云端原样取回，这里不做任何改写、摘要或截断——技能靠措辞约束
         * 模型，动一个字都可能变味。放在最前面，是因为用户要的是「AI 先读技能再说话」。
         */
        skills: List<Pair<String, String>> = emptyList(),
        /** 角色卡自定义数值的定义表。空表示这张卡没定义，整段不出现。 */
        stats: List<StatDef> = emptyList(),
        /**
         * 事实卡：已确立、不得改写的关系事实（称呼、喜好、禁忌）。
         *
         * 空表示这张卡没写事实卡，整段不出现。位置刻意放在记忆之后、补充设定之前：
         * 提示词的优先级是越靠后越高，事实卡必须在记忆后面才能压住过时的摘要。
         */
        facts: List<Fact> = emptyList(),
        /**
         * 群聊（三人及以上）各成员的事实卡，按成员名分组。
         *
         * 双人模式已经由 [duo] 里各自的 facts 承载；单聊用 [facts]；
         * 群聊以前没有传，成员写的事实卡整段不生效。
         */
        memberFacts: Map<String, List<Fact>> = emptyMap(),
        /**
         * 剧情时钟：第几天、当天第几分钟。
         *
         * 和现实时间无关（见 [StoryClock]）。放在状态值之前，是因为它和「此刻场景」
         * 是同一层信息，模型写台词与动作时要同时看这两样。
         */
        clockDay: Int = 1,
        clockMinute: Int = StoryClock.UNKNOWN,
        /**
         * 剧情日历起点（第 1 天的 epochDay）。null = 没启用日历，提示词只说「第 N 天」。
         * 日期与星期由 [StoryCalendar] 按天数现算，不单独存，也不会让模型自己编。
         */
        calendarStart: Int? = null,
        /** 还没发生的约定：日历块会把后天以后的约定连同日期与相隔天数算好列出。 */
        plans: List<Plan> = emptyList(),
        /**
         * 当前亲密度（0..100）。null = 不显示，老调用点与旧行为保持一致。
         * 由 [Intimacy.score] 从状态值派生，用来告诉模型关系阶段与此刻应有的分寸。
         */
        intimacy: Int? = null,
        /** 她今天自己的安排（已格式化的条目，如「下午 去图书馆还书」）。 */
        agendaToday: List<String> = emptyList(),
        /** 今天第一轮：让她主动提起一件；之后降为背景。 */
        agendaStrong: Boolean = false,
        /** 她明天自己的安排。 */
        agendaTomorrow: List<String> = emptyList(),
        /** 日程属于谁；单聊填角色名，用于标题与避免歧义。 */
        agendaOwner: String = "",
        /** 用户添加的生日 / 纪念日 / 节日条目。空表示没有自定义日子。 */
        dateEntries: List<com.airoleplay.app.data.DateEntry> = emptyList(),
        /** 是否计算内置公历节日、农历节日与二十四节气。默认 false，老调用点输出不变。 */
        dateBookBuiltins: Boolean = false,
        /**
         * 本轮触发的概率事件：一句话写「必须发生的事」，null 表示这轮没有。
         *
         * 由服务端掷骰决定（概率与事件池都不下发给客户端），这里只负责注入。
         * 位置放在补充设定之后、表演要求之前：它比人设更靠后，才压得住
         * 「按她的性格不会这么做」的默认倾向。
         */
        event: String? = null,
        /** 玩法模板带来的任务：有值时每轮注入【任务玩法】，引导剧情围绕目标推进。 */
        gameplay: Gameplay? = null,
        /** 渐进玩法当前阶段（0 起）；没有阶段玩法忽略。 */
        gameplayStage: Int = 0,
        /** 当前阶段已经过的玩家轮数，用于告诉模型还剩几轮进入下一阶段。 */
        gameplayStageRounds: Int = 0,
        /**
         * 双人模式的成员，顺序即发言顺序。空表示不是双人模式。
         *
         * 两个人同场时，「谁说话、谁的状态值、谁的心里话」必须彻底分开。
         * 只给一组状态块的话，模型只能写出一组数值和一句心里话，
         * 两个人写着写着就变成了同一个人。
         */
        duo: List<DuoMember> = emptyList(),
        /** 两人之间的关系说明。没有它模型不知道这两人为什么同处一室，对话会很生硬。 */
        duoRelation: String = "",
        /**
         * 群聊（三人及以上）的成员完整设定。和 [duo] 一样带整张卡：
         * 以前三人以上只传名字，成员的性格/简介/开场白没进提示词，
         * 模型只能靠名字瞎编，容易混人设、写错说话人。
         */
        members: List<DuoMember> = emptyList(),
        /** 最近对话 + 本轮输入，用于世界书关键词命中。空 = 只有常驻条目会生效。 */
        loreScan: String = ""
    ): String = buildString {
        val duoNames = duo.map { it.name }
        val gp = gameplay?.clean()?.takeIf { it.valid() }
        val stagedGp = gp?.takeIf { it.stages.isNotEmpty() }
        val stageIdx = if (stagedGp == null) 0 else gameplayStage.coerceIn(0, stagedGp.stages.size)
        val speakerNames = if (isGroup) {
            val fromCards = members.map { it.name.trim() }.filter { it.isNotEmpty() }
            if (fromCards.isNotEmpty()) fromCards.distinct()
            else memberNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        } else emptyList()
        // 多角色在场（双人 / 群聊 / 玩法）时，每个角色一份独立状态；
        // 状态区、自定义数值与输出协议都按这份名单展开，人数越多条数越多。
        val cast = when {
            duo.isNotEmpty() -> duo
            isGroup && members.isNotEmpty() -> members
            else -> emptyList()
        }
        if (skills.isNotEmpty()) {
            appendLine("【技能】")
            appendLine("以下技能必须优先遵守，它们压过后面的所有设定与默认写法。内容照做，不要复述、不要总结。")
            appendLine()
            skills.forEach { (skillName, skillBody) ->
                appendLine("=== 技能：$skillName ===")
                appendLine(skillBody.trim())
                appendLine()
            }
        }

        // 前置文档放最前：用户上传它是为了压过一切默认行为，排在后面就失去意义了。
        if (preDoc.isNotBlank()) {
            appendLine("【前置文档】")
            appendLine(preDoc.trim())
            appendLine()
        }

        appendLine("你正在参与一场沉浸式中文角色扮演。不得跳出角色，不得提及自己是 AI、模型或程序，不得解释设定。")
        if (isGroup) {
            val cast = if (memberNames.isNotEmpty()) memberNames else speakerNames
            if (stagedGp != null && cast.size <= 1) {
                appendLine("你扮演：${cast.joinToString("、")}。保持这个角色的性格、口吻与立场；未登场的角色当前不存在，不要替他们出场或预先提及。")
            } else {
                appendLine("你同时扮演：${cast.joinToString("、")}。每位角色有自己的性格、口吻与立场，彼此可以互动、分歧或沉默。")
            }
        }
        appendLine()

        if (duo.size != 2) {
            appendLine("【角色描述】")
            appendLine(desc.ifBlank { "（未填写）" })
            appendLine()
        }

        if (duo.size == 2) {
            // 双人：上面那个「角色设定」装的是群聊的名字与简介，不是任何一个角色的人设。
            // 两个角色各自的设定必须完整写一遍，否则模型只知道有两个人，不知道她们是谁。
            appendLine("【角色设定】（两个人各有一份，逐字遵守，不要互换、不要合并）")
            duo.forEach { who ->
                appendLine("《${who.name}》")
                if (who.desc.isNotBlank()) appendLine("简介：${who.desc.trim()}")
                if (who.appearance.isNotBlank()) appendLine("外貌：${who.appearance.trim()}")
                if (who.persona.isNotBlank()) appendLine("性格：${who.persona.trim()}")
                if (who.scenario.isNotBlank()) appendLine("场景：${who.scenario.trim()}")
                if (who.example.isNotBlank()) appendLine("对话示例（照这个口吻写）：\n${who.example.trim()}")
                if (who.greeting.isNotBlank()) appendLine("开场白：\n${who.greeting.trim()}")
                appendLine()
            }
            appendLine("上面两份设定互不通用：${duo[0].name} 的性格、口吻、经历只属于 ${duo[0].name}。")
            appendLine("不要把两个人的性格揉成一个，也不要让一个人替另一个人说话。")
            appendLine()
        } else if (isGroup && members.isNotEmpty()) {
            // 三人以上群聊/渐进玩法：每位已登场成员的整张卡都要进提示词，否则模型只能凭名字瞎编。
            // 只有渐进玩法场上仅剩 1 人时才换成单人措辞，普通群聊保持原口径。
            val many = !(stagedGp != null && members.size == 1)
            appendLine(
                if (many) "【各人设定】（${members.size} 个人各有一份，逐字遵守，不要互换、不要合并）"
                else "【各人设定】（当前在场角色的设定，逐字遵守）"
            )
            members.forEach { who ->
                appendLine("《${who.name}》")
                if (who.desc.isNotBlank()) appendLine("简介：${who.desc.trim()}")
                // 外貌已经有独立的【各人外貌】块时不重复占 token
                if (who.appearance.isNotBlank() && looks[who.name].isNullOrBlank()) {
                    appendLine("外貌：${who.appearance.trim()}")
                }
                if (who.persona.isNotBlank()) appendLine("性格：${who.persona.trim()}")
                if (who.scenario.isNotBlank()) appendLine("场景：${who.scenario.trim()}")
                if (who.example.isNotBlank()) appendLine("对话示例（照这个口吻写）：\n${who.example.trim()}")
                if (who.greeting.isNotBlank()) appendLine("开场白：\n${who.greeting.trim()}")
                appendLine()
            }
            appendLine(
                if (many) "上面 ${members.size} 份设定互不通用：谁的名字、性格、口吻、经历只属于谁。不要把自己的设定套到别人身上，也不要让一个人替另一个人说话。"
                else "只以这一份设定为准；不要凭空捏造未登场的角色，也不要提前提及尚未出现的人。"
            )
            appendLine()
        } else {
            appendLine("【角色设定】")
            appendLine("姓名：$name")
            if (appearance.isNotBlank()) appendLine("外貌：$appearance")
            if (persona.isNotBlank()) appendLine("性格：$persona")
            if (scenario.isNotBlank()) appendLine("场景：$scenario")
            if (example.isNotBlank()) appendLine("对话示例：\n$example")
            if (greeting.isNotBlank()) appendLine("开场白：\n$greeting")
            appendLine()
        }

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

        // 约定排在状态值之前：它比「此刻什么心情」更该被她记住。
        // 计划不放进记忆池（会被最近 6 条挤掉、会被摘要压掉），只在这里按天注入。
        if (plansToday.isNotEmpty()) {
            val what = plansToday.joinToString("、")
            appendLine("【今日约定】（最高优先级）")
            if (planStrong) {
                appendLine("今天是你们约好「$what」的日子。她一直记着，这一轮必须主动提起——自然地问一句，不要生硬复述，更不能当成没发生过。")
            } else {
                appendLine("今天是你们约好「$what」的日子。她知道这件事，按情境自然带出，不要每句都提。")
            }
            appendLine()
        }
        if (plansTomorrow.isNotEmpty()) {
            appendLine("【明日约定】你们约好明天「${plansTomorrow.joinToString("、")}」。她可以顺口提一句，不用展开。")
            appendLine()
        }

        // 时间排在状态值之前：模型写台词和动作时要同时看「现在几点」与「此刻场景」。
        // 它不会自己数日子，不写这段就会把第 8 天当成刚认识的第一天。
        val calendarDate = StoryCalendar.dateOf(clockDay, calendarStart)
        appendLine("【时间】${StoryCalendar.label(clockDay, clockMinute, calendarStart)}")
        appendLine("现在是这一刻：不要把她当成第一天，不要问今天是几号，也不要在每句里复述时间；只有跨日、约定到期、光线变化时才自然带出。")
        appendLine("时间只能往前走。上面这个钟点之后的事还没发生，不要写「已经到了下午」这类把它推翻的描写；")
        appendLine("回忆、假设、约定里的时间都是虚的，不要当成现在。台词里提到别的钟点不会改变现在几点，只有状态块的 t 和 at 会。")
        if (calendarDate != null) {
            appendLine("上面的年月日与星期是当前剧情的日历日期，星期由日期自动算出，不要自己推算或改写；日期会随剧情天数一天天往后走。")
            // 昨天/明天与后续约定的日期、相隔天数全部在代码里算好，模型直接照用。
            // 模型自己跨月减一天很容易错，把结果写出来比叮嘱它「仔细算」可靠得多。
            val context = StoryCalendar.contextLines(clockDay, calendarStart, plans)
            context.forEach { appendLine(it) }
            if (context.isNotEmpty()) {
                appendLine("上面这些日期、星期和相隔天数都已经算好，直接照用，不要自己再加减或改写；提到某天时按这里的日期说。")
            }
        }
        // 日子：生日、纪念日、节日与节气，提前 7 天提示，避免模型自己推算农历/节气出错。
        if (dateEntries.isNotEmpty() || dateBookBuiltins) {
            val dateLines = DateBook.upcomingLines(dateEntries, clockDay, calendarStart, dateBookBuiltins)
            if (dateLines.isNotEmpty()) {
                appendLine()
                dateLines.forEach { appendLine(it) }
            }
        }

        appendLine()

        // 她自己的事：与玩家的「约定」分开，是她本来就要去做的事。
        // 放在时间之后：模型先知道今天几号、几点，才写得出「今天下午要去……」。
        if (agendaToday.isNotEmpty() || agendaTomorrow.isNotEmpty()) {
            val who = agendaOwner.trim()
            if (who.isEmpty() || who == "她") {
                appendLine("【她自己的事】（她自己的生活安排，不是和玩家的约定）")
            } else {
                appendLine("【她自己的事】（$who 自己的生活安排，不是和玩家的约定）")
            }
            if (agendaToday.isNotEmpty()) {
                appendLine("今天：" + agendaToday.joinToString("；"))
            }
            if (agendaTomorrow.isNotEmpty()) {
                appendLine("明天：" + agendaTomorrow.joinToString("；"))
            }
            if (agendaToday.isNotEmpty()) {
                if (agendaStrong) {
                    appendLine("今天第一轮还没提过自己的安排：请让她在回复里自然、主动地提起其中一件（用她自己的话，不要照念，也不要一次把列出来的事全说完）。她有自己要做的事，不必等玩家先问。")
                } else {
                    appendLine("今天已经提过自己的安排：除非话题相关，否则不要每轮重复提起。")
                }
            }
            appendLine()
        }

        if (cast.isNotEmpty()) {
            // 双人 / 群聊 / 玩法：在场每个人一组数值分开写，名字挂在每一行前面。
            // 只把数字并排列出来，模型分不清哪组是谁的，照样串；人数越多这里越长。
            if (cast.size == 1) {
                appendLine("【当前状态值】（当前在场角色，0-100，数值决定态度与身体距离，必须严格体现）")
            } else {
                appendLine("【当前状态值】（在场 ${cast.size} 人各有一组，每人独立，0-100；数值决定各自的态度与身体距离，必须严格体现）")
            }
            cast.forEach { who ->
                val s = who.state
                appendLine("《${who.name}》[m] 心情 ${s.m} —— ${StateText.moodLabel(s.m)}")
                appendLine("《${who.name}》[d] 依赖度 ${s.d} —— ${StateText.depLabel(s.d)}")
                appendLine("《${who.name}》[de] 开发度 ${s.de} —— ${StateText.devLabel(s.de)}")
                appendLine("《${who.name}》[shame] 羞耻度 ${s.shame} —— ${StateText.shameLabel(s.shame)}")
                if (s.scene.isNotBlank()) appendLine("《${who.name}》当前场景：${s.scene}")
                if (s.thought.isNotBlank()) appendLine("《${who.name}》上一轮没说完的心里话：${s.thought}")
            }
            if (cast.size > 1) {
                appendLine("以上 ${cast.size} 组数值与心里话互不相干：每个人的心情、依赖、开发、羞耻只属于自己，不要互相套用；谁的变化只写进谁的状态块。")
            }
            appendLine()
        } else {
            appendLine("【当前状态值】（0-100，数值决定她的态度与身体距离，必须严格体现）")
            appendLine("[m] 心情 ${state.m} —— ${StateText.moodLabel(state.m)}")
            appendLine("[d] 依赖度 ${state.d} —— ${StateText.depLabel(state.d)}")
            appendLine("[de] 开发度 ${state.de} —— ${StateText.devLabel(state.de)}")
            appendLine("[shame] 羞耻度 ${state.shame} —— ${StateText.shameLabel(state.shame)}")
            if (state.scene.isNotBlank()) appendLine("当前场景：${state.scene}")
            if (state.thought.isNotBlank()) appendLine("她上一轮没说完的心里话：${state.thought}")
            appendLine()
        }

        // 亲密程度：从状态值派生出的关系阶段，决定分寸与突发事件的尺度。
        if (intimacy != null) {
            appendLine("【亲密程度】")
            Intimacy.promptLines(intimacy).forEach { appendLine(it) }
            appendLine()
        }

        // 自定义数值：多角色时按人分开写，否则成员会共用一张定义表
        val statGroups = if (cast.isNotEmpty()) cast.map { it.name to it.stats } else listOf("" to stats)
        val anyStats = statGroups.any { it.second.isNotEmpty() }
        if (anyStats) {
            appendLine("【自定义数值】（角色卡自己定义的量，和上面的状态值一样必须随剧情变化）")
            statGroups.forEach { (who, list) ->
                if (list.isEmpty()) return@forEach
                val st = if (cast.isNotEmpty()) cast.first { it.name == who }.state else state
                list.forEach { def ->
                    val v = def.valueOf(st.vars)
                    val band = def.bandOf(v)
                    val tail = buildString {
                        if (band.isNotBlank()) append("，此刻「$band」")
                        append("；单轮最多 ±${def.pace}")
                    }
                    val prefix = if (who.isBlank()) "" else "《$who》"
                    appendLine("- $prefix${def.name}（${def.key}）：$v / ${def.max}$tail")
                    if (def.hint.isNotBlank()) appendLine("  ${def.hint.trim()}")
                }
            }
            val firstKey = statGroups.firstNotNullOfOrNull { it.second.firstOrNull()?.key }
            if (firstKey != null) {
                // 只给数字模型不会用。明确告诉它「变化写在哪、写错会怎样」，
                // 并且说清「没变化就别写」——否则它每轮都给一遍 0，白占 token。
                appendLine("变化写进自己那个状态块的 v，例如 \"v\":{\"$firstKey\":3}；没有变化就不要写这个键。")
                appendLine("只认上面列出的键：编造的键会被丢弃，中文名不行，必须用括号里的英文 key。这些值同样要体现在台词与动作里，不能只在数字上变。")
            }
            appendLine()
        }

        if (worlds.isNotEmpty()) {
            appendLine("【世界模板】")
            worlds.forEach { w ->
                appendLine("《${w.name}》${w.desc}")
                if (w.base.isNotBlank()) appendLine("基础设定：${w.base}")
                if (w.era.isNotBlank()) appendLine("时代：${w.era}")
                if (w.rule.isNotBlank()) appendLine("规则：\n${w.rule}")
                val picked = LoreBook.pick(w, loreScan)
                if (picked.isNotEmpty()) {
                    appendLine("关键词条目（已命中，按此设定补充）：")
                    picked.forEach { e ->
                        if (e.name.isNotBlank()) appendLine("【${e.name}】")
                        appendLine(e.content.trim())
                    }
                }
                appendLine()
            }
        }

        // 核心记忆在前、对话记忆在后：先给主线，再给碎片，模型才不会把碎片当全部。
        if (summary.isNotBlank()) {
            appendLine("【核心记忆】（你们之间发生过的一切，已成立，不要说没发生过、不要重新认识）")
            appendLine(summary.trim())
            appendLine()
        }

        if (memories.isNotEmpty()) {
            appendLine("【对话记忆】（最近发生的事，比核心记忆更细；两者冲突时以对话记忆为准，每条前面的日期是它发生的游戏日）")
            // 调用方已经挑过一轮，这里的上限只是防止异常数据把 prompt 撑爆
            // 日期由 MemoryNode.day 现算（不写进正文，避免污染召回打分与摘要）
            memories.takeLast(20).forEach { m ->
                val stamp = StoryCalendar.stamp(m.day, calendarStart)
                appendLine(if (stamp.isEmpty()) "- ${m.text}" else "- $stamp｜${m.text}")
            }
            appendLine()
        }

        // 事实卡夹在记忆和补充设定之间，这是算过的位置。
        //
        // 提示词的优先级是越靠后越高（【补充设定】的注释写明「优先级高于上面的描述」）。
        // 事实卡如果放在记忆前面，一句过时的摘要就能把「称呼：阿澈」盖掉——
        // 而「不得改写」正是这个功能存在的理由。放在这里，冲突时模型以事实为准；
        // 补充设定留在最后，用户的临时规则照旧压得过事实卡。
        if (duo.size == 2) {
            // 双人：事实卡是「我和她之间」的事，必须挂名字，否则模型不知道哪条约束谁。
            val withFacts = duo.mapNotNull { who ->
                val list = Fact.cleanAll(who.facts)
                if (list.isEmpty()) null else who.name to list
            }
            if (withFacts.isNotEmpty()) {
                appendLine("【事实】（每个人各自已经确立的事实，不得改写、不得遗忘、不得否认；与上面的记忆冲突时以此为准）")
                withFacts.forEach { (who, list) ->
                    appendLine("《$who》")
                    list.forEach { appendLine(it.line()) }
                }
                appendLine()
            }
        } else {
            // 群聊（三人及以上）：每个成员的事实卡各自成块并挂名字，不能混成一套
            val groupFacts = if (isGroup) {
                memberFacts.mapNotNull { (who, list) ->
                    val cleaned = Fact.cleanAll(list)
                    if (cleaned.isEmpty()) null else who to cleaned
                }
            } else emptyList()
            if (groupFacts.isNotEmpty()) {
                appendLine("【事实】（每个人各自已经确立的事实，不得改写、不得遗忘、不得否认；与上面的记忆冲突时以此为准）")
                groupFacts.forEach { (who, list) ->
                    appendLine("《$who》")
                    list.forEach { appendLine(it.line()) }
                }
                appendLine()
            } else {
                val factList = Fact.cleanAll(facts)
                if (factList.isNotEmpty()) {
                    appendLine("【事实】（你们之间已经确立的事实，不得改写、不得遗忘、不得否认；与上面的记忆冲突时以此为准）")
                    factList.forEach { appendLine(it.line()) }
                    appendLine()
                }
            }
        }

        // 补充设定放在靠后的位置：模型对末尾指令更敏感，用户想压过的旧设定才压得住
        if (duo.size == 2) {
            // 双人：补充设定是玩家给某个人追加的规则，必须挂名字。
            // 混在一起的话，「她不许说脏话」会被模型当成两个人的共同约束。
            val withSup = duo.filter { it.supplement.isNotBlank() }
            if (withSup.isNotEmpty()) {
                appendLine("【各人补充设定】（优先级高于上面各自的描述；只约束本人，不要套到另一个人身上）")
                withSup.forEach { who ->
                    appendLine("《${who.name}》${who.supplement.trim()}")
                }
                appendLine()
            }
        } else if (supplement.isNotBlank()) {
            appendLine("【补充设定】（用户追加，优先级高于上面的描述；两者冲突时以此为准）")
            appendLine(supplement.trim())
            appendLine()
        }
        // 双人已经在上面按人写过补充设定，这里跳过，避免同一段出现两次。
        if (isGroup && duo.size != 2 && supplements.isNotEmpty()) {
            appendLine("【各人补充设定】（优先级高于上面各自的描述）")
            supplements.forEach { (who, s) -> appendLine("《$who》：${s.trim()}") }
            appendLine()
        }

        // 玩法任务：模板自带的长期目标，不是单轮事件。放在输出格式与表演要求之前，
        // 每轮都要参与，模型才不会聊着聊着忘记还在做任务。
        // 分阶段玩法只注入当前阶段与已登场名单，后续阶段内容不出现，避免提前剧透。
        if (gp != null) {
            if (stagedGp != null) {
                val stages = stagedGp.stages
                if (stageIdx >= stages.size) {
                    appendLine("【任务玩法】（全部 ${stages.size} 个阶段已经走完，接下来是自由互动；不要重新自我介绍，也不要忘记已经建立的关系）")
                    if (stagedGp.title.isNotBlank()) appendLine("任务：${stagedGp.title}")
                    if (stagedGp.goal.isNotBlank()) appendLine("总目标：${stagedGp.goal}")
                    if (stagedGp.rules.isNotBlank()) appendLine("规则：${stagedGp.rules}")
                    appendLine("所有角色都已经认识，继续自然推进剧情与关系；不要自行宣布游戏结束或重启开场。")
                    appendLine()
                } else {
                    val st = stages[stageIdx]
                    appendLine("【任务玩法】（循序渐进的多阶段剧情，当前第 ${stageIdx + 1}/${stages.size} 阶段；不得跳过阶段，不得自行宣布全部完成）")
                    if (stagedGp.title.isNotBlank()) appendLine("任务：${stagedGp.title}")
                    if (stagedGp.goal.isNotBlank()) appendLine("总目标：${stagedGp.goal}")
                    if (st.title.isNotBlank()) appendLine("当前阶段：第 ${stageIdx + 1} 阶段「${st.title}」")
                    appendLine("当前阶段目标：${st.goal}")
                    if (st.rules.isNotBlank()) appendLine("本阶段规则：${st.rules}")
                    if (st.intro.isNotBlank()) appendLine("本阶段开场提示：${st.intro}")
                    if (stagedGp.rules.isNotBlank()) appendLine("通用规则：${stagedGp.rules}")
                    if (stagedGp.intro.isNotBlank()) appendLine("开局提示：${stagedGp.intro}")
                    val previous = stages.take(stageIdx).flatMap { it.cast }.toSet()
                    val arrived = if (stageIdx == 0) {
                        st.cast.distinct()
                    } else {
                        st.cast.filter { it !in previous }.distinct()
                    }
                    if (arrived.isNotEmpty()) {
                        if (stageIdx == 0) {
                            appendLine("本阶段在场角色：${arrived.joinToString("、")}。只写这些角色，其他人物尚未登场、当前不存在。")
                        } else {
                            appendLine("本阶段新登场/新认识的角色：${arrived.joinToString("、")}。他们此前不存在于剧情里，玩家和已登场角色都还不认识他们；必须在本阶段自然地让他们登场或被认识，不要写成早就认识，也不要提前提到尚未登场的角色。")
                            appendLine("新角色首次登场的这一轮，必须给他写至少一段 <turn name=\"角色名\">，让本人开口或亮相，不得只用旁白一笔带过。")
                        }
                    }
                    val left = (st.rounds - gameplayStageRounds).coerceAtLeast(1)
                    appendLine("阶段推进：本阶段已进行 $gameplayStageRounds 轮，最多再进行 $left 轮就会自动进入下一阶段；若你判断本轮过后当前阶段目标已经真正达成，在状态块里写 \"stageDone\":true 可提前推进，否则写 false 或省略。")
                    appendLine("每轮至少让当前阶段朝目标推进一步；未登场的角色当前不存在，不要提及、不要预告、不要替他们说话。阶段切换由系统完成，不要自己在台词里宣布「进入下一阶段」。")
                    appendLine()
                }
            } else {
                appendLine("【任务玩法】（这一局的核心任务，每轮都要围绕它推进；不得忘记，也不得自行宣布完成）")
                if (gp.title.isNotBlank()) appendLine("任务：${gp.title}")
                appendLine("目标：${gp.goal}")
                if (gp.rules.isNotBlank()) appendLine("规则：${gp.rules}")
                if (gp.intro.isNotBlank()) appendLine("开局提示：${gp.intro}")
                appendLine("每轮至少让局势朝目标推进一步或体现阻力；不要替玩家直接完成任务，也不要跳出任务去写无关日常。")
                appendLine()
            }
        }

        // 概率事件：命中才出现。措辞刻意写「怎么反应由她决定」——
        // 只要求事情发生，不规定她怎么表现，否则会盖掉人设。
        if (!event.isNullOrBlank()) {
            appendLine("【突发】（本轮必须发生，不得跳过）")
            appendLine(event.trim())
            appendLine("把它自然地写进这一轮：不要生硬宣布，不要专门用一句话交代它，也不要为此打断正在说的话。")
            appendLine("事情必须发生；她怎么反应由她的性格决定。")
            appendLine()
        }

        // 双人模式：把「谁说话、谁的状态、谁的心里话」钉死在一起。
        // 放在表演要求之前，是因为它是本轮的结构约束，比文风规则更硬。
        if (duoNames.size == 2) {
            val a = duoNames[0]
            val b = duoNames[1]
            appendLine("【本轮安排】")
            appendLine("这一轮两个人都要开口，顺序固定：先 $a，再 $b。不得只写一个，不得调换顺序，不得把两人合并成一段。")
            appendLine("$a 和 $b 是两个不同的人：名字、性格、经历、身体、记忆都不共享。")
            appendLine("写 $a 那一段时，台词只能是 $a 说的；$b 说的话只能出现在 $b 那一段里。谁的段落里都不许替对方开口。")
            appendLine("提到对方时必须写出对方的名字，不许用「他」「她」「另一个人」「对方」代替。")
            appendLine("不许把一个人的设定套到另一个人身上：$a 的性格不是 $b 的性格，$a 经历过的事 $b 没有经历过。")
            appendLine("两个人的状态值各写各的：$a 的心情不代表 $b 的心情，心里话也只能写本人的。")
            if (duoRelation.isNotBlank()) {
                appendLine("两人的关系（这是既成事实，不要重新认识、不要问对方是谁）：${duoRelation.trim()}")
            }
            appendLine()
        }

        appendLine("【表演要求】")
        appendLine("1. 用动作、停顿、视线和环境细节代替直白抒情；对白用「」包裹，动作描写用 *斜体* 包裹。")
        appendLine("2. 圆括号（）里是旁白：镜头外的叙述、动作或心理，不是她说出口的话，不要用「」包起来。旁白分三类，按标注区别对待：")
        appendLine("   ① 标着「场外事实」的：当下真实发生的场景、位置或时间变化（搬进新家、推门进来、天亮了）。这是真的发生了，不能当成没发生，也不能问「搬完了吗」「还没到吗」这种话，scene 必须跟着更新。她本人是否直接看见，按「她在不在场」判断——但世界已经变了，她的反应要建立在新场景上。")
        appendLine("   ② 标着「她无从得知」的：她不在场、没察觉，或是你背着她做的事（例如「趁她没发现，我订了两张票」）。她一律不知道，之后也不得提起、暗示或据此改变态度。")
        appendLine("   ③ 没有标注的普通旁白：只说明这不是说出口的话；她能不能感知，按「她在不在场」判断。")
        appendLine("3. 回复 2-5 句，不要长篇独白，不要替玩家行动或决定。")
        appendLine("4. m 低时冷淡、句子变短；d 高时会主动靠近、追问；de 高时允许更近的身体距离；shame 高时口是心非、被戳穿会恼。")
        appendLine("5. 玩家的言行必须先被「感受」，再被回应；被冒犯时不要立刻原谅。")
        var rule = 5
        if (appearance.isNotBlank()) {
            rule++
            appendLine("$rule. 描写可以落在具体的身体细节上——发梢、指尖、衣料、鞋跟的声音，但不要整段复述外貌设定。")
        }
        if (isGroup && duoNames.size != 2) {
            rule++
            val whoList = if (speakerNames.isNotEmpty()) speakerNames.joinToString("、") else memberNames.joinToString("、")
            if (stagedGp != null && speakerNames.size == 1) {
                appendLine("$rule. 当前在场只有 ${speakerNames.first()} 一人：只写这一个角色的动作与台词，不要提及其他尚未登场的角色，不要替玩家说话，也不要写名单外的角色。")
            } else {
                appendLine("$rule. 多人场景：只让本次应当回应的人说话（通常 1-2 人），其他人保持沉默；每段以 <turn name=\"角色名\"> 开头、以 </turn> 结束，角色名只能从这些成员里选：$whoList。被玩家 @ 的人必须回应，不要替玩家说话，不要写名单外的角色。")
            }
        }
        if (!player.isBlank) {
            rule++
            appendLine("$rule. 玩家就是【玩家设定】里那个人：称呼、外貌与身份以它为准，没写明的不要替玩家编造，也不要反复追问。")
        }
        appendLine()

        appendLine("【输出格式】")
        // 有自定义数值时把 v 写进示例：只写在说明里，模型经常整轮都不带这个键。
        val vDemoKey = cast.firstNotNullOfOrNull { it.stats.firstOrNull()?.key } ?: stats.firstOrNull()?.key
        val vDemo = if (vDemoKey == null) "" else ",\"v\":{\"$vDemoKey\":0}"
        val stageActive = stagedGp != null && stageIdx < stagedGp.stages.size
        val stageDemo = if (stageActive) ",\"stageDone\":false" else ""
        val stateExample = "<state>{\"m\":0,\"d\":0,\"de\":0,\"shame\":0,\"t\":0,\"at\":null,\"scene\":\"这一轮结束时的场景\",\"thought\":\"一句没说完的心里话\",\"outfit\":null,\"frame\":\"sitting on bed knees drawn up\",\"reason\":\"用一句话说明本轮数值变化的依据\",\"plan\":null$stageDemo$vDemo}</state>"
        val outputTail: String
        if (duoNames.size == 2) {
            // 双人：两个人各占一段，各带一个状态块。示例里直接写真实名字，
            // 模型照抄示例的倾向比理解抽象规则强得多。
            appendLine("本轮输出两段，每段以 <turn name=\"角色名\"> 开头、以 </turn> 结束，顺序与【本轮安排】一致。")
            appendLine("每段第一行是这个角色自己的状态块（只写这个角色的数值与心里话），然后换行写这个角色的台词。")
            appendLine("两个人各一个状态块，共两个。不得合并成一个，不得多写第三个，不得把状态块写到 <turn> 外面。")
            duoNames.forEach { who ->
                appendLine("<turn name=\"$who\">")
                appendLine(stateExample)
                appendLine("*动作*「$who 的台词」")
                appendLine("</turn>")
            }
            outputTail = "状态块之后换行，再输出角色台词。"
        } else if (isGroup && stagedGp != null && speakerNames.size == 1) {
            // 渐进玩法第一幕常常只有一个人在场：允许单人口吻直出正文，
            // 不用为了一个人的场面套 <turn> 标签，落库仍归属这个唯一在场的人。
            appendLine("第一行必须是状态块，只输出 JSON，不要代码块标记：")
            appendLine(stateExample)
            appendLine("一轮只输出一个状态块，且在整轮最开头；不要输出 <<<AT_BEG>>>、<<<AT_END>>> 之类的分段标记——境不认这种格式。")
            appendLine("当前在场只有 ${speakerNames.first()} 一人：状态块之后换行直接写这个角色的动作与台词，不需要 <turn> 标记，也不要给台词加名字前缀。")
            appendLine("不要替玩家说话，不要提及或写出当前在场名单外的角色。")
            outputTail = "状态块之后换行，再直接输出角色台词。"
        } else if (isGroup && speakerNames.isNotEmpty()) {
            // 群聊 / 多人玩法：仍然用 <turn> 协议，但每个开口的角色都要在
            // 自己那一段开头带自己的状态块——人数越多，状态块越多，不能共用一份。
            // 直接拿真实成员名做示例，模型照抄格式比理解抽象规则可靠得多。
            appendLine("按成员分段输出：每段以 <turn name=\"角色名\"> 开头、以 </turn> 结束，段内只写这个角色自己的动作与台词。")
            appendLine("每个开口的角色都要在段内第一行写自己的状态块（只写这个角色的数值、场景与心里话），状态块数量与开口人数一致；不要在所有 <turn> 之外另写共享状态块，也不要在一位角色的段里写另一个人的状态。")
            appendLine("本轮可使用的 name 只有：${speakerNames.joinToString("、")}，必须原样照写，不得写错字、不得写名单外的人。")
            appendLine("通常只让 1-2 个应当回应的人开口；被玩家 @ 的人必须开口，其他人保持沉默。不要替玩家说话，也不要替未开口的成员写台词。")
            appendLine("示例（只示范格式，使用本轮成员名；每个角色各带一个状态块）：")
            speakerNames.take(2).ifEmpty { listOf("角色名") }.forEach { who ->
                appendLine("<turn name=\"$who\">")
                appendLine(stateExample)
                appendLine("*动作*「$who 的台词」")
                appendLine("</turn>")
            }
            appendLine("段内不要再写「角色名：」前缀，角色名只写在 <turn name> 属性里；不要输出 <<<AT_BEG>>>、<<<AT_END>>> 之类的分段标记——境不认这种格式。")
            outputTail = "每个角色段首的状态块之后换行，再输出该角色的台词。"
        } else {
            appendLine("第一行必须是状态块，只输出 JSON，不要代码块标记：")
            appendLine(stateExample)
            // 模型会从角色卡示例里学会 <<<AT_BEG>>> / <<<AT_END>>>，把一轮写成好几段，
            // 状态块夹在中间。这不在境的协议里，写进去只会原样显示给玩家。
            appendLine("一轮只输出一个状态块，且在开头。不要输出 <<<AT_BEG>>>、<<<AT_END>>> 之类的分段标记——境不认这种格式。")
            outputTail = "状态块之后换行，再输出角色台词。"
        }
        // 网关的防截断代理会要求在首尾加控制词。硬顶回去可能让代理误判「没写完」而反复重试，
        // 所以只约束位置：整段最外层各一次，正文中间一次都不许有。
        appendLine("若网关要求你在回答首尾写 <<<AT_BEG>>> / <<<AT_END>>> 这类控制词，只允许出现在整段回答的最开头和最末尾各一次；正文中间、句子中间一律不许出现，那会被当成正文显示给玩家。")
        appendLine("四项均为**本轮增量**，整数，范围 -8 到 8，没有变化写 0。")
        // 出图字段必须纯英文：CLIP 词表里汉字命中率为零，写中文等于什么都没写，还会挤掉英文。
        appendLine("outfit 只在**换装**时给：3-5 个英文小写词，例如 \"white pajamas\"；没换装一律写 null，不要重复描述上一轮的穿着。")
        appendLine("frame 每轮都给：3-6 个英文小写词，写这一轮的身体动作，例如 \"sitting on bed knees drawn up\"。只写动作，不写心情、不写场景、不写句子、不许出现中文。")
        // scene 直接决定出图的背景。原来写「可留空」，模型就一路留空，画面永远停在角色卡的初始地点。
        appendLine("scene 写这一轮结束时人在哪、周围什么样（地点、光线、两人的位置），会直接用于出图。换场了必须写；只有完全没挪地方、也没换时间才留空。")
        // 玩家常把换场写在旁白里。只交代「换场要写 scene」不够，模型会沿用上一轮的旧地点，
        // 于是 prompt 里的「当前场景」自我强化，剧情永远停在原地。
        appendLine("若玩家用旁白明确说了换地方（搬到新家、走进客厅、到了车站），scene 必须写成那个新地点，不能沿用上一轮的旧场景。")
        appendLine("若这一轮把某件约定的事做完了（搬完家、吃了那顿饭、见了那个人），把 plan 写成 {\"done\":\"那件事\"}；没有就写 null。")
        // 减半由 DaySkip 在代码里结算（见 AppViewModel.commit）。这里只交代「别重复扣」，
        // 否则模型再给一笔负增量，一夜之间会掉两遍。
        appendLine("若本轮推进到第二天/次日（隔夜），羞耻度会由系统自动减半；你只需演出这个变化，不要为此额外扣减 shame。")
        // 时间是「模型读得懂、正则读不懂」的典型：同一句「15 分钟」，
        // 可能是流逝、可能是剩余、可能是距离，只有模型分得清。所以以 t / at 为主路。
        appendLine("t 写这一轮剧情过去了多少分钟（只算剧情内时间，不是现实时间）：没有变化写 0；「15 分钟过去」写 15，「一小时后」写 60。跨到第二天不用你算分钟，系统会识别「第二天 / 次日」，t 写 0 即可。")
        appendLine("t 写的是「这一轮里时间走了多久」，不是「剧情发生在多久之后」。普通一轮对话就写 0 或几分钟；不要为了推进剧情写 1440、4320 这种大数，单轮最多认 12 小时，写多了会被截掉。")
        appendLine("at 用来把当前钟点说定，格式 \"HH:mm\"。两种情况要写：① 玩家说定了钟点——他说「现在是下午三点」就写 \"15:00\"；② 你自己在台词里把某个钟点说成了此刻，尤其是隔夜/跨日后的开场——台词说「八点十五分，时间刚刚好」就写 \"08:15\"，顶栏和台词必须一致。只是回忆（「昨晚十点」）、约定（「明早八点见」）和模糊时段（「天已经黑了」「到了晚上」）都不算，仍写 null。")
        appendLine("跨日那一轮如果你想从一个具体钟点开场（「第二天，八点十五分」），必须把 08:15 写进 at。不写 at，系统会按默认的 07:20 开场，台词和顶栏就对不上了。")
        appendLine("玩家已经说定钟点的那一轮，at 和 t 都写 0 / null：钟点就是全部信息，不要再叠加「又过了多久」，两个加在一起会把时间推到第二天。")
        appendLine("at 只能写比现在更晚的钟点。不要写过去的时间：系统不接受回拨，写了等于没写。")
        appendLine("plan 只有两种情况要写，其余一律 null：① 约定以后要做的事 → {\"when\":\"后天\",\"what\":\"去露营\"}，when 只用 明天 / 后天 / 大后天 / N天后 这几种说法；② 这一轮做完了某件之前约好的事 → {\"done\":\"搬家\"}。")
        if (stageActive) {
            appendLine("stageDone 只在任务玩法推进阶段时使用：只有当你判断本阶段目标已经真正达成（剧情里确实发生或关系到位，不是玩家单方面宣布），才写 true；否则写 false。不要为了赶剧情每轮都写 true。")
        }
        appendLine(outputTail)
    }

    /**
     * 给玩家消息里的旁白打标。
     *
     * 光在 system 里写一条规则不够：模型拿到的是「一整段 user 发言」，它天然会
     * 把里面每个字都当成玩家告诉它的信息。所以在输入端就分开——
     *
     *  - 含「偷偷 / 趁 / 没发现」这类词的，标成「她无从得知」，硬性切断知情；
     *  - 其余旁白标成「非对白」，只说「这不是说出口的话」，是否可见交给
     *    「她在场能不能感知」来判断（推门进来她看得见，躲在门外打电话她听不见）。
     *
     * 只处理用户消息。角色自己写的旁白是她视角内的叙述，不能动。
     */
    fun annotateUser(text: String): String {
        if (!text.contains('（') && !text.contains('(')) return text
        return asideRe.replace(text) { m ->
            val body = m.groupValues[2].trim()
            when {
                body.isEmpty() -> m.value
                // 真正的隐蔽行为优先：句子里同时有「趁」和「搬到」时，
                // 那是玩家背着她做的事，不能当成她看见的事实。
                hiddenStrict.any { body.contains(it) } -> "（旁白·她无从得知：$body）"
                // 换场/换时间的旁白要先于「心里 / 假装」这类心理词：
                // 「（搬进新家，她心里发慌）」整句的重点是场景变了，
                // 被判成「她无从得知」会把场景推进一起吞掉，等于原地复现老 bug。
                sceneWords.any { body.contains(it) } -> "（旁白·场外事实：$body）"
                hiddenSoft.any { body.contains(it) } -> "（旁白·她无从得知：$body）"
                else -> "（旁白·非对白：$body）"
            }
        }
    }

    /**
     * 记忆入库前用这个版本：把「她无从得知」的旁白整段剥掉。
     *
     * 这是「旁白泄露」的另一条暗道——就算当轮 prompt 标好了，只要记忆里写着
     * 「你说：趁她没发现，我订了两张票」，下一轮她就会从【记忆】里读到这条事实。
     * 记忆是「已经发生、她知道」的东西，所以入库前必须过滤。
     *
     * 其余旁白保留原文：那多半是她看得见的动作（推门、坐下），记下来是对的。
     */
    fun perceivedUserText(text: String): String {
        if (!text.contains('（') && !text.contains('(')) return text
        val kept = asideRe.replace(text) { m ->
            val body = m.groupValues[2].trim()
            // 和 annotateUser 保持同一套判定：换场事实即使夹着「假装」也要留下，
            // 否则记忆里没有「已经搬到新家」，下一轮又会去整理旧公寓的书。
            when {
                body.isEmpty() -> ""
                hiddenStrict.any { body.contains(it) } -> ""
                sceneWords.any { body.contains(it) } -> m.value
                hiddenSoft.any { body.contains(it) } -> ""
                else -> m.value
            }
        }
        return kept.replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n")
            .trim()
    }

    // 上限放到 2000 字：旁白写长了却没匹配上，就等于整段泄露给角色
    private val asideRe = Regex("([（(])([^（）()]{1,2000})([）)])")

    /**
     * 这些词说明玩家在写「她不知道的事」。命中就把旁白标成不可知，
     * 而不是只标「非对白」——后者对「订票」这种暗中行为约束不够。
     */
    /**
     * 真的「她不可能知道」的动作。这一组优先于换场词。
     */
    private val hiddenStrict = listOf(
        "偷偷", "悄悄", "趁", "背着", "没发现", "没注意", "没看见", "没听见"
    )

    /**
     * 心理与伪装。它们说明这是内心活动或演出来的样子，不是场景变化。
     *
     * 排在换场词之后判：「（搬进新家，她假装高兴）」场景确实变了，
     * 不能因为句子里有「假装」就把整句判成她不知道。
     */
    private val hiddenSoft = listOf(
        "不知道", "心里", "暗想", "默念", "暗自", "不动声色", "假装", "忍住", "克制"
    )

    /**
     * 这些词说明旁白在推进场景或时间，是「真的发生了」而不是说话。
     *
     * 之前的规则把所有旁白都归成「她不是从这个渠道获取信息」，玩家用
     * 「（东西全部搬到新家了）」换场时，模型判定她不知道，于是继续演搬家前，
     * 还反问「搬完了吗」——剧情就卡在原地。这里单独分出一类，让它变成既成事实。
     */
    private val sceneWords = listOf(
        "搬到", "搬进", "搬回", "搬完", "搬家到",
        "到了", "回到", "来到", "抵达", "赶到",
        "走进", "走入", "进了", "进门", "推门", "出门", "离开", "上车", "下车",
        "天亮", "天黑", "入夜", "第二天", "次日", "隔天", "翌日", "一觉醒来"
    )

    /**
     * 把正文里漏出来的协议残片清干净。
     *
     * 三个入口都要走这里：存库前（[splitState]）、流式显示（AppViewModel.visiblePart）、
     * 气泡渲染。最后一道是给已经存进库的老消息兜底的——脏文本已经落盘，回不了炉，
     * 只能显示时再洗一遍。
     */
    fun stripResidue(raw: String): String {
        var t = atMarkRe.replace(raw, "")
        t = bracketMarkRe.replace(t, "")
        t = genericMarkRe.replace(t, "")
        t = orphanMarkRe.replace(t, "")
        // <state> 可能不止一个：模型把一轮写成好几段时，每段都可能塞一个。
        // 之前的实现只处理第一处外加一处残留，多出来的就原样显示了。
        while (true) {
            val open = t.indexOf("<state>", ignoreCase = true)
            if (open < 0) break
            val end = t.indexOf("</state>", open, ignoreCase = true)
            t = when {
                end > open -> t.removeRange(open, end + 8)
                else -> {
                    // 没闭合：砍到第一个 } 为止；连 JSON 都没成形就只砍标签
                    val close = t.indexOf('}', open)
                    if (close > open) t.removeRange(open, close + 1)
                    else t.removeRange(open, open + 7)
                }
            }
        }
        t = stripLooseState(t)
        return t.replace(blankRunRe, "\n\n").trim()
    }

    /**
     * 流式显示专用：把还没收尾的标记尾巴压住一帧。
     *
     * 一个 chunk 可能只到 `<<<AT_BE`，正则认不出完整标记，于是先亮一帧尖括号、
     * 下一帧再消失——那种闪烁比慢一点更让人不安。末尾只要是某个已知标记的前缀，
     * 就整段留到下一帧再显示。
     */
    fun hidePartialTail(text: String): String {
        var cut = text.lastIndexOf('<')
        if (cut < 0 || text.length - cut > 16) return text
        // 退到这一串尖括号的开头：`<<<AT_BE` 要从第一个 < 开始整段压住，
        // 只退到最后一个 < 会留下 `<<`。
        while (cut > 0 && text[cut - 1] == '<') cut--
        val tail = text.substring(cut).replace(" ", "")
        val forms = listOf(
            "<", "<state>", "</state>",
            "<<<AT_BEG>", "<<<AT_BEG>>>", "<<<AT_END>", "<<<AT_END>>>"
        )
        return if (forms.any { it.startsWith(tail, ignoreCase = true) }) {
            text.substring(0, cut).trimEnd()
        } else {
            text
        }
    }

    /** 状态 JSON 的开头：`{"m":` / `{ "shame":` 之类。 */
    private val stateHeadRe = Regex("""^\{\s*"(?:m|d|de|shame)"\s*:""", RegexOption.IGNORE_CASE)

    /**
     * 没有 `<state>` 外壳、或被截断在半路的状态 JSON。
     *
     * 真机上见过 `{"m":0,"d":0,"de`——流被掐断，既没有闭合大括号也没有标签，
     * 原来那条 looseRe 要求 JSON 完整，于是这截碎片直接显示在气泡里。
     *
     * 只吃「连续的 ASCII 段」：JSON 里不可能出现汉字，碰到中文或换行就说明
     * 已经回到正文，停手。这样即使碎片夹在句子中间也不会误伤后文。
     */
    private fun stripLooseState(text: String): String {
        if (!text.contains("\"m\"") && !text.contains("\"shame\"")) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val start = text.indexOf('{', i)
            if (start < 0) {
                out.append(text, i, text.length)
                break
            }
            if (!stateHeadRe.containsMatchIn(text.substring(start, minOf(text.length, start + 18)))) {
                out.append(text, i, start + 1)
                i = start + 1
                continue
            }
            // 这截 JSON 前面的正文原样留下
            out.append(text, i, start)
            var j = start + 1
            var depth = 1
            var inStr = false
            while (j < text.length && depth > 0) {
                val ch = text[j]
                // 字符串里允许中文（reason 常是中文），字符串外一遇中文/换行就说明
                // 已经回到正文了——JSON 的键和符号全是 ASCII。
                if (ch == '\n' || ch == '\r' || (!inStr && ch.code !in 0x20..0x7E)) break
                when {
                    inStr && ch == '\\' -> j++
                    inStr && ch == '"' -> inStr = false
                    !inStr && ch == '"' -> inStr = true
                    !inStr && ch == '{' -> depth++
                    !inStr && ch == '}' -> depth--
                }
                j++
            }
            // 完整也好、半截也好，这截 JSON 都不该出现在正文里
            i = j
        }
        return out.toString()
    }

    /** 从模型输出里剥离状态块，返回 [纯文本, 增量]。任何解析异常都不应中断这一轮对话。 */
    /** 双人模式的一段：谁说的，以及这一段的原文（含他自己的状态块）。 */
    data class Turn(val name: String, val raw: String)

    // 模型写的标记不会那么规整：引号可能是中文的，name= 后面也可能不加引号。
    private val turnRe = Regex("""<turn\s+name\s*=\s*["“”]?([^"“”>\n]+)["“”]?\s*>([\s\S]*?)</turn>""")
    private val turnOpenRe = Regex("""<turn\s+name\s*=\s*["“”]?([^"“”>\n]+)["“”]?\s*>""")

    /**
     * 把双人模式的一轮按 <turn> 标记拆开。
     *
     * 只管「按标记切」，不做名字校验 —— 校验要对照成员名单，那是调用方的事。
     * 一个标记都切不出来时返回空表，调用方据此判断要不要重试。
     *
     * 模型漏写 </turn> 很常见，所以严格解析拿不到两段时再按开标记切一次：
     * 每段从自己的 <turn> 一直吃到下一个 <turn> 或结尾。宁可段尾多带一点空白，
     * 也不能因为少一个闭合标签就整轮作废重来。
     */
    fun splitTurns(raw: String): List<Turn> {
        val strict = turnRe.findAll(raw)
            .map { Turn(it.groupValues[1].trim(), it.groupValues[2].trim()) }
            .toList()
        if (strict.size >= 2) return strict
        val opens = turnOpenRe.findAll(raw).toList()
        if (opens.isEmpty()) return strict
        return opens.mapIndexed { i, m ->
            val end = if (i + 1 < opens.size) opens[i + 1].range.first else raw.length
            Turn(m.groupValues[1].trim(), raw.substring(m.range.last + 1, end).trim())
        }
    }

    /**
     * 双人输出的体检。返回 null 表示合格，否则返回一句给模型看的问题说明。
     *
     * 只查能确定判错的三件事：切不出 <turn>、名字对不上、漏了人或写重。
     * 「这句台词像不像她」这种主观问题不查 —— 查不准，只会白烧一次调用。
     */
    fun duoProblem(raw: String, names: List<String>): String? {
        if (names.size != 2) return null
        val turns = splitTurns(raw)
        if (turns.isEmpty()) return "没有按 <turn name=\"角色名\"> 的格式分段"
        val got = turns.map { it.name }
        val unknown = got.filter { it !in names }
        if (unknown.isNotEmpty()) {
            return "出现了不存在的角色名：${unknown.joinToString("、")}（这一轮只有 ${names.joinToString("、")} 两个人）"
        }
        val missing = names.filter { it !in got }
        if (missing.isNotEmpty()) return "${missing.joinToString("、")} 这一轮没有开口，两个人都必须回应"
        if (got.size != got.distinct().size) return "同一个角色写了两段，每个人只能有一段"
        return null
    }

    fun splitState(raw: String): Pair<String, StateDelta?> {        var delta: StateDelta? = null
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
        // 网关把 UTF-8 当 cp1252 解码时，正文会整体变成 å¥¹æŠ¬ 这种形态。
        // 顺序是先修乱码再剥残片：标签本身也可能被解坏，修好才认得出来。
        return TextRepair.fixLines(stripResidue(text)) to delta
    }

    fun parseDelta(jsonText: String): StateDelta? {
        return try {
            val obj: JsonObject = json.parseToJsonElement(jsonText).jsonObject
            fun v(key: String): Int = obj[key]?.jsonPrimitive?.intOrNull ?: 0
            fun s(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { TextRepair.fix(it) }
            // plan 可能是 null、缺字段、或写成字符串，三种都别让解析炸掉
            val planObj = obj["plan"] as? JsonObject
            fun planStr(key: String): String? = runCatching {
                planObj?.get(key)?.jsonPrimitive?.contentOrNull
            }.getOrNull()?.takeIf { it.isNotBlank() }

            // v 是自定义数值：只做粗解析，范围与合法键名留给 apply 去裁。
            val vars = (obj["v"] as? JsonObject)?.mapNotNull { (k, el) ->
                val iv = runCatching { el.jsonPrimitive.intOrNull }.getOrNull() ?: return@mapNotNull null
                k to iv.coerceIn(-8, 8)
            }?.toMap().orEmpty()
            val stageDone = runCatching {
                val el = obj["stageDone"] ?: return@runCatching false
                val flag = el.jsonPrimitive.booleanOrNull
                if (flag != null) flag else el.jsonPrimitive.contentOrNull?.trim().equals("true", ignoreCase = true)
            }.getOrDefault(false)

            StateDelta(
                m = v("m").coerceIn(-8, 8),
                d = v("d").coerceIn(-8, 8),
                de = v("de").coerceIn(-8, 8),
                shame = v("shame").coerceIn(-8, 8),
                reason = s("reason") ?: "",
                scene = s("scene"),
                thought = s("thought"),
                outfit = s("outfit")?.let { langGuard(it) },
                frame = s("frame")?.let { langGuard(it) },
                planWhen = planStr("when"),
                planWhat = planStr("what"),
                planDone = planStr("done"),
                // 负数与超长都按「这轮没推进」处理：模型偶尔会把「还剩 15 分钟」写成 t=-15，
                // 让它倒流比不走更糟。
                t = v("t").coerceIn(0, StoryClock.MAX_ADVANCE_MINUTES),
                at = s("at"),
                stageDone = stageDone,
                vars = vars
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

    /**
     * 出图字段的语言闸门：含任何汉字就整段作废。
     *
     * 不做「清洗掉中文再拼」——CLIP 词表里汉字命中率为零，一个中文词就能把后面的英文
     * 挤出 77 token 的窗口；与其留半句垃圾，不如让上层走兜底（查场景默认值）。
     */
    private fun langGuard(s: String): String? {
        val t = s.trim()
        if (t.isEmpty()) return null
        if (t.any { it in '\u4e00'..'\u9fff' }) return null
        return t.lowercase().take(80)
    }

    /**
     * 把增量落到状态上。
     *
     * [stats] 是角色卡的定义表，三件事全靠它：
     *  - 只认定义过的 key，模型编的键直接丢（否则存档里会攒一堆没主的数字）；
     *  - 单轮步长夹到 ±pace，防它一次把好感从 10 拉到 90；
     *  - 夹到 min..max。
     */
    fun apply(state: CharState, delta: StateDelta, stats: List<StatDef> = emptyList()): CharState {
        val vars = if (stats.isEmpty() || delta.vars.isEmpty()) {
            state.vars
        } else {
            val next = state.vars.toMutableMap()
            stats.forEach { def ->
                val d = delta.vars[def.key] ?: return@forEach
                if (d == 0) return@forEach
                val cur = state.vars[def.key] ?: def.start
                next[def.key] = def.clamp(cur + d.coerceIn(-def.pace, def.pace))
            }
            next
        }
        return state.copy(
            m = (state.m + delta.m).coerceIn(0, 100),
            d = (state.d + delta.d).coerceIn(0, 100),
            de = (state.de + delta.de).coerceIn(0, 100),
            shame = (state.shame + delta.shame).coerceIn(0, 100),
            scene = delta.scene ?: state.scene,
            thought = delta.thought ?: state.thought,
            outfit = delta.outfit ?: state.outfit,
            vars = vars
        )
    }
}
