package com.airoleplay.app

import android.app.Application
import android.content.res.Configuration
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.screens.ChatScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.StatSection
import com.airoleplay.app.ui.screens.StatsDialog
import com.airoleplay.app.ui.screens.ThemeScreen
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.JingTheme
import com.airoleplay.app.ui.theme.Palettes
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 窄屏 + 大字号。
 *
 * 320dp 是国产机型里还能见到的最窄一档，1.35 倍是系统「大字体」的常见档位。
 * 这两个叠在一起才是真正的下限：顶栏三个胶囊、主题卡的名字与「使用中」、
 * 设置项的标题与摘要，都会在这一档露出裁切与重叠。
 *
 * 截图不是拿来好看的，是拿来对照的——改完布局要和这里比一眼。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w320dp-h640dp-xxhdpi")
class AdaptiveShot {

    @get:Rule
    val rule = createComposeRule()

    @Before
    fun bigFont() {
        val res = ApplicationProvider.getApplicationContext<Application>().resources
        val cfg = Configuration(res.configuration)
        cfg.fontScale = 1.35f
        res.updateConfiguration(cfg, res.displayMetrics)
    }

    private val affinity = StatDef(
        key = "affinity", name = "好感", start = 20, pace = 4,
        bands = listOf("只答必要的话", "会搭话", "愿意靠近", "主动挽住你")
    )

    @Test
    fun chatNarrow() {
        Ink.apply(Palettes.first { it.key == "miuix_light" })
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        val base = vm.store.character("c_livia")!!
        vm.store.upsertCharacter(base.copy(stats = listOf(affinity)))
        val chatId = vm.startChat("c_livia", base.name)
        val store = vm.store
        store.upsertChat(
            store.chat(chatId)!!.copy(
                messages = listOf(
                    ChatMessage(id = "t1", role = "user", text = "今晚还走那条航线吗？", ts = 1),
                    ChatMessage(id = "t2", role = "ai", text = "「照旧。你要是怕，就别跟。」", speakerId = "c_livia", speakerName = base.name, ts = 2)
                )
            )
        )
        rule.setContent { JingTheme { ChatScreen(vm, chatId, {}, {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/26-adapt-chat-320.png")
    }

    @Test
    fun statsDialogNarrow() {
        Ink.apply(Palettes.first { it.key == "imessage_light" })
        rule.setContent {
            JingTheme {
                StatsDialog(
                    stats = listOf(
                        affinity,
                        StatDef(key = "alert", name = "警戒", start = 70, pace = 4, bands = listOf("松懈", "留意", "戒备", "敌意"))
                    ),
                    state = CharState(vars = mapOf("affinity" to 46, "alert" to 62)),
                    onAdjust = { _, _ -> },
                    onClose = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot())[1].captureRoboImage("build/shots/26-adapt-stats.png")
    }

    @Test
    fun themeNarrow() {
        Ink.apply(Palettes.first { it.key == "glass_light" })
        rule.setContent { JingTheme { ThemeScreen(onBack = {}) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/26-adapt-theme-320.png")
    }

    /** 编辑页里的「自定义数值」卡片：名字、范围、幅度、起点阶段都要在一行里放得下。 */
    @Test
    fun statEditorCard() {
        Ink.apply(Palettes.first { it.key == "mojin" })
        rule.setContent {
            JingTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(Ink.Bg).padding(20.dp)
                ) {
                    StatSection(
                        stats = listOf(
                            affinity,
                            StatDef(key = "alert", name = "警戒", start = 70, pace = 2, bands = listOf("松懈", "留意", "戒备", "敌意"))
                        ),
                        onChange = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/26-stat-editor.png")
    }

    @Test
    fun settingsNarrow() {
        Ink.apply(Palettes.first { it.key == "imessage_dark" })
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app, quiet = true)
        rule.setContent { JingTheme { SettingsScreen(vm) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/26-adapt-settings-320.png")
    }
}
