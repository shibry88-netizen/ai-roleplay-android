package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.ProactivePlanner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 亲密程度与「她自己的事」在提示词里的注入。
 *
 * 不传参数时两段都不出现，保证老行为与旧测试不受影响；
 * 传了才出现，并且位置要对（日程在时间之后、状态值之后才写亲密程度）。
 */
class LifePromptTest {

    private fun build(
        intimacy: Int? = null,
        agendaToday: List<String> = emptyList(),
        agendaStrong: Boolean = false,
        agendaTomorrow: List<String> = emptyList(),
        agendaOwner: String = ""
    ): String = Prompt.build(
        name = "林晚桐",
        desc = "",
        persona = "",
        scenario = "",
        greeting = "",
        example = "",
        state = CharState(),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = false,
        intimacy = intimacy,
        agendaToday = agendaToday,
        agendaStrong = agendaStrong,
        agendaTomorrow = agendaTomorrow,
        agendaOwner = agendaOwner
    )

    @Test
    fun defaultsOmitBothSections() {
        val s = build()
        assertFalse(s.contains("【亲密程度】"))
        assertFalse(s.contains("【她自己的事】"))
    }

    @Test
    fun intimacySectionShowsTierAndHint() {
        val s = build(intimacy = 55)
        assertTrue(s.contains("【亲密程度】"))
        assertTrue(s.contains("Lv.2 熟稔（55/100）"))
        assertTrue(s.contains("会主动分享日常"))
        // 亲密程度应当排在状态值之后，才压得住数值默认倾向
        val stateAt = s.indexOf("【当前状态值】")
        val intimacyAt = s.indexOf("【亲密程度】")
        val ruleAt = s.indexOf("【表演要求】")
        assertTrue(stateAt >= 0 && intimacyAt > stateAt)
        assertTrue(ruleAt > intimacyAt)
    }

    @Test
    fun agendaSectionShowsTodayTomorrowAndStrongHint() {
        val strong = build(
            agendaToday = listOf("下午 去图书馆还书"),
            agendaTomorrow = listOf("上午 去上早课"),
            agendaStrong = true,
            agendaOwner = "林晚桐"
        )
        assertTrue(strong.contains("【她自己的事】（林晚桐 自己的生活安排，不是和玩家的约定）"))
        assertTrue(strong.contains("今天：下午 去图书馆还书"))
        assertTrue(strong.contains("明天：上午 去上早课"))
        assertTrue(strong.contains("主动地提起其中一件"))
        // 日程在时间之后、状态值之前
        val agendaAt = strong.indexOf("【她自己的事】")
        val stateAt = strong.indexOf("【当前状态值】")
        assertTrue(agendaAt >= 0 && agendaAt < stateAt)

        val weak = build(agendaToday = listOf("下午 去图书馆还书"), agendaStrong = false)
        assertTrue(weak.contains("【她自己的事】（她自己的生活安排，不是和玩家的约定）"))
        assertTrue(weak.contains("不要每轮重复提起"))
        assertFalse(weak.contains("主动地提起其中一件"))
    }

    @Test
    fun proactiveSystemMentionsAgendaOnlyWhenPresent() {
        val c = Character(id = "c", name = "林晚桐", desc = "学生", persona = "安静")
        val now = 1_700_000_000_000L
        val plain = ProactivePlanner.buildSystem(c, now, now - 3600_000L)
        assertFalse(plain.contains("原本的安排"))

        val withAgenda = ProactivePlanner.buildSystem(
            c, now, now - 3600_000L, day = 3, agendaToday = listOf("下午 去图书馆还书")
        )
        assertTrue(withAgenda.contains("剧情里今天是第 3 天"))
        assertTrue(withAgenda.contains("下午 去图书馆还书"))
        assertTrue(withAgenda.contains("不要像汇报日程"))
        assertTrue(withAgenda.contains("请以「林晚桐」的身份主动发来一条消息"))
    }
}
