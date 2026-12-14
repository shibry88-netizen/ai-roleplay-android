package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.screens.StoryCalendarDialog
import com.airoleplay.app.ui.theme.JingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class CalendarShot {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun calendarDialog() {
        val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))
        rule.setContent {
            JingTheme {
                StoryCalendarDialog(
                    anchorEpochDay = anchor,
                    day = 3,
                    minuteOfDay = 21 * 60 + 40,
                    plans = listOf(
                        Plan(id = "p1", text = "去露营", dueDay = 3, createdDay = 1),
                        Plan(id = "p2", text = "准备圣诞礼物", dueDay = 5, createdDay = 1)
                    ),
                    onDismiss = {}, onSetStart = {}, onJumpDay = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/calendar-dialog.png")
    }

    @Test
    fun chatWithCalendarHeader() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        val chatId = model.startChat("c_livia", "莉薇娅")
        model.setCalendarStart(chatId, StoryCalendar.epochDay(LocalDate.of(2024, 12, 21)))
        model.setClock(chatId, 3, 21 * 60 + 40)
        rule.setContent {
            JingTheme {
                ChatScreen(model, chatId, {}, {})
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/chat-calendar.png")
    }
}
