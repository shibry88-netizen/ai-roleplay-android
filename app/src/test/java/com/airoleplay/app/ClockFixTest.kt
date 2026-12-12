package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.ClockFixDialog
import com.airoleplay.app.ui.screens.stepClock
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 手动校正时间。
 *
 * 存在的理由：解析器再严也有漏网的说法（「还陪我看了整整一天的电影」被算成
 * 又过了一天），而自动推进是条单行道。这里必须保证：能往回拨、能在零点进/退天、
 * 越界夹紧，而且不会顺手改动别的东西。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class ClockFixTest {

    @get:Rule
    val rule = createComposeRule()

    /** 渲染：初始值、两个步进器、按钮都在。交互由 [stepClock] 的单测覆盖。 */
    @Test
    fun dialogShowsCurrentClock() {
        rule.setContent {
            JingTheme {
                ClockFixDialog(day = 4, minuteOfDay = 555, onDismiss = {}, onConfirm = { _, _ -> })
            }
        }
        rule.onNodeWithText("校正时间").assertExists()
        rule.onNodeWithText("第 4 天").assertExists()
        rule.onNodeWithText("09:15").assertExists()
        rule.onNodeWithTag("clockDayMinus").assertExists()
        rule.onNodeWithTag("clockDayPlus").assertExists()
        rule.onNodeWithTag("clockMinuteMinus").assertExists()
        rule.onNodeWithTag("clockMinutePlus").assertExists()
        rule.onNodeWithText("没改动").assertExists()
    }

    /** 钟点跨零点：00:00 退 15 分钟 → 前一天 23:45；第 1 天则停在 00:00。 */
    @Test
    fun clockStepRollsOverMidnight() {
        assertEquals(2 to (23 * 60 + 45), stepClock(3, 0, -15))
        assertEquals(4 to (0 * 60 + 0), stepClock(3, 23 * 60 + 45, 15))
        // 边界：不能退到第 0 天，也不能越过第 9999 天
        assertEquals(1 to 0, stepClock(1, 0, -15))
        assertEquals(9999 to (23 * 60 + 59), stepClock(9999, 23 * 60 + 59, 15))
    }

    /** 没有改动时按钮不可用，避免玩家以为点了会怎样。 */
    @Test
    fun noChangeMeansNothingToSave() {
        var saved: Pair<Int, Int>? = null
        rule.setContent {
            JingTheme {
                ClockFixDialog(day = 2, minuteOfDay = 480, onDismiss = {}, onConfirm = { d, m ->
                    saved = d to m
                })
            }
        }
        rule.onNodeWithText("没改动").assertExists()
        rule.onNodeWithText("没改动").performClick()
        assertEquals(null, saved)
    }

    /** 存档真的被改：往回拨生效，越界夹紧，且不碰状态值。 */
    @Test
    fun setClockWritesSaveAndClamps() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        val chatId = model.startChat("c_livia", "莉薇娅")
        val chat = model.store.chat(chatId)!!
        val before = model.store.save(chat.saveId)!!
        val shameBefore = before.state.shame

        model.setClock(chatId, 4, 555)
        assertEquals(4, model.store.save(chat.saveId)!!.day)

        // 往回拨：自动推进禁止，但校正必须允许
        model.setClock(chatId, 2, 9 * 60 + 15)
        val back = model.store.save(chat.saveId)!!
        assertEquals(2, back.day)
        assertEquals(555, back.minuteOfDay)

        // 越界：天数最小 1，钟点夹在 0..1439
        model.setClock(chatId, 0, -30)
        val clamped = model.store.save(chat.saveId)!!
        assertEquals(1, clamped.day)
        assertEquals(0, clamped.minuteOfDay)

        // 只改时间，不动状态值
        assertEquals(shameBefore, clamped.state.shame)
    }
}
