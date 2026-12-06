package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.ScreenHeader
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import com.airoleplay.app.ui.theme.Palette
import com.airoleplay.app.ui.theme.Palettes

/**
 * 主题选择。
 *
 * 点一下立刻换，不做「预览 + 确认」——颜色这种东西，看到才知道喜不喜欢。
 * 深色四套在上，浅色四套在下。
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dark = Palettes.filter { it.dark }
    val light = Palettes.filterNot { it.dark }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ScreenHeader("外观", "选一套喜欢的底色", onBack = onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 8.dp, 20.dp, 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { GroupLabel("深色") }
                items(dark) { p ->
                    ThemeRow(p, Ink.key == p.key) { Ink.apply(ctx, p) }
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    GroupLabel("浅色")
                }
                items(light) { p ->
                    ThemeRow(p, Ink.key == p.key) { Ink.apply(ctx, p) }
                }
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = TextStyle(fontFamily = Display, fontSize = 15.sp, color = Ink.TextDim))
        Spacer(Modifier.size(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Ink.LineSoft))
    }
}

@Composable
private fun ThemeRow(p: Palette, active: Boolean, onPick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.Bg)
            .border(1.dp, if (active) Ink.Gold else Ink.Line, RoundedCornerShape(18.dp))
            .clickable { onPick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 小样：底、卡、强调、正文，一眼看出这套色的性格
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(p.Surface)
                .border(1.dp, p.Line, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 22.dp, height = 3.dp).clip(CircleShape).background(p.Gold))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(width = 16.dp, height = 3.dp).clip(CircleShape).background(p.Text.copy(alpha = 0.7f)))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(width = 12.dp, height = 3.dp).clip(CircleShape).background(p.TextFaint))
            }
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = TextStyle(fontFamily = Display, fontSize = 16.sp, color = p.Text))
            Text(p.caption, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = p.TextFaint))
        }
        if (active) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(p.Gold),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", style = TextStyle(fontSize = 11.sp, color = p.OnGold))
            }
        }
    }
}
