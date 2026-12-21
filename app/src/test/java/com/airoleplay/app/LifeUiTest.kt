package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.AgendaItem
import com.airoleplay.app.data.LifeConfig
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.screens.StoryCalendarDialog
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * 角色生活（日程 + 亲密度）的界面渲染与 ViewModel 接线。
 *
 * 和 StoryCalendarUiTest 一样只做渲染冒烟与数据落盘验证：
 * 弹窗里能看到「她自己的事」、手动标记、添加/删除入口与亲密度标签；
 * ViewModel 能铺两周日程、手动增删、记住功能开关。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class LifeUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))

    @Test
    fun dialogShowsAgendaItemsAndIntimacy() {
        rule.setContent {
            JingTheme {
                StoryCalendarDialog(
                    anchorEpochDay = anchor,
                    day = 3,
                    minuteOfDay = 12 * 60,
                    plans = emptyList(),
                    onDismiss = {},
                    onSetStart = {},
                    onJumpDay = {},
                    agenda = listOf(
                        AgendaItem(id = "a1", text = "去图书馆还书", day = 3, period = "下午"),
                        AgendaItem(id = "a2", text = "去看牙医", day = 3, period = "上午", manual = true)
                    ),
                    intimacy = 55,
                    onAddAgenda = { _, _, _ -> },
                    onDeleteAgenda = {}
                )
            }
        }
        rule.onNodeWithText("她自己的事").assertExists()
        rule.onNodeWithText("· 下午 去图书馆还书").assertExists()
        rule.onNodeWithText("· 上午 去看牙医（我加的）").assertExists()
        rule.onNodeWithText("＋ 添加").assertExists()
        rule.onNodeWithTag("agendaDel_a1").assertExists()
        rule.onNodeWithTag("agendaDel_a2").assertExists()
        rule.onNodeWithText("亲密度：Lv.2 熟稔 55/100", substring = true).assertExists()
    }

    @Test
    fun dialogShowsEmptyAgendaPlaceholder() {
        rule.setContent {
            JingTheme {
                StoryCalendarDialog(
                    anchorEpochDay = anchor,
                    day = 3,
                    minuteOfDay = 12 * 60,
                    plans = emptyList(),
                    onDismiss = {},
                    onSetStart = {},
                    onJumpDay = {}
                )
            }
        }
        rule.onNodeWithText("这天她没有额外安排。").assertExists()
        // 没有传回调时不显示添加入口
        rule.onNodeWithTag("agendaAdd").assertDoesNotExist()
    }

    @Test
    fun viewModelEnsuresAgendaAndAllowsManualEdits() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        val chatId = model.startChat("c_livia", "莉薇娅")
        val saveId = model.store.chat(chatId)!!.saveId!!

        model.ensureAgenda(chatId)
        val save = model.store.save(saveId)!!
        assertEquals(1, save.agendaFrom)
        assertEquals(save.day + AgendaBook.WINDOW - 1, save.agendaThrough)
        assertTrue(AgendaBook.today(save.agenda, save.day).isNotEmpty())

        // 手动添加：去空白、保留时段、标 manual
        model.addAgendaItem(chatId, save.day, "上午", "  去看牙医  ")
        val afterAdd = model.store.save(saveId)!!
        val manual = afterAdd.agenda.firstOrNull { it.manual }
        assertTrue(manual != null)
        assertEquals("去看牙医", manual!!.text)
        assertEquals("上午", manual.period)

        // 空文本忽略
        val count = afterAdd.agenda.size
        model.addAgendaItem(chatId, save.day, "下午", "   ")
        assertEquals(count, model.store.save(saveId)!!.agenda.size)

        // 非法时段回落到「全天」
        model.addAgendaItem(chatId, save.day + 1, "半夜", "睡不着")
        val fallback = model.store.save(saveId)!!.agenda.first { it.text == "睡不着" }
        assertEquals(AgendaBook.PERIOD_ALL, fallback.period)
        assertEquals(save.day + 1, fallback.day)

        // 删除（自动与手动都可删）
        val auto = AgendaBook.today(afterAdd.agenda, save.day).firstOrNull { !it.manual }
        if (auto != null) {
            model.deleteAgendaItem(chatId, auto.id)
            assertFalse(model.store.save(saveId)!!.agenda.any { it.id == auto.id })
        }
        model.deleteAgendaItem(chatId, manual.id)
        assertFalse(model.store.save(saveId)!!.agenda.any { it.id == manual.id })
    }

    @Test
    fun lifeConfigPersistsAcrossStoreInstances() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        // 默认两个功能都开启
        assertEquals(LifeConfig(), model.store.lifeConfig.value)

        model.saveLifeConfig(LifeConfig(incidentsEnabled = false, agendaEnabled = false))
        val fresh = AppViewModel(app, quiet = true)
        assertFalse(fresh.store.lifeConfig.value.incidentsEnabled)
        assertFalse(fresh.store.lifeConfig.value.agendaEnabled)

        // 恢复默认，避免影响同一进程里的其他用例
        model.saveLifeConfig(LifeConfig())
        assertTrue(AppViewModel(app, quiet = true).store.lifeConfig.value.agendaEnabled)
    }
}
