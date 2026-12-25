package com.airoleplay.app.domain

import com.airoleplay.app.data.MemoryNode

/**
 * 记忆召回。
 *
 * 以前是 `takeLast(8)`：聊得越久，越早的事越容易被挤出窗口，表现就是「失忆」。
 * 这里换成「最近必带 + 相关度补位」——近的保证连贯，远的靠关键词把它捞回来。
 *
 * 相关度用中文二元组（bigram）重叠算。手上没有分词器和向量模型，
 * 二元组对「电影票」「医院」「生日」这类实体词已经够用，且完全可测、零成本。
 * SillyTavern 的世界书也是同一套路：关键词命中才注入，只是它由用户手写关键词。
 */
object MemoryPick {

    /** 一次注入的记忆条数上限。再多只是稀释注意力。 */
    const val MAX = 12

    /** 最近这么多条无条件带上：它们是「刚刚发生的事」，权重最高。 */
    const val RECENT = 6

    /**
     * 钉住的记忆最多带这么多条。
     *
     * 钉住的每轮必带、不占 [MAX] 的名额，所以它必须自己有个上限：
     * 用户把一百条全钉住，12 条窗口还没满，上下文就先被记忆吃光了。
     * 超出的按时间取最近的 —— 越近的钉得越晚，也就是用户当下最在意的那几条。
     */
    const val MAX_PINNED = 20

    /** 至少要命中这么多个二元组才算相关，避免一个「我们」就召回一堆无关记忆。 */
    private const val MIN_HITS = 2

    /**
     * 日期命中最多占几个补位名额。
     * 玩家说「昨天」时，那一轮可能连着聊了好几条，全带进来会挤光关键词补位；
     * 留一半名额给相关度，既带回那天的上下文，也不至于丢掉别的线索。
     */
    const val DATE_HITS_MAX = 4

    /** 高频虚词组成的二元组，命中它们没有信息量。 */
    private val STOP = setOf(
        "我们", "你们", "他们", "她们", "什么", "这个", "那个", "不是", "就是", "还是",
        "可以", "已经", "因为", "所以", "但是", "然后", "现在", "时候", "一个", "自己",
        "没有", "知道", "觉得", "这样", "那样", "怎么", "如果", "只是", "真的", "好像",
        "一样", "过来", "起来", "出来", "一下", "有点", "还有", "这里", "那里"
    )

    /**
     * 挑出本轮要注入的记忆，按时间升序返回。
     *
     * 钉住的（[MemoryNode.pinned]）永远带上，且不占 [max] 的名额；
     * 剩下的名额按「最近必带 + 相关度补位」分配。
     *
     * @param all 这一局的全部记忆（顺序不限）
     * @param query 本轮玩家说的话，用来算相关度与识别日期指代
     * @param day 当前剧情第几天；> 0 时才会按「昨天 / 12月25日」等日期召回
     * @param anchorEpochDay 剧情日历起点；给定后「具体日期」才能换算成游戏日
     */
    fun pick(
        all: List<MemoryNode>,
        query: String,
        max: Int = MAX,
        recent: Int = RECENT,
        day: Int = 0,
        anchorEpochDay: Int? = null
    ): List<MemoryNode> {
        if (all.isEmpty()) return emptyList()
        val sorted = all.sortedBy { it.ts }
        val limit = max.coerceAtLeast(1)
        // 总数还没超上限就全带：钉住的那几条本来就在里面，不必特殊处理
        if (sorted.size <= limit) return sorted

        val pinned = sorted.filter { it.pinned }.takeLast(MAX_PINNED)
        // 所有钉住的都排除在普通池外：超过 MAX_PINNED 的旧钉住项也不能借最近/相关度混回来
        val pool = sorted.filterNot { it.pinned }

        val keepRecent = pool.takeLast(recent.coerceIn(0, limit))
        val keepIds = keepRecent.map { it.id }.toHashSet()
        var room = limit - keepRecent.size
        if (room <= 0) return (pinned + keepRecent).sortedBy { it.ts }

        // 日期指代优先于泛关键词：玩家点了「昨天」「12月25日」，就把那天的记忆直接带回。
        // 只补位、不挤掉最近 6 条；去重后剩余名额再给关键词。
        val fromDate = if (day > 0) {
            val days = MemoryDate.referencedDays(query, day, anchorEpochDay)
            if (days.isEmpty()) emptyList()
            else pool.filterNot { it.id in keepIds }
                .filter { it.day in days }
                .sortedByDescending { it.ts }
                .take(minOf(DATE_HITS_MAX, room))
        } else emptyList()
        keepIds.addAll(fromDate.map { it.id })
        room -= fromDate.size

        val q = queryBigrams(query)
        val extra = if (q.isEmpty() || room <= 0) emptyList()
        else {
            // 很短的提问（比如只问「蛋糕呢」「医院」）本身只有一两个二元组，要求命中两个
            // 等于永远召回不了；这种查询改成命中一个即可。长句仍要求两个，防止泛词误召回。
            val need = if (q.size <= 1) 1 else MIN_HITS
            pool.filterNot { it.id in keepIds }
                .map { it to hits(it.text, q) }
                .filter { it.second >= need }
                .sortedWith(compareByDescending<Pair<MemoryNode, Int>> { it.second }.thenByDescending { it.first.ts })
                .take(room)
                .map { it.first }
        }

        return (pinned + keepRecent + fromDate + extra).sortedBy { it.ts }
    }

    /** 命中的二元组个数。 */
    fun hits(text: String, queryBigrams: Set<String>): Int {
        if (queryBigrams.isEmpty()) return 0
        return bigrams(recallText(text)).count { it in queryBigrams }
    }

    /**
     * 查询里的语气词不算实义内容：「蛋糕呢」的有效词只有「蛋糕」，
     * 不去掉的话「呢」会多切出一个「糕呢」，短查询就被误判成了长查询。
     */
    private val QUERY_TRAIL = setOf(
        '呢', '吗', '吧', '啊', '呀', '哦', '嘛', '么', '？', '?', '。', '.', '！', '!', '，', ','
    )

    fun queryBigrams(s: String): Set<String> =
        bigrams(s.trim().trimEnd { it in QUERY_TRAIL || it.isWhitespace() })

    /**
     * 记忆原文末尾带着「（[m]50 [d]20…）」这串数值，参与匹配只会制造噪音：
     * 用户提到一个数字就可能莫名召回一堆旧记忆。打分前把它剥掉。
     */
    private val STATE_TAIL = Regex("""（\[m\][^）]*）\s*$""")

    fun recallText(s: String): String = s.replace(STATE_TAIL, "").lowercase()

    /** 中文/字母数字的二元组集合。标点与空白先剔掉，否则「，」会把两句话粘成一个假词。 */
    fun bigrams(s: String): Set<String> {
        val clean = s.filter { it.isLetterOrDigit() }.lowercase()
        if (clean.length < 2) return emptySet()
        val out = HashSet<String>(clean.length)
        for (i in 0..clean.length - 2) {
            val g = clean.substring(i, i + 2)
            if (g !in STOP) out += g
        }
        return out
    }
}
