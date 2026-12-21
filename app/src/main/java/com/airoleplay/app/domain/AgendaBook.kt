package com.airoleplay.app.domain

import com.airoleplay.app.data.AgendaItem
import com.airoleplay.app.data.DateEntry

/**
 * 角色自己的日程：她不是只在你发消息时才存在，也有自己的课、工作、差事和日常。
 *
 * 设计参考：
 *  - Stanford Generative Agents 的「每日计划」：角色每天有自己的安排，计划进入记忆/提示词；
 *  - MoFox 日程系统 / MaiBot LifeSimulationPlugin：固定作息 + 按人设填充活动；
 *  - 星野 / Talkie 的「事件羁绊」：关系阶段与内容解锁相关。
 *
 * 这里的取舍：
 *  - **不额外调模型**：按角色卡文本识别生活类型（学生 / 职场 / 古风奇幻 / 创作者 / 医护教师 / 日常），
 *    用「存档 id + 角色 id + 日期」做确定性种子选活动。同一局同一天永远得到同一份安排，
 *    零延迟、零 token、离线可用；提示词里允许模型结合世界观等义改写，不要求照念；
 *  - 一次铺 [WINDOW] 天（今天起 14 天），存在存档里；用户可手动增删，
 *    已生成的日期不会因为删掉一条又被自动补回来；
 *  - 时间口径只看剧情天数 [com.airoleplay.app.data.SaveSlot.day]，不读系统时间；
 *    有剧情日历时用公历星期决定工作日/周末，没有日历时按第 N 天循环。
 */
object AgendaBook {

    /** 一次铺多少天的日程。两周足够覆盖日历翻页与「明天她有事」的预告。 */
    const val WINDOW = 14
    const val PERIOD_ALL = "全天"
    val PERIODS = listOf("上午", "下午", "晚上", PERIOD_ALL)

    private data class Act(val period: String, val text: String)

    enum class Theme(val label: String) {
        FANTASY("古风奇幻"),
        STUDENT("学生"),
        OFFICE("职场"),
        ARTIST("创作者"),
        CAREGIVER("医护/教师"),
        DAILY("日常")
    }

    private val THEME_KEYS: Map<Theme, List<String>> = mapOf(
        Theme.FANTASY to listOf(
            "修仙", "仙", "宗门", "师门", "师父", "剑", "江湖", "侠", "妖", "魔", "神族",
            "龙", "魔法", "巫师", "骑士", "精灵", "王", "帝", "公主", "将军", "古风",
            "异世界", "冒险者", "猎人", "灵根", "城邦", "书院"
        ),
        Theme.STUDENT to listOf(
            "学生", "校园", "教室", "宿舍", "同学", "大学", "高中", "初中", "小学",
            "同桌", "社团", "考试", "作业", "学长", "学姐", "学弟", "学妹", "校服", "早课"
        ),
        Theme.OFFICE to listOf(
            "公司", "上班", "同事", "老板", "加班", "职场", "办公室", "秘书", "总裁",
            "员工", "实习", "项目", "会议", "工位", "打卡", "方案", "社畜"
        ),
        Theme.ARTIST to listOf(
            "画师", "画家", "插画", "歌手", "演员", "音乐", "乐队", "钢琴", "吉他",
            "摄影", "作家", "写手", "小说家", "导演", "设计", "舞者", "舞蹈", "偶像", "主播", "剧本"
        ),
        Theme.CAREGIVER to listOf(
            "医生", "护士", "老师", "教师", "警察", "消防", "值班", "查房", "批改",
            "病人", "讲台", "教书", "班主任", "急诊", "上课"
        )
    )

    private val ACTS: Map<Theme, Pair<List<Act>, List<Act>>> = mapOf(
        Theme.STUDENT to Pair(
            listOf(
                Act("上午", "去上早课"), Act("上午", "在教室自习"),
                Act("下午", "去图书馆还书"), Act("下午", "参加社团活动"), Act("下午", "赶小组作业"),
                Act("晚上", "去食堂吃饭再回宿舍"), Act("晚上", "在宿舍整理笔记")
            ),
            listOf(
                Act("上午", "睡到自然醒再收拾房间"), Act("上午", "去文具店补给"),
                Act("下午", "和朋友出去逛一圈"), Act("下午", "在图书馆泡一下午"),
                Act("晚上", "看部电影早点睡"), Act("晚上", "把落下的作业补完")
            )
        ),
        Theme.OFFICE to Pair(
            listOf(
                Act("上午", "赶在打卡前到公司"), Act("上午", "开早会"),
                Act("下午", "处理手头的工作"), Act("下午", "赶一份方案"),
                Act("晚上", "加班核对数据"), Act("晚上", "下班顺路买菜")
            ),
            listOf(
                Act("上午", "在家补觉"), Act("上午", "去早市买菜"),
                Act("下午", "收拾屋子"), Act("下午", "去健身房"),
                Act("晚上", "约朋友吃饭"), Act("晚上", "在家看剧放松")
            )
        ),
        Theme.FANTASY to Pair(
            listOf(
                Act("上午", "在院中练剑"), Act("上午", "去集市采买"),
                Act("下午", "去宗门交差"), Act("下午", "替人跑一趟腿"),
                Act("晚上", "在灯下抄录旧卷"), Act("晚上", "在屋顶吹风")
            ),
            listOf(
                Act("上午", "去山里散心"), Act("上午", "逛旧货摊"),
                Act("下午", "去常去的茶肆坐坐"), Act("下午", "给旧友写信"),
                Act("晚上", "在月下独坐"), Act("晚上", "整理随身物件")
            )
        ),
        Theme.ARTIST to Pair(
            listOf(
                Act("上午", "改稿"), Act("上午", "练琴"),
                Act("下午", "去取颜料"), Act("下午", "拍摄素材"),
                Act("晚上", "整理作品集"), Act("晚上", "去小场地听演出")
            ),
            listOf(
                Act("上午", "睡个懒觉再找灵感"), Act("上午", "逛展"),
                Act("下午", "约人拍一组照片"), Act("下午", "画一下午"),
                Act("晚上", "剪片子"), Act("晚上", "看场电影")
            )
        ),
        Theme.CAREGIVER to Pair(
            listOf(
                Act("上午", "查房"), Act("上午", "备课"),
                Act("下午", "值班"), Act("下午", "批改作业"),
                Act("晚上", "整理记录"), Act("晚上", "准备明天的材料")
            ),
            listOf(
                Act("上午", "补觉"), Act("上午", "去市场买菜"),
                Act("下午", "陪家里人"), Act("下午", "收拾屋子"),
                Act("晚上", "看书早睡"), Act("晚上", "准备下周的事")
            )
        ),
        Theme.DAILY to Pair(
            listOf(
                Act("上午", "去买菜"), Act("上午", "收拾屋子"),
                Act("下午", "出门办点事"), Act("下午", "去常去的店坐一会儿"),
                Act("晚上", "做晚饭"), Act("晚上", "看一会儿书")
            ),
            listOf(
                Act("上午", "洗晒被子"), Act("上午", "睡个懒觉"),
                Act("下午", "去公园走走"), Act("下午", "逛超市"),
                Act("晚上", "约朋友吃饭"), Act("晚上", "在家看部电影")
            )
        )
    )

    /** 按角色卡文本猜一个生活类型。没有任何关键词时落到日常。 */
    fun themeOf(text: String): Theme {
        if (text.isBlank()) return Theme.DAILY
        var best: Theme = Theme.DAILY
        var bestScore = 0
        Theme.entries.forEach { theme ->
            val keys = THEME_KEYS[theme].orEmpty()
            val score = keys.sumOf { k -> if (text.contains(k)) k.length.coerceAtLeast(1) else 0 }
            if (score > bestScore) {
                bestScore = score
                best = theme
            }
        }
        return best
    }

    private fun actsOf(theme: Theme, weekend: Boolean): List<Act> {
        val pair = ACTS[theme] ?: ACTS.getValue(Theme.DAILY)
        return if (weekend) pair.second else pair.first
    }

    /** 公历星期（1=周一..7=周日）；没启用日历时按第 1 天为周一循环。 */
    fun weekdayOf(day: Int, anchorEpochDay: Int?): Int {
        val date = StoryCalendar.dateOf(day, anchorEpochDay)
        return date?.dayOfWeek?.value ?: (((day.coerceAtLeast(1) - 1) % 7) + 1)
    }

    private fun mix(seed: String, day: Int, salt: Int): Int {
        var h = seed.hashCode()
        h = h * 31 + day
        h = h * 31 + salt
        h = h xor (h ushr 16)
        h *= 0x7feb352d
        h = h xor (h ushr 15)
        return h and 0x7fffffff
    }

    /**
     * 某一天自动生成的安排：工作日 1 件、周末 2 件；同一 seed + day 永远一致。
     *
     * 如果这一天是生日、纪念日或主要节日（[DateBook.specialAgenda]），
     * 就用一条「今天是……，想留出时间好好过」的全天安排替换普通日程；
     * 节气与普通科普日不替换。
     */
    fun generatedFor(
        seed: String,
        theme: Theme,
        day: Int,
        anchorEpochDay: Int?,
        entries: List<DateEntry> = emptyList(),
        builtins: Boolean = false
    ): List<AgendaItem> {
        if (entries.isNotEmpty() || builtins) {
            val specials = DateBook.specialAgenda(entries, day, anchorEpochDay, builtins)
            if (specials.isNotEmpty()) {
                return specials.mapIndexed { i, occ ->
                    AgendaItem(
                        id = "ag_sp_${day}_$i",
                        text = "今天是${occ.text}，想留出时间好好过",
                        day = day,
                        period = PERIOD_ALL,
                        manual = false
                    )
                }
            }
        }
        val weekday = weekdayOf(day, anchorEpochDay)
        val weekend = weekday >= 6
        val pool = actsOf(theme, weekend)
        if (pool.isEmpty()) return emptyList()
        val want = if (weekend) 2 else 1
        val picked = mutableListOf<Act>()
        var salt = 0
        while (picked.size < want && salt < 24) {
            val idx = mix(seed, day, salt) % pool.size
            val act = pool[idx]
            if (picked.none { it.text == act.text }) picked += act
            salt++
        }
        return picked.mapIndexed { i, act ->
            AgendaItem(id = "ag_${day}_$i", text = act.text, day = day, period = act.period, manual = false)
        }
    }

    data class Ensured(
        val items: List<AgendaItem>,
        val from: Int,
        val through: Int
    )

    /** 把日程按日期、时段排好。 */
    fun sorted(items: List<AgendaItem>): List<AgendaItem> =
        items.sortedWith(compareBy<AgendaItem>({ it.day }, { periodIndex(it.period) }, { it.createdAt }, { it.id }))

    private fun periodIndex(p: String): Int = when (p) {
        "上午" -> 0
        "下午" -> 1
        "晚上" -> 2
        else -> 3
    }

    /**
     * 保证从 [day] 起 [WINDOW] 天内都有日程。
     *
     * - 窗口外（跳得比已生成区间更远或更早）→ 重新铺一段窗口，保留手动项；
     * - 窗口尾部不足 → 只补新的几天；
     * - 用户删掉某天的自动项不会被补回来，因为那天已在 [through] 之内。
     */
    fun ensure(
        items: List<AgendaItem>,
        from: Int,
        through: Int,
        seed: String,
        theme: Theme,
        day: Int,
        anchorEpochDay: Int?,
        entries: List<DateEntry> = emptyList(),
        builtins: Boolean = false
    ): Ensured {
        val d = day.coerceAtLeast(1)
        val targetEnd = d + WINDOW - 1
        // 早于昨天的自动日程清掉，避免存档随天数无限增长；手动项也只在窗口前后滚动时
        // 按同一条规则保留最近一天，所以记录的覆盖起点要跟着后移，否则会出现
        // 「from 说覆盖、实际中间缺了几天」的假覆盖。
        val kept = items.filter { it.day >= d - 1 }.toMutableList()
        val keptFrom = maxOf(from, d - 1)
        val inWindow = from >= 1 && through >= 1 && d >= from && through >= d
        if (!inWindow || through >= targetEnd) {
            if (inWindow && through >= targetEnd) return Ensured(sorted(kept), keptFrom, through)
            // 重新铺窗口：清掉旧窗口的自动项（保留手动项与最近一天）
            kept.removeAll { !it.manual && it.day >= d }
            val newItems = mutableListOf<AgendaItem>()
            for (x in d..targetEnd) {
                if (kept.none { it.day == x && !it.manual }) {
                    newItems += generatedFor(seed, theme, x, anchorEpochDay, entries, builtins)
                }
            }
            kept += newItems
            return Ensured(sorted(kept), d, targetEnd)
        }
        // 在窗口内但尾部不足：从 through+1 补到 targetEnd
        val newItems = mutableListOf<AgendaItem>()
        for (x in (through + 1)..targetEnd) {
            if (kept.none { it.day == x && !it.manual }) {
                newItems += generatedFor(seed, theme, x, anchorEpochDay, entries, builtins)
            }
        }
        kept += newItems
        return Ensured(sorted(kept), keptFrom, targetEnd)
    }

    fun today(items: List<AgendaItem>, day: Int): List<AgendaItem> =
        sorted(items.filter { it.day == day })

    fun tomorrow(items: List<AgendaItem>, day: Int): List<AgendaItem> =
        sorted(items.filter { it.day == day + 1 })

    /** 进提示词的一行：「下午 去图书馆还书」；全天事项不带前缀。 */
    fun line(item: AgendaItem): String {
        val t = item.text.trim()
        val p = item.period.trim()
        return if (p.isEmpty() || p == PERIOD_ALL) t else "$p $t"
    }

    /**
     * 提示词里的【她自己的事】段落。空列表返回空列表（整段不出现）。
     *
     * 强提示只在当天第一轮出现：她主动提起一件即可，不要像汇报日程一样全念出来；
     * 之后降为背景，避免每轮复读。
     */
    fun promptLines(
        today: List<AgendaItem>,
        tomorrow: List<AgendaItem>,
        strong: Boolean,
        owner: String
    ): List<String> {
        if (today.isEmpty() && tomorrow.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        val who = owner.trim().ifBlank { "她" }
        out += if (who == "她") "【她自己的事】（她自己的生活安排，不是和玩家的约定）"
        else "【她自己的事】（$who 自己的生活安排，不是和玩家的约定）"
        if (today.isNotEmpty()) out += "今天：" + today.joinToString("；") { line(it) }
        if (tomorrow.isNotEmpty()) out += "明天：" + tomorrow.joinToString("；") { line(it) }
        if (today.isNotEmpty()) {
            if (strong) {
                out += "今天第一轮还没提过自己的安排：请让她在回复里自然、主动地提起其中一件（用她自己的话，不要照念，也不要一次把列出来的事全说完）。她有自己要做的事，不必等玩家先问。"
            } else {
                out += "今天已经提过自己的安排：除非话题相关，否则不要每轮重复提起。"
            }
        }
        return out
    }

    fun addManual(items: List<AgendaItem>, item: AgendaItem): List<AgendaItem> =
        sorted(items + item)

    fun remove(items: List<AgendaItem>, id: String): List<AgendaItem> =
        items.filterNot { it.id == id }
}
