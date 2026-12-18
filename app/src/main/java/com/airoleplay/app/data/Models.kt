package com.airoleplay.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

@Serializable
data class CharState(
    val m: Int = 50,
    val d: Int = 20,
    val de: Int = 10,
    val shame: Int = 40,
    val scene: String = "",
    val thought: String = "",
    /**
     * 当前穿着，英文小写 tag，例如 `white pajamas`。
     *
     * 必须跟 scene 一样**存成持续状态**，不能让模型每轮重新描述——每次措辞不同，
     * 出图就会每张换一套衣服。留空时按场景查 [com.airoleplay.app.domain.TagDict.outfitFor]。
     */
    val outfit: String = "",
    /**
     * 角色卡自定义数值的当前值，key 对应 [Character.stats] 里的 [StatDef.key]。
     *
     * 缺省（没有这个键）表示这一局还没动过它，读的时候回落到 [StatDef.start]。
     * 不把初始值提前写进来，是为了让「角色卡改了起始值、存档还没开始」时能跟上新设定。
     */
    val vars: Map<String, Int> = emptyMap()
)

/**
 * 角色卡上的一个自定义数值。
 *
 * 内置的 m/d/de/shame 覆盖不了「体力」「声望」「警戒」「亲密度」这类每张卡都不一样的东西。
 * 这里让作者自己定义，交给模型在状态块里增减——它读得懂剧情，比本地关键词表准得多。
 *
 * [key] 是模型要回写的标识，必须是英文小写；[name] 是给人看的中文名。分开是因为
 * 模型很容易把中文键名写成同义词，「好感」和「好感度」在 JSON 里是两个键。
 */
@Serializable
data class StatDef(
    val key: String,
    val name: String,
    val min: Int = 0,
    val max: Int = 100,
    val start: Int = 20,
    /**
     * 单轮变化上限。模型很爱一次给 ±15 把剧情推到终点，这里做硬夹紧。
     * 三档：慢 2 / 中 4 / 快 7（编辑器里只暴露这三档）。
     */
    val pace: Int = 4,
    /**
     * 四段描述，按 [min]..[max] 等分，用来告诉模型「这个数字此刻意味着什么」。
     *
     * 只给数字不够：模型不知道 30 分的「警戒」该不该拦住玩家。给一句
     * 「她会盘问每一个靠近的人」，它才知道该怎么演。允许留空。
     */
    val bands: List<String> = emptyList(),
    /** 一句话说明这个值衡量什么，拼在提示词里。 */
    val hint: String = ""
) {
    fun clamp(v: Int): Int = v.coerceIn(min, max)

    /** 当前值落在第几段（0..3）。范围非法时按 0 处理，不让脏数据把界面搞崩。 */
    fun bandIndex(v: Int): Int {
        if (max <= min) return 0
        val f = (clamp(v) - min).toFloat() / (max - min)
        return (f * 4f).toInt().coerceIn(0, 3)
    }

    /** 这一刻的阶段描述；没写就返回空串。 */
    fun bandOf(v: Int): String = bands.getOrNull(bandIndex(v)).orEmpty().trim()

    /** 存档里没这个键时的当前值。 */
    fun valueOf(vars: Map<String, Int>): Int = clamp(vars[key] ?: start)
}

/**
 * 状态机里的一个状态阶段。
 *
 * [min] 是进入这个状态所需的驱动数值下限（第一个状态固定取数值下限）；
 * [behavior] 是当前阶段必须遵守的行为方式，只有处于该阶段时才进入提示词；
 * [trigger] 是给模型看的进阶段剧情前提，可选，会在「下一阶段」提示里说明。
 */
@Serializable
data class StateStage(
    val name: String = "",
    val min: Int = 0,
    val behavior: String = "",
    val trigger: String = ""
) {
    fun clean(): StateStage = StateStage(
        name = name.trim().take(NAME_MAX),
        min = min,
        behavior = behavior.trim().take(BEHAVIOR_MAX),
        trigger = trigger.trim().take(TRIGGER_MAX)
    )

    companion object {
        const val NAME_MAX = 16
        const val BEHAVIOR_MAX = 300
        const val TRIGGER_MAX = 120
    }
}

/**
 * 角色状态机：一条由数值驱动的行为阶段链。
 *
 * 数值保存在存档的 [CharState.vars]（键 [statKey] 运行时生成），模型的增减走现有
 * 自定义数值的 v 通道并按 [StatDef.pace] 夹紧；当前阶段永远由数值区间现算，
 * 不额外存进度，所以回溯、分支、旧存档都不会对不上。
 */
@Serializable
data class StateMachine(
    val name: String = "",
    val stat: StatDef = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 4),
    val stages: List<StateStage> = emptyList()
) {
    fun clean(): StateMachine {
        val s = stat.copy(
            key = normalizeKey(stat.key),
            name = stat.name.trim().take(STAT_NAME_MAX).ifBlank { "好感" },
            pace = stat.pace.coerceIn(1, PACE_MAX)
        )
        val fixed = stages.map { it.clean() }.take(MAX_STAGES)
            .mapIndexed { i, st -> if (i == 0) st.copy(min = s.min) else st }
        return StateMachine(
            name = name.trim().take(NAME_MAX).ifBlank { "状态阶段" },
            stat = s,
            stages = fixed
        )
    }

    /** 第一条不合法的原因；null 表示可以发布/生效。 */
    fun problem(): String? {
        val c = clean()
        if (c.stat.max <= c.stat.min) return "状态机的数值上限要大于下限"
        if (c.stat.start !in c.stat.min..c.stat.max) return "状态机的起始值要在数值范围内"
        if (c.stages.size < MIN_STAGES) return "状态机至少需要 $MIN_STAGES 个状态"
        c.stages.forEachIndexed { i, st ->
            if (st.name.isBlank()) return "第 ${i + 1} 个状态要有状态名"
            if (st.behavior.isBlank()) return "「${st.name}」要写清这个状态下的行为方式"
            if (i > 0) {
                if (st.min <= c.stages[i - 1].min) {
                    return "状态门槛要依次提高：「${st.name}」的 ${c.stat.name}门槛要大于「${c.stages[i - 1].name}」"
                }
                if (st.min > c.stat.max) {
                    return "「${st.name}」的门槛超过了数值上限 ${c.stat.max}"
                }
            }
        }
        return null
    }

    fun valid(): Boolean = problem() == null

    /** 某个数值落在第几个状态（0 起）。 */
    fun stageIndex(value: Int): Int {
        val v = stat.clamp(value)
        var idx = 0
        stages.forEachIndexed { i, st -> if (v >= st.min) idx = i }
        return idx.coerceIn(0, (stages.size - 1).coerceAtLeast(0))
    }

    fun activeStage(value: Int): StateStage? = stages.getOrNull(stageIndex(value))

    /** 当前数值：缺省回落到 start，越界夹回 range。 */
    fun valueOf(vars: Map<String, Int>, key: String = stat.key): Int =
        stat.clamp(vars[key] ?: stat.start)

    companion object {
        const val DEFAULT_KEY = "bond"
        const val MAX_STAGES = 8
        const val MIN_STAGES = 2
        const val NAME_MAX = 20
        const val STAT_NAME_MAX = 12
        const val PACE_MAX = 8

        private val keyRe = Regex("""[^a-z0-9_]""")

        fun normalizeKey(raw: String): String {
            val k = keyRe.replace(raw.trim().lowercase(), "").take(20)
            return k.ifBlank { DEFAULT_KEY }
        }
    }
}

/**
 * 事实卡的一条：键 + 值。
 *
 * 「称呼 / 阿澈」「禁忌 / 不要提她母亲」这种。键是这段关系里的**属性名**，
 * 值是已经确定的内容，两者都不允许为空，也不允许键重复。
 */
@Serializable
data class Fact(val key: String, val value: String) {
    /** 清洗后的单行文本，进提示词用。 */
    fun line(): String {
        val c = clean()
        return "${c.key}：${c.value}"
    }

    /**
     * 去首尾空白，并把内部的换行压成单个空格。
     *
     * 换行必须压掉：事实卡在提示词里是「一行一条」，一条里混进换行会让模型以为
     * 下面那半截是另一条事实。
     */
    fun clean(): Fact = Fact(
        key = key.trim(),
        value = value.replace(Regex("""\s*\n+\s*"""), " ").trim()
    )

    /** 空键或空值都不成立，调用方据此拒绝写入。 */
    fun valid(): Boolean {
        val c = clean()
        return c.key.isNotEmpty() && c.value.isNotEmpty()
    }

    companion object {
        /** 一张卡最多几条。注意力限制，不是技术限制。 */
        const val MAX = 8

        /** 键最长字数。「称呼」「喜欢的东西」够用，再长就不是键了。 */
        const val KEY_MAX = 8

        /** 值最长字数。压得住一句完整的设定，放不下一段散文。 */
        const val VALUE_MAX = 60

        private val breakRe = Regex("""\s*\n+\s*""")

        /**
         * 清洗整张表：去无效、去重（同名键保留先出现的）、截到上限。
         *
         * UI 已经在弹窗里拦过一遍，这里是最后一道——旧存档、手工改过的 JSON、
         * 或者哪个还没改到的入口，都不该让脏数据进提示词。长度也在这里截：
         * 一条被塞进几千字的事实卡能把整轮上下文顶掉。
         */
        fun cleanAll(list: List<Fact>): List<Fact> {
            val seen = mutableSetOf<String>()
            return list.asSequence()
                .map {
                    Fact(
                        key = it.key.trim().take(KEY_MAX),
                        value = it.value.replace(breakRe, " ").trim().take(VALUE_MAX)
                    )
                }
                .filter { it.key.isNotEmpty() && it.value.isNotEmpty() }
                .filter { seen.add(it.key) }
                .take(MAX)
                .toList()
        }
    }
}

@Serializable
data class Character(
    val id: String,
    val name: String,
    val emoji: String = "🌙",
    val tagline: String = "",
    val desc: String = "",
    /** 外貌特征：发色瞳色、身高体型、常穿的衣服、身上能一眼认出的细节。对话与出图都读它。 */
    val appearance: String = "",
    /**
     * 出图标签：英文小写、逗号分隔，例如 `1girl, long black hair, red eyes, slim`。
     *
     * 为什么单独存一份中文外观不够用：CLIP 词表里汉字命中率为零，中文进提示词会被
     * 换成占位符，等于什么都没写。留空时由 [com.airoleplay.app.domain.TagDict] 自动翻译；
     * 手填则原样透传，只做小写化与中文段翻译。
     */
    val appearanceTags: String = "",
    val persona: String = "",
    val scenario: String = "",
    val greeting: String = "",
    /** 备选开场白（角色卡 alternate_greetings）。开新对话时随机挑一条。 */
    val altGreetings: List<String> = emptyList(),
    val example: String = "",
    /**
     * 补充设定：每轮对话都原样拼进 system prompt，位置在表演要求之前。
     *
     * 和「角色描述」的区别是它带优先级——写「她其实不会做饭」这种纠正，
     * 或者「每句话后面加一个语气词」这种临时规则，放这里比改人设更省事。
     */
    val supplement: String = "",
    val accent: Int = 0,
    val avatar: String? = null,
    val state: CharState = CharState(),
    /**
     * 角色卡自定义数值的定义表。随角色卡走，也随存档快照走——开局以后改模板不会影响这一局。
     */
    val stats: List<StatDef> = emptyList(),
    /**
     * 角色状态机：由一个数值驱动的行为阶段（如 戒备 → 松动 → 信任 → 依赖）。
     *
     * 参考成熟角色引擎「数值定义人物、LLM 只负责表现人物」的做法：状态由数值区间
     * 唯一决定，每个状态只注入自己的行为方式，后续状态的行为不会提前出现在提示词里。
     * 只用于单人对话与玩法模板；双人、普通群聊即使带着它也不会生效。
     */
    val stateMachine: StateMachine? = null,
    /**
     * 事实卡：这段关系里已经确立、不该再变的事（称呼、喜好、禁忌）。
     *
     * 和 [summary] / [MemoryNode] 的区别是「形态」而不是「时间」：那两层是散文，
     * 会被「最近 6 条」淘汰、会被摘要压掉细节、也允许模型重述；这里是一行一个键值，
     * 永远注入、不得改写。`称呼：阿澈` 比「她说过想让你叫她阿澈」短，也稳得多。
     *
     * 上限 [Fact.MAX] 条不是技术限制，是注意力限制。
     */
    val facts: List<Fact> = emptyList(),
    /**
     * 玩法任务：从「玩法模板」取用时带来的任务目标与规则。
     *
     * 只属于这一张角色卡，每轮原样注入提示词，让模型围绕任务推进剧情；
     * 普通角色为空。发布单人模板时会被 [forTemplate] 抹掉，玩法模板把任务放在
     * 独立的模板 payload 里，而不是混进角色卡。
     */
    val gameplay: Gameplay? = null,
    val worldRefs: List<String> = emptyList(),
    val quickReplies: List<String> = emptyList(),
    /**
     * 这个角色取自哪个云端模板；0 表示本机自建。
     *
     * 只用来每轮向服务端掷概率事件，不参与任何内容生成。
     * 发布模板时会被抹掉（见 [forTemplate]），否则取用者会继承别人的来源。
     */
    val tplId: Long = 0L,
    val builtIn: Boolean = false,
    val createdAt: Long = 0L
) {
    /**
     * 发布成云端模板时用的副本：只留「人物详情」，把本机的存档痕迹全部抹掉。
     *
     * 必须抹掉的三样：
     *  - state：游玩进度。m/d/de/shame 会随对话变化，scene/thought 更是上一轮的剧情与内心独白，
     *    传上去等于把「我玩到哪了」公开给所有取用的人。恢复成初始值。
     *  - avatar：本机文件路径（如 /data/user/0/...），对方设备上不存在，传了只会变成空白。
     *  - worldRefs：本机世界书 id，对方没有对应世界书，引用会悬空。
     *
     * 事实卡同样要抹：「称呼：阿澈」「我们约好下周去看海」是**我和她之间**的事，
     * 模板是给陌生人用的，带上去既泄露隐私，又会让取用者被叫成一个陌生名字。
     * 角色本身的设定由 desc / persona / supplement 承载，不靠事实卡。
     *
     * 对话记录与记忆不在 Character 里，本来就不会随模板上传。
     */
    fun forTemplate(): Character = copy(
        state = CharState(),
        avatar = null,
        worldRefs = emptyList(),
        facts = emptyList(),
        gameplay = null,
        tplId = 0L,
        builtIn = false
    )
}

/**
 * 玩法里的一个阶段（分幕推进）。
 *
 * 参考 SillyTavern 群聊的渐进登场、World Info 的 Delay 以及 Yarn/Ink 的条件门控：
 * 每个阶段有自己的一幕目标与本阶段新登场角色；还没登场的角色整张卡都不进提示词，
 * 避免模型提前认识或剧透。阶段按顺序推进：模型在状态块写 stageDone=true 可提前结束，
 * 否则聊满 [rounds] 轮后自动进入下一阶段（防止弱模型卡死在同一幕）。
 *
 * [cast] 是本阶段**新登场/新认识**的角色名，对应玩法 payload 的角色表（character + cast）。
 * 第一阶段写初始在场的人；后续阶段写本幕才解锁的人。
 */
@Serializable
data class GameplayStage(
    val title: String = "",
    val goal: String = "",
    val rules: String = "",
    val intro: String = "",
    val cast: List<String> = emptyList(),
    /** 本阶段最多进行的玩家轮数（1-20）；模型判定目标达成可提前进入下一阶段。 */
    val rounds: Int = DEFAULT_ROUNDS
) {
    fun clean(): GameplayStage = GameplayStage(
        title = title.trim().take(TITLE_MAX),
        goal = goal.trim().take(GOAL_MAX),
        rules = rules.trim().take(RULES_MAX),
        intro = intro.trim().take(INTRO_MAX),
        cast = cast.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(CAST_MAX),
        rounds = rounds.coerceIn(1, ROUNDS_MAX)
    )

    fun hasContent(): Boolean =
        title.isNotBlank() || goal.isNotBlank() || rules.isNotBlank() || intro.isNotBlank() || cast.isNotEmpty()

    companion object {
        const val TITLE_MAX = 40
        const val GOAL_MAX = 300
        const val RULES_MAX = 800
        const val INTRO_MAX = 300
        const val CAST_MAX = 8
        const val STAGES_MAX = 8
        const val ROUNDS_MAX = 20
        const val DEFAULT_ROUNDS = 2
    }
}

/**
 * 玩法模板里的任务说明。
 *
 * [goal] 必填（写了 [stages] 时改为每个阶段目标必填）；[rules] 写失败条件或限制，
 * [intro] 写开局提示。这些文本每轮注入在【任务玩法】段里，是模板真正的「玩法」部分。
 * 有了 [stages] 就按幕推进：只注入当前阶段与已登场角色，后续阶段的人不会提前出现。
 */
@Serializable
data class Gameplay(
    val title: String = "",
    val goal: String = "",
    val rules: String = "",
    val intro: String = "",
    /** 循序渐进的阶段列表；空 = 老的单任务玩法，行为与之前完全一致。 */
    val stages: List<GameplayStage> = emptyList()
) {
    fun clean(): Gameplay = Gameplay(
        title = title.trim().take(TITLE_MAX),
        goal = goal.trim().take(GOAL_MAX),
        rules = rules.trim().take(RULES_MAX),
        intro = intro.trim().take(INTRO_MAX),
        stages = stages.map { it.clean() }.filter { it.hasContent() }.take(GameplayStage.STAGES_MAX)
    )

    /** 老玩法要求总目标；分阶段玩法要求每个阶段都有自己的目标。 */
    fun valid(): Boolean {
        val c = clean()
        if (c.stages.isNotEmpty()) return c.stages.all { it.goal.isNotEmpty() }
        return c.goal.isNotEmpty()
    }

    val staged: Boolean get() = stages.isNotEmpty()

    companion object {
        const val TITLE_MAX = 40
        const val GOAL_MAX = 300
        const val RULES_MAX = 800
        const val INTRO_MAX = 300
    }
}

/**
 * 世界书里的一条关键词条目。
 *
 * 对齐 SillyTavern / Character Card V2 的 character_book.entries：
 * 主关键词命中（或常驻）才注入；打开 [selective] 时还要同时命中 [secondaryKeys] 之一。
 * [order] 越大越靠后注入，预算不够时先保留高优先级条目。
 */
@Serializable
data class LoreEntry(
    val id: String = "",
    val name: String = "",
    val keys: List<String> = emptyList(),
    val secondaryKeys: List<String> = emptyList(),
    val selective: Boolean = false,
    val constant: Boolean = false,
    val content: String = "",
    val order: Int = 100,
    val enabled: Boolean = true,
    val comment: String = ""
)

@Serializable
data class World(
    val id: String,
    val name: String,
    val emoji: String = "🌍",
    val desc: String = "",
    val base: String = "",
    val era: String = "",
    val rule: String = "",
    /** 关键词条目：命中才注入；老世界的 base/era/rule 继续每轮原样注入。 */
    val entries: List<LoreEntry> = emptyList(),
    /** 本轮激活条目正文的总字数额度。 */
    val loreBudget: Int = 1200,
    val accent: Int = 1,
    val custom: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class GroupChat(
    val id: String,
    val name: String,
    val memberIds: List<String> = emptyList(),
    val desc: String = "",
    val state: CharState = CharState(),
    /**
     * 多人渐进玩法自带的任务与阶段。
     *
     * 普通群聊为空；取用分阶段玩法模板时，全部登场角色建成一个 GroupChat，
     * 任务与阶段挂在这里，存档快照跟着走。未解锁的成员留在 memberIds 里，
     * 但运行时只把当前阶段已登场的人拼进提示词。
     */
    val gameplay: Gameplay? = null,
    val builtIn: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class StateCard(
    val m: Int,
    val d: Int,
    val de: Int,
    val shame: Int,
    val dm: Int = 0,
    val dd: Int = 0,
    val dde: Int = 0,
    val dshame: Int = 0,
    val reason: String = "",
    val scene: String = "",
    val thought: String = "",
    /**
     * 这一轮的身体动作，英文 tag（例：`sitting on bed knees drawn up`）。
     *
     * 只活在状态卡上、不进 [CharState]：动作是「这一帧」的，不是持续状态。
     * 存下来是为了点出图时能拿到最近一帧，而不是让模型再猜一次。
     */
    val frame: String = "",
    /**
     * 这一轮结束时自定义数值的快照。
     *
     * 状态卡本来就落在每条回复上，趋势图直接读它，不用另存一张历史表。
     * 老消息没有这个字段，反序列化成空 map —— 自定义曲线为空，内置四项照常画。
     */
    val vars: Map<String, Int> = emptyMap(),
    /**
     * 自定义数值的本轮增量，和 [vars] 配套：vars 存「那时她多少」，这份存「这一轮变了多少」。
     *
     * 状态卡要显示 +3 / -2，光有快照得拿上一条消息去比，跨分支、跨存档都对不上。
     * 老消息没有这个字段，反序列化成空 map —— 自定义那一行不显示，内置四项照常。
     */
    val dvars: Map<String, Int> = emptyMap()
)

/**
 * 一个还没发生的约定，比如「后天去露营」。
 *
 * 刻意不放进 [MemoryNode]：记忆池会被「最近 6 条」淘汰、会被摘要压掉，
 * 而计划恰恰是越久越不能丢的那类信息。到期后转成一条普通记忆（没去成也是剧情）。
 */
@Serializable
data class Plan(
    val id: String,
    /** 事件本身，只存短语，如「去露营」。 */
    val text: String,
    /** 游戏内到期日，口径同 [SaveSlot.day]。 */
    val dueDay: Int,
    val createdDay: Int = 1,
    val createdAt: Long = 0L,
    /** active = 还没到；missed = 到期了但剧情没去成。 */
    val status: String = "active",
    /** 最后一次被强提的游戏日，防止同一天每轮复读。 */
    val noticedDay: Int = 0
)

/**
 * 事件簿里的一条关键事件。
 *
 * 核心记忆是「越写越短的主线」，写到几千字以后，具体发生过什么会被压成一句概括。
 * 事件簿补的就是这一层：一句话一条，永远注入、不参与折叠，用来回答
 * 「她答应过什么」「那天到底谁先走」这种需要原话的问题。
 *
 * 和 [MemoryNode] 的区别：记忆是模型自己抽的碎片，会被淘汰、按相关度召回；
 * 事件簿是长期留存的骨架，条数固定、每条都在。
 */
@Serializable
data class KeyEvent(
    val id: String,
    /** 一句话，写清谁做了什么、结果如何。不写心理活动。 */
    val text: String,
    /** 游戏内第几天发生的事（0 = 旧事件，不知道日期）。注入时带上日期前缀。 */
    val day: Int = 0,
    val ts: Long = 0L,
    /**
     * 用户手动加的。
     *
     * 摘要每次重写都是全量覆盖，模型生成的事件会跟着换一遍；
     * 手动加的是「用户认定不能丢的事」，重写时必须原样留着。
     */
    val manual: Boolean = false
)

/**
 * 一份存档：某个角色（或多人对话）的一次游玩。
 *
 * 模板和存档刻意分成两套数据：
 *  - 模板（[Character] / [GroupChat]）只放「她是谁」，state 是**初始状态**，永远是干净的；
 *  - 存档放「我和她玩到哪了」——进度 state，加上开始玩那一刻的设定快照。
 *
 * 快照存在这里而不是每次去读模板，是为了让两者真正互不干扰：
 * 之后改模板不会悄悄改掉正在玩的这一局，除非用户明确选「一起改」。
 *
 * 群聊存档的 [characters] 是全部成员的快照，[group] 是群本身的快照。
 */
@Serializable
data class SaveSlot(
    val id: String,
    /** 模板 id：单聊是角色 id，群聊是 GroupChat id。 */
    val ownerId: String,
    val title: String = "存档",
    /** 游玩进度。模板里的 state 是初始值，这里才是会变的那份。 */
    val state: CharState = CharState(),
    /**
     * 双人模式下每个角色各自的状态值，key 是角色 id。
     *
     * [state] 只有一份，两个人共用它就必然串台：模型只能给出一组心情、依赖、羞耻，
     * 写着写着就成了同一个人的数值，连心里话都只有一句。双人模式改用这张表，
     * 每人一份，互不干扰。空表时回落到 [state]，单聊与老存档都不受影响。
     */
    val memberStates: Map<String, CharState> = emptyMap(),
    /** 游戏内第几天。只由剧情跨日推进，和真实日期无关。 */
    val day: Int = 1,
    /**
     * 游戏内钟点：当天第几分钟（0–1439）。
     *
     * 和 [day] 一样只听剧情的：不读系统时间，关掉 App 十天回来还是这一刻。
     * -1 = 还没在剧情里定过时间，读的时候按 [com.airoleplay.app.domain.StoryClock.DEFAULT_MINUTE]
     * （07:20）算，不写回存档，等第一次出现时间描述时再落盘。
     */
    val minuteOfDay: Int = -1,
    /**
     * 剧情日历的起点：第 1 天对应的公历日期（`LocalDate.toEpochDay()`）。
     *
     * null = 没启用日历，界面和提示词继续用「第 N 天」的旧口径，老存档读出来天然为 null。
     * 这里只存起点，不存「今天几号」：第 N 天的日期永远由 `起点 + (N-1) 天` 现算
     * （见 [com.airoleplay.app.domain.StoryCalendar]），天数和日期共用同一条时间线，
     * 跨日、手动校正、分支回溯都不会让两者对不上。
     */
    val calendarStart: Int? = null,
    /** 还没发生的约定。独立于记忆池，不参与淘汰，也不进摘要。 */
    val plans: List<Plan> = emptyList(),
    /** 设定快照：单聊只有本人，群聊是全部成员。 */
    val characters: List<Character> = emptyList(),
    /** 群聊存档才有。 */
    val group: GroupChat? = null,
    /** 渐进玩法当前阶段索引（0 起；等于阶段数表示全部走完）。老玩法与普通聊天为 0。 */
    val gameplayStage: Int = 0,
    /** 当前阶段已经过的玩家轮数，用于「最多 N 轮」推进与提示。 */
    val gameplayStageRounds: Int = 0,
    /** 上一次计入阶段轮数的玩家消息 id，重试同一轮不重复计数、不连跳两阶段。 */
    val gameplayStageUserId: String = "",
    /**
     * 核心记忆：多条对话记忆反复折叠成的一段主线，只有一条。
     *
     * 对话记忆是「每 N 轮一条」的碎片，聊到几十轮以后，早期碎片会被挤出召回窗口。
     * 核心记忆不参与淘汰，永远整段注入，所以「她答应过什么」「你们去过哪」这类主线不会丢。
     */
    val summary: String = "",
    /** 已经并进 [summary] 的记忆条数。只压新增的那部分，避免重复烧 token。 */
    val summarizedCount: Int = 0,
    /**
     * 事件簿：一句话一条的关键事件，和核心记忆一起注入，但不参与压缩。
     *
     * 核心记忆越写越概括，具体的事会被磨掉；事件簿固定在 16 条以内，
     * 每条都完整，所以「她答应过什么」这类问题还能查到原话。默认空表，老存档直接读得动。
     */
    val keyEvents: List<KeyEvent> = emptyList(),
    /** 核心记忆上次重写的时间。0 表示还没生成过。 */
    val coreAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun character(id: String): Character? = characters.find { it.id == id }
    val primary: Character? get() = characters.firstOrNull()
    val isGroup: Boolean get() = group != null

    /** 取某个角色当前的状态值：双人模式读 [memberStates]，其余回落到 [state]。 */
    fun stateOf(characterId: String): CharState = memberStates[characterId] ?: state
}

@Serializable
data class ChatMessage(
    val id: String,
    val role: String, // user | ai
    val text: String,
    val speakerId: String? = null,
    val speakerName: String? = null,
    val card: StateCard? = null,
    val ts: Long = 0L,
    /**
     * 这条消息发生在游戏内第几天（口径同 [SaveSlot.day]）。
     *
     * 只用于让模型在历史里看见「这一段是第几天」：0 = 旧版本消息，不知道是哪天，
     * 不注入日期戳，老数据完全不受影响。
     */
    val day: Int = 0,
    val failed: Boolean = false,
    /** 本地图片路径。非空时这条消息按画面气泡渲染，不参与对话历史。 */
    val image: String? = null,
    /**
     * 用户手动改过这一条。
     *
     * 模型写错一次（「眼睛是灰的」）之后，整条历史都带着这个错往下滚。允许直接改，
     * 改完下一轮就用新文本 —— 这是把「控制权」还给用户最便宜的一步。
     */
    val edited: Boolean = false,
    /**
     * 人看得见、模型看不见。
     *
     * 写崩的一轮不该删：删了上下文会断，模型会突然跳戏。隐藏只是不进 prompt，
     * 气泡仍在、仍能翻出来看，随时可以取消隐藏。
     */
    val hidden: Boolean = false,
    /**
     * 半截回复：流式生成到一半断了（网络掉、额度耗尽、用户点了停止）。
     *
     * 以前这种内容要么整段扔掉、要么伪装成一条正常回复，两种都不对：
     * 扔掉等于白花 token，伪装成正常回复又会让模型接着往下写。
     * 单独标出来，气泡上给一句「生成中断」，但正文照常进上下文。
     */
    val partial: Boolean = false
)

@Serializable
data class ChatSession(
    val id: String,
    val ownerId: String,
    val ownerName: String,
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** 属于哪份存档。3.6.0 之前没有这个字段，迁移时会补上。 */
    val saveId: String? = null,
    /**
     * 这个会话启用的技能 id。
     *
     * 存在会话上而不是全局：同一个角色，聊剧情时用「写作风格」技能、聊日常时关掉，
     * 是两件不同的事。空列表 = 一个都不启用，老存档读出来天然为空。
     */
    val enabledSkills: List<Long> = emptyList(),
    /**
     * 从哪段对话分叉出来的。null = 主线。
     *
     * 分支是「另一条世界线」：复制切点之前的消息，另开一份存档，原会话原样保留。
     * 记下父会话只是为了在列表里标出来，用户能看出这不是原版。
     */
    val parentId: String? = null,
    /** 分叉点：原会话里第几条消息之后切开（从 1 数）。0 = 不是分支。 */
    val forkAt: Int = 0,
    /**
     * 作者注释：插在历史末尾的临时指令，只影响接下来几轮的写法。
     *
     * 和人设 / 前置文档 / 状态卡都不同——它**不进历史、不改设定**，只在发送时
     * 临时拼进 prompt，用来做「这几轮别推进剧情」「每句话不超过 15 字」这类
     * 一次性的导演指令。空串 = 没有注释。
     */
    val authorNote: String = "",
    /** 注入频率：0 = 只下一次；N = 从生效那轮起每 N 轮一次。 */
    val authorNoteEvery: Int = 0,
    /** 生效起点：设注释时的玩家发言轮数。只下一次靠它在下一轮命中一次。 */
    val authorNoteAt: Int = 0
)

@Serializable
data class MemoryNode(
    val id: String,
    val ownerId: String,
    val chatId: String,
    val text: String,
    /** 这条记忆发生在游戏内第几天（0 = 旧记忆，不知道日期）。 */
    val day: Int = 0,
    val ts: Long = 0L,
    /** 属于哪份存档。记忆是「这一局」的记忆，换存档不该看到上一局的。 */
    val saveId: String? = null,
    /**
     * 钉住：每轮必带，不占召回上限，也不被核心记忆摘要压掉。
     *
     * 记忆池会被「最近 6 条」淘汰、会被折叠进核心记忆，而摘要一定会丢细节。
     * 「她答应过陪我去看海」这种事只能钉，不能交给摘要。
     */
    val pinned: Boolean = false,
    /**
     * 是否已经并进核心记忆。
     *
     * 以前用「前 N 条」的下标（[SaveSlot.summarizedCount]）表示压到哪了，但钉住/取消钉住、
     * 删除都会让下标错位：钉住一条已压过的记忆，后面一条没压过的就会被误当成已压过而
     * 永远跳掉。改成逐条打标，进度跟着记忆本身走，怎么增删钉住都不会漏。
     * 钉住期间不进摘要；取消钉住后如果原本没压过，会重新排进待压队列。
     */
    val summarized: Boolean = false,
    /**
     * 这条记忆是从哪几条消息里抽出来的。
     *
     * 回溯或隐藏一轮对话时，对话文本能删掉，但记忆里还留着「你说 X；她回应 Y」。
     * 记忆每轮都进 system prompt，于是出现「界面上看不到，模型却知道」。
     * 存下来源 id 就能精确清理，不用拿正文去猜。
     */
    val sourceIds: List<String> = emptyList()
)

@Serializable
data class AppData(
    /**
     * 数据格式版本。
     *  1 = 3.5.0 及以前：角色的 state 就是游玩进度，没有存档概念；
     *  2 = 3.6.0 起：模板与存档分离。
     */
    val version: Int = 2,
    /** 模板库：只有设定，state 是初始状态。 */
    val characters: List<Character> = emptyList(),
    val worlds: List<World> = emptyList(),
    val groups: List<GroupChat> = emptyList(),
    val chats: List<ChatSession> = emptyList(),
    val memories: List<MemoryNode> = emptyList(),
    /** 存档：进度 + 设定快照。 */
    val saves: List<SaveSlot> = emptyList()
)

@Serializable
data class ApiConfig(
    val base: String = "https://api.openai.com/v1",
    val key: String = "",
    val model: String = "gpt-4o-mini",
    val format: String = "openai", // openai | claude
    val temperature: Float = 0.85f,
    val maxTokens: Int = 900,
    val memoryRounds: Int = 6,
    val stream: Boolean = true,
    /** auto | minimal | low | medium | high；auto 表示不显式发送 */
    val reasoningEffort: String = "auto"
)

/**
 * 玩家画像：用户自己决定「我是谁」。
 *
 * 每轮对话都原样拼进 system prompt，角色按它来认识玩家——
 * 称呼决定她怎么叫你，外貌决定她怎么看你，性格决定她怎么接你的话。
 *
 * 它刻意**不属于**任何角色或存档：换角色、换存档、开新档，画像都不变，
 * 因为它描述的是屏幕前这个人，而不是某一局里的角色。
 */
@Serializable
data class PlayerProfile(
    /** 她怎么称呼你。留空则不告诉模型，由角色自己决定。 */
    val name: String = "",
    /** 你的外貌：发色、身高、常穿的衣服。 */
    val appearance: String = "",
    /** 你的性格与身份。 */
    val persona: String = "",
    /** 其他想让角色知道的事，例如「我刚下夜班」或「别让我主动道歉」。 */
    val note: String = ""
) {
    /** 全空时不该往 prompt 里塞一个空段落，那只会白占 token。 */
    val isBlank: Boolean
        get() = name.isBlank() && appearance.isBlank() && persona.isBlank() && note.isBlank()
}

/**
 * 生图模型配置。与对话模型分开保存，因为多数网关这两件事用的是不同模型，
 * 甚至不同地址。默认沿用对话模型的地址与密钥，改一个开关就能独立填。
 */
@Serializable
data class ImageConfig(
    val reuseChatApi: Boolean = true,
    val base: String = "https://api.openai.com/v1",
    val key: String = "",
    val model: String = "gpt-image-1",
    /** WxH，留空按模型默认 */
    val size: String = "1024x1536",
    /** auto | low | medium | high，最终按模型翻译成它认识的取值 */
    val quality: String = "high",
    /** 画面风格 key，见 ImagePrompt.styles */
    val style: String = "cinematic",
    /** 每次出图固定拼在提示词后面的话，例如「同一张脸，同一套衣服」 */
    val suffix: String = "",
    /**
     * 出图后端：cloud = OpenAI 兼容的 /images/generations；local = LocalDream。
     *
     * 本地那条不走网络也不花钱，但要用户先在同机的 LocalDream 里加载好模型。
     * 失败直接报错不自动回退——悄悄换成云端会扣额度，风格也完全不同。
     */
    val backend: String = "cloud",
    /** LocalDream 的生成端口。它和控制端口 8808 是两个服务，这里只填 8081 那个。 */
    val localBase: String = "http://127.0.0.1:8081",
    /** 采样步数。NPU 上 8 步够用，拉到 20 步会慢一倍多。 */
    val localSteps: Int = 8,
    /** 本地出图尺寸。SD1.5 在移动端只稳 512×512，其它值容易出畸形。 */
    val localSize: Int = 512,
    /**
     * LocalDream 的控制端口（设备互联，默认 8808）。
     *
     * 和生成端口 8081 是两个服务：8081 只在模型加载后监听，8808 一直开着，
     * 能列模型、切模型、查状态。留空就用 http://127.0.0.1:8808。
     */
    val localCtl: String = "http://127.0.0.1:8808",
    /**
     * 选中的本地模型 id（LocalDream 里的模型目录名）。
     *
     * 留空 = 沿用 LocalDream 当前已加载的模型。非空时出图前会自动 /select 拉起它，
     * 这样换模型不用切回 LocalDream 手动点。
     */
    val localModel: String = "",
    /** 选中的模型显示名，仅用于设置页展示。 */
    val localModelName: String = "",
    /**
     * 提示词形态：auto | tags | prose。
     *
     * auto = 按模型判断：klein / qwen21 / zimage 这类 DiT 用长段落（它们用 Qwen3 文本
     * 编码器，没有 77 token 上限），SD1.5 / SDXL / Anima 继续用 tag 七槽位。
     */
    val localPrompt: String = "auto",
    /**
     * 翻译模型复用对话模型的地址、密钥与协议；关掉才用下面三项。
     *
     * 本地出图固定先翻译，没有开关：CLIP 词表里没有汉字，DiT 的文本编码器虽然能读中文，
     * 但中英混排时英文 tag 的权重要比中文句子稳定得多。统一走英文，模型之间才可比较。
     */
    val localTranslateReuse: Boolean = true,
    /** 独立翻译模型的地址，留空则沿用对话模型 */
    val localTranslateBase: String = "",
    /** 独立翻译模型的密钥，留空则沿用对话模型 */
    val localTranslateKey: String = "",
    /** 独立翻译模型名；留空表示不翻译（回退到原始提示词） */
    val localTranslateModel: String = ""
)

/**
 * 记忆摘要配置。
 *
 * 摘要和对话是两件事，模型也常常该分开：对话要发散、要入戏，摘要要克制、要准确。
 * 默认复用对话模型（零配置就能用），想省钱可以单独指一个小模型。
 */
@Serializable
data class SummaryConfig(
    val enabled: Boolean = true,
    /** 复用对话模型的地址与密钥，只填模型名也可以 */
    val reuseChatApi: Boolean = true,
    val base: String = "",
    val key: String = "",
    val model: String = "",
    /** 每积累这么多条新记忆重写一次核心记忆；0 表示关闭 */
    val everyMemories: Int = 6,
    /** 核心记忆长度上限（字） */
    val maxChars: Int = 8000,
    /**
     * 按当前模型上下文自动裁剪核心记忆。
     *
     * 8000 字 ≈ 12000 token。8K 上下文的模型塞不下，不裁就会报错或开始胡说。
     * 关掉只在明确知道自己在干什么时用（比如确定模型 128K）。
     */
    val autoFit: Boolean = true
) {
    /** 真正发请求前要用的模型名：留空就用对话模型。 */
    fun modelOr(chatModel: String): String = model.ifBlank { chatModel }
}

/**
 * 朗读设置。
 *
 * 只用系统 TTS：不填密钥、不联网也能出声，代价是音色由手机决定。
 * 自动朗读默认关闭 —— 突然出声比不出声更吓人，让用户自己开。
 */
@Serializable
data class TtsConfig(
    val auto: Boolean = false,
    /** 0.7 ~ 1.5。1.0 是系统默认。 */
    val rate: Float = 1.0f
)

/**
 * 主动消息设置。
 *
 * 默认关闭。每隔 [everyHours] 小时没有任何对话才考虑主动发一条；
 * 免打扰时段（默认 22:00–08:00）不发；每天最多 [dailyCap] 条。
 */
@Serializable
data class ProactiveConfig(
    val enabled: Boolean = false,
    val everyHours: Int = 4,
    /** 免打扰开始/结束的小时（0–23，支持跨午夜，例如 22 → 8）。 */
    val quietStart: Int = 22,
    val quietEnd: Int = 8,
    val dailyCap: Int = 2
)

/**
 * 后台先生成、等 App 打开后再补进对话的一条主动消息。
 *
 * 后台 Worker 只读数据文件、把结果写在这里，避免和前台 Store 并发覆盖存档。
 * 前台恢复时取走并插入对应会话，界面与模型上下文都会看到。
 */
@Serializable
data class PendingProactive(
    val chatId: String,
    val id: String,
    val text: String,
    val ts: Long,
    val day: Int = 1
)

/**
 * 一个模型的可选信息。
 *
 * [context] 是已经格式化好的展示文本（"200K" / "≈200K"），[contextTokens] 是原始 token 数，
 * [ctxSource] 说明这个数字从哪来 —— 接口、公开模型库、内置表，还是按名字猜的。
 * 把来源摊开给用户看，比给一个来源不明的数字诚实。
 */
data class ModelOption(
    val id: String,
    val label: String,
    val context: String,
    val reasoning: Boolean,
    val contextTokens: Int? = null,
    val ctxSource: CtxSource = CtxSource.NONE,
    val supportsEffort: Boolean = false,
    val efforts: List<String> = emptyList()
)

/** `/v1/models` 里一条原始记录，只保留我们关心的能力字段。 */
data class RawModel(
    val id: String,
    val contextTokens: Int? = null,
    val reasoning: Boolean? = null,
    val supportsEffort: Boolean? = null,
    val efforts: List<String> = emptyList()
)

data class StreamDelta(val text: String)

/** 一次生成的结果，含解析出的状态增量。 */
data class TurnResult(
    val text: String,
    val deltas: StateDelta?,
    val scene: String?,
    val thought: String?
)

data class StateDelta(
    val m: Int = 0,
    val d: Int = 0,
    val de: Int = 0,
    val shame: Int = 0,
    val reason: String = "",
    val scene: String? = null,
    val thought: String? = null,
    /** 本轮提到的新约定，模型给了就用；没给走本地正则兜底。 */
    val planWhen: String? = null,
    val planWhat: String? = null,
    /**
     * 这一轮把哪件约定的事**做完了**，写那件事的短语（例：「搬家」）。
     *
     * 没有完成态的话，计划只能靠游戏内天数过期。而天数只在玩家写「第二天」
     * 时才前进，玩家改用旁白推进场景（「东西都搬到新家了」）就会卡死：
     * 卡片永远挂在「明天」，每轮都注入一句「你们约好明天搬家」，剧情原地打转。
     */
    val planDone: String? = null,
    /** 换装时才给，英文小写 tag。null 表示没换，沿用上一轮的。 */
    val outfit: String? = null,
    /** 这一帧的身体动作，3-6 个英文小写词。每轮都给，出图用。 */
    val frame: String? = null,
    /**
     * 这一轮剧情过去了多少分钟。
     *
     * 只算剧情内时间，和现实时间无关。模型读得懂「还有 15 分钟」和「15 分钟过去」
     * 的区别，正则读不懂，所以这是主路；解析不出来时由 [com.airoleplay.app.domain.StoryClock]
     * 的正则兜底。
     */
    val t: Int = 0,
    /** 这一轮把钟点说定了（"20:00"），没定就是 null。 */
    val at: String? = null,
    /**
     * 模型判断当前玩法阶段目标已达成。
     *
     * 只在分阶段玩法里有意义：写 true 且至少经历过 1 轮后，系统会提前进入下一阶段；
     * 不写或写 false 时聊满阶段轮数也会自动推进，避免弱模型永远不表态卡在同一幕。
     */
    val stageDone: Boolean = false,
    /** 自定义数值的本轮增量：key 必须是角色卡里定义过的，编造的在 apply 时丢弃。 */
    val vars: Map<String, Int> = emptyMap()
)

/**
 * 云端技能（SKILL.md）。
 *
 * [body] 是原文，下载后原样拼进系统提示词：不摘要、不截断、不改写。
 * 技能约束模型靠的就是那些具体措辞，动一个字都可能换一种行为。
 */
@Serializable
data class SkillFile(
    /** zip 里的相对路径，例如 references/engines.md */
    val path: String,
    val text: String = "",
    /** reference = 拼进提示词；manual = 只给人看；script = 源码，能看不能跑 */
    val kind: String = "reference"
)

@Serializable
data class SkillItem(
    val id: Long,
    val name: String,
    val summary: String = "",
    val body: String = "",
    val files: List<SkillFile> = emptyList(),
    val size: Long = 0,
    val author: String = "",
    val mine: Boolean = false,
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("updated_at") val updatedAt: Long = 0
)
