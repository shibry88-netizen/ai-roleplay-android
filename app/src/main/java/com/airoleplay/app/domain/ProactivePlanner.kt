package com.airoleplay.app.domain

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ProactiveConfig
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 主动消息的纯规则：何时该发、安静时段、每日上限、提示词。
 *
 * 思路参考社区里常见的 inactivity nudge：定时只负责制造一次机会，
 * 真正的内容仍然走正常模型生成，失败再用预设句兜底；默认关闭、可设免打扰与每日上限。
 */
object ProactivePlanner {

    fun hourOf(nowMs: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMs
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    fun dayKey(nowMs: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(nowMs))

    fun timeLabel(nowMs: Long): String =
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(nowMs))

    /** 支持跨午夜，例如 22 → 8；start == end 视为没有免打扰。 */
    fun inQuietHours(hour: Int, start: Int, end: Int): Boolean {
        val h = ((hour % 24) + 24) % 24
        val s = start.coerceIn(0, 23)
        val e = end.coerceIn(0, 23)
        if (s == e) return false
        return if (s < e) h in s until e else (h >= s || h < e)
    }

    fun shouldSend(
        nowMs: Long,
        lastActivityMs: Long,
        cfg: ProactiveConfig,
        sentToday: Int
    ): Boolean {
        if (!cfg.enabled) return false
        if (inQuietHours(hourOf(nowMs), cfg.quietStart, cfg.quietEnd)) return false
        if (sentToday >= cfg.dailyCap.coerceAtLeast(1)) return false
        val gapMs = nowMs - lastActivityMs
        val needMs = cfg.everyHours.coerceAtLeast(1) * 3_600_000L
        return gapMs >= needMs
    }

    fun durationLabel(minutes: Long): String {
        val m = minutes.coerceAtLeast(1)
        return when {
            m < 60 -> "$m 分钟"
            m < 1440 -> "${m / 60} 小时"
            else -> {
                val d = m / 1440
                val h = (m % 1440) / 60
                if (h > 0) "$d 天 $h 小时" else "$d 天"
            }
        }
    }

    fun fallbackLine(hour: Int): String = when (((hour % 24) + 24) % 24) {
        in 5..10 -> "……早。醒了吗？"
        in 11..13 -> "中午了，记得吃饭。"
        in 14..17 -> "下午好。……在忙吗？"
        in 18..22 -> "晚上好。今天过得怎么样？"
        else -> "还没睡吗？……我有点睡不着。"
    }

    /**
     * 轻量主动消息专用提示：带上角色设定、现在几点与隔了多久，只要 1–2 句。
     *
     * 如果这天她有自己的日程（[agendaToday]），也一并带上：
     * 让主动消息更像「她忙完自己的事想起了你」，而不是凭空冒出一句问候。
     */
    fun buildSystem(
        c: Character,
        nowMs: Long,
        lastActivityMs: Long,
        day: Int = 1,
        agendaToday: List<String> = emptyList(),
        todayDates: List<String> = emptyList()
    ): String {
        val gapMin = ((nowMs - lastActivityMs) / 60_000L).coerceAtLeast(1)
        val sb = StringBuilder()
        sb.append("你正在扮演「${c.name}」，人物设定如下，口吻与性格必须一致：\n")
        if (c.desc.isNotBlank()) sb.append("简介：${c.desc.trim().take(500)}\n")
        if (c.persona.isNotBlank()) sb.append("性格：${c.persona.trim().take(400)}\n")
        if (c.supplement.isNotBlank()) sb.append("补充设定：${c.supplement.trim().take(400)}\n")
        sb.append("\n现在是现实时间 ${timeLabel(nowMs)}，距离你们上次聊天已经过去 ${durationLabel(gapMin)}。\n")
        if (agendaToday.isNotEmpty()) {
            sb.append("剧情里今天是第 $day 天，她自己今天原本的安排：${agendaToday.joinToString("；")}。\n")
            sb.append("如果合适，可以自然带一句她正在忙或刚忙完自己的事，但不要像汇报日程，也不要编造与安排冲突的内容。\n")
        }
        if (todayDates.isNotEmpty()) {
            sb.append("今天还是：${todayDates.joinToString("、")}。\n")
            sb.append("如果合适，可以自然带一句今天的节日或纪念日，但不要像播报日历，也不要把普通节气说成大事。\n")
        }
        sb.append("请以「${c.name}」的身份主动发来一条消息：1–2 句，像真的想起对方一样自然，可以带一点动作或神态描写，符合当前时间。\n")
        sb.append("只输出角色的话与动作，不要写 <state> 状态块，不要解释设定，不要提到系统或「主动消息」。")
        return sb.toString()
    }
}
