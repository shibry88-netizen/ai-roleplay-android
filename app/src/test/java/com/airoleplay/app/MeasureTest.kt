package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.ui.screens.CharacterScreen
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class MeasureTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun bounds() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        rule.setContent { JingTheme { CharacterScreen(vm, "c_livia", {}, {}, {}, {}, {}) } }
        rule.waitForIdle()
        listOf("开始对话", "编辑", "删除", "记忆 0").forEach { t ->
            val n = rule.onNodeWithText(t).fetchSemanticsNode()
            println("NODE $t -> ${n.boundsInRoot} size=${n.size}")
        }
        val root = rule.onNodeWithText("角色描述").fetchSemanticsNode()
        println("DESC -> ${root.boundsInRoot}")
    }
}
