package com.airoleplay.app.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 一套完整色板。
 *
 * 名字沿用「墨 / 纸」这一路，是因为界面本身的语汇是水墨：底色是纸或夜，
 * 强调色是金缮的漆。八个主题共用同一组语义槽位，换主题只换值，不换布局。
 */
data class Palette(
    val key: String,
    val name: String,
    val caption: String,
    val dark: Boolean,

    val Bg: Color,
    val BgGlow: Color,
    val Surface: Color,
    val SurfaceHi: Color,
    val SurfaceMax: Color,
    val Line: Color,
    val LineSoft: Color,

    val Gold: Color,
    val GoldBright: Color,
    val GoldDeep: Color,
    val OnGold: Color,

    val Text: Color,
    val TextDim: Color,
    val TextFaint: Color,

    val Rose: Color,
    val Sage: Color,
    val Blue: Color,

    /** 底部栏 */
    val Bar: Color,
    /** 比 Surface 更沉一档的卡片，用于输入框、代码块 */
    val Card: Color,
    /** AI 气泡底色 */
    val Bubble: Color,
    /** 叠在任意底色上的细白线（深色）或细黑线（浅色） */
    val Glass: Color
)

private val Mojin = Palette(
    key = "mojin", name = "墨金", caption = "夜底，金缮", dark = true,
    Bg = Color(0xFF07070A), BgGlow = Color(0xFF15100B),
    Surface = Color(0xFF121216), SurfaceHi = Color(0xFF191920), SurfaceMax = Color(0xFF22222B),
    Line = Color(0xFF26262E), LineSoft = Color(0xFF1C1C22),
    Gold = Color(0xFFD7B57C), GoldBright = Color(0xFFF0D6A6), GoldDeep = Color(0xFF8A6B3C),
    OnGold = Color(0xFF171207),
    Text = Color(0xFFEDE9E1), TextDim = Color(0xFF9C968A), TextFaint = Color(0xFF615D57),
    Rose = Color(0xFFCE7C6C), Sage = Color(0xFF83A98F), Blue = Color(0xFF7E93B8),
    Bar = Color(0xF20A0A0C), Card = Color(0xFF101015), Bubble = Color(0xFF141419),
    Glass = Color(0x33FFFFFF)
)

private val Danye = Palette(
    key = "danye", name = "靛夜", caption = "深蓝，月色", dark = true,
    Bg = Color(0xFF06080E), BgGlow = Color(0xFF0D1424),
    Surface = Color(0xFF101520), SurfaceHi = Color(0xFF161D2B), SurfaceMax = Color(0xFF1E2738),
    Line = Color(0xFF232C3D), LineSoft = Color(0xFF171E2B),
    Gold = Color(0xFF8FA8CE), GoldBright = Color(0xFFC8DAF2), GoldDeep = Color(0xFF4A5F82),
    OnGold = Color(0xFF080C14),
    Text = Color(0xFFE7EAF0), TextDim = Color(0xFF9AA4B5), TextFaint = Color(0xFF5D6675),
    Rose = Color(0xFFC97F86), Sage = Color(0xFF7FA893), Blue = Color(0xFF86A0C9),
    Bar = Color(0xF2080B12), Card = Color(0xFF0B0F17), Bubble = Color(0xFF131A26),
    Glass = Color(0x2EFFFFFF)
)

private val Songyan = Palette(
    key = "songyan", name = "松烟", caption = "墨绿，山气", dark = true,
    Bg = Color(0xFF060907), BgGlow = Color(0xFF101A13),
    Surface = Color(0xFF0F1512), SurfaceHi = Color(0xFF151D19), SurfaceMax = Color(0xFF1D2823),
    Line = Color(0xFF22302A), LineSoft = Color(0xFF161F1B),
    Gold = Color(0xFF9DBFA6), GoldBright = Color(0xFFC9E2CE), GoldDeep = Color(0xFF527A60),
    OnGold = Color(0xFF07110B),
    Text = Color(0xFFE6EDE7), TextDim = Color(0xFF96A69B), TextFaint = Color(0xFF5A6960),
    Rose = Color(0xFFC08A80), Sage = Color(0xFF8FB99A), Blue = Color(0xFF7E9CB3),
    Bar = Color(0xF2070B09), Card = Color(0xFF0A100D), Bubble = Color(0xFF121A16),
    Glass = Color(0x2EFFFFFF)
)

private val Jiangzi = Palette(
    key = "jiangzi", name = "绛紫", caption = "暗紫，灯影", dark = true,
    Bg = Color(0xFF0A0609), BgGlow = Color(0xFF1B0F18),
    Surface = Color(0xFF140F14), SurfaceHi = Color(0xFF1B141B), SurfaceMax = Color(0xFF251B25),
    Line = Color(0xFF2E2230), LineSoft = Color(0xFF1E1620),
    Gold = Color(0xFFC49BB8), GoldBright = Color(0xFFEBCFE0), GoldDeep = Color(0xFF7A5169),
    OnGold = Color(0xFF160A12),
    Text = Color(0xFFEFE6EC), TextDim = Color(0xFFA797A2), TextFaint = Color(0xFF665A64),
    Rose = Color(0xFFCF7E8F), Sage = Color(0xFF87A993), Blue = Color(0xFF8E90B8),
    Bar = Color(0xF20A0609), Card = Color(0xFF0D090D), Bubble = Color(0xFF170F17),
    Glass = Color(0x2EFFFFFF)
)

private val Xuanzhi = Palette(
    key = "xuanzhi", name = "宣纸", caption = "米白，朱砂", dark = false,
    Bg = Color(0xFFF4F1EA), BgGlow = Color(0xFFE8E1D2),
    Surface = Color(0xFFFFFDF8), SurfaceHi = Color(0xFFF8F4EB), SurfaceMax = Color(0xFFEFE8DA),
    Line = Color(0xFFDED5C4), LineSoft = Color(0xFFE9E2D4),
    Gold = Color(0xFF9A7038), GoldBright = Color(0xFFB98A4A), GoldDeep = Color(0xFF6E4F26),
    OnGold = Color(0xFFFFFBF2),
    Text = Color(0xFF221F1A), TextDim = Color(0xFF5E574C), TextFaint = Color(0xFF8F8779),
    Rose = Color(0xFFAE5A4A), Sage = Color(0xFF5C7C66), Blue = Color(0xFF536E8C),
    Bar = Color(0xF7F6F2EA), Card = Color(0xFFFFFDF8), Bubble = Color(0xFFF2ECDF),
    Glass = Color(0x14000000)
)

private val Yuebai = Palette(
    key = "yuebai", name = "月白", caption = "冷灰，青蓝", dark = false,
    Bg = Color(0xFFF5F7FA), BgGlow = Color(0xFFE6ECF4),
    Surface = Color(0xFFFFFFFF), SurfaceHi = Color(0xFFF7F9FC), SurfaceMax = Color(0xFFEDF1F7),
    Line = Color(0xFFDAE1EA), LineSoft = Color(0xFFE7ECF3),
    Gold = Color(0xFF4C6B8A), GoldBright = Color(0xFF5F80A3), GoldDeep = Color(0xFF35506B),
    OnGold = Color(0xFFF8FBFF),
    Text = Color(0xFF1B2027), TextDim = Color(0xFF56606D), TextFaint = Color(0xFF8A94A1),
    Rose = Color(0xFFB25B63), Sage = Color(0xFF4F7A64), Blue = Color(0xFF4A6E96),
    Bar = Color(0xF7F7F9FC), Card = Color(0xFFFFFFFF), Bubble = Color(0xFFEDF1F7),
    Glass = Color(0x14000000)
)

private val Chayan = Palette(
    key = "chayan", name = "茶烟", caption = "暖褐，旧木", dark = false,
    Bg = Color(0xFFF5F0E8), BgGlow = Color(0xFFE9DFCF),
    Surface = Color(0xFFFFFCF6), SurfaceHi = Color(0xFFF9F3E9), SurfaceMax = Color(0xFFEFE5D5),
    Line = Color(0xFFDFD3C0), LineSoft = Color(0xFFEAE0D0),
    Gold = Color(0xFF8A6A45), GoldBright = Color(0xFFA5825A), GoldDeep = Color(0xFF5F4626),
    OnGold = Color(0xFFFFFAF0),
    Text = Color(0xFF241E17), TextDim = Color(0xFF5F5648), TextFaint = Color(0xFF8E8374),
    Rose = Color(0xFFAC6049), Sage = Color(0xFF5E7A5F), Blue = Color(0xFF5A7183),
    Bar = Color(0xF7F7F2EA), Card = Color(0xFFFFFCF6), Bubble = Color(0xFFF1E8D9),
    Glass = Color(0x14000000)
)

private val Yingxue = Palette(
    key = "yingxue", name = "樱雪", caption = "雪白，淡樱", dark = false,
    Bg = Color(0xFFFBF6F7), BgGlow = Color(0xFFF3E3E6),
    Surface = Color(0xFFFFFFFF), SurfaceHi = Color(0xFFFCF7F8), SurfaceMax = Color(0xFFF3E9EB),
    Line = Color(0xFFE7D8DB), LineSoft = Color(0xFFF2E6E8),
    Gold = Color(0xFFA8637A), GoldBright = Color(0xFFBE7B91), GoldDeep = Color(0xFF7B4453),
    OnGold = Color(0xFFFFF8F9),
    Text = Color(0xFF241D22), TextDim = Color(0xFF61535A), TextFaint = Color(0xFF95878E),
    Rose = Color(0xFFBC5F72), Sage = Color(0xFF65806C), Blue = Color(0xFF5E7186),
    Bar = Color(0xF7FBF7F8), Card = Color(0xFFFFFFFF), Bubble = Color(0xFFF5EBED),
    Glass = Color(0x14000000)
)

val Palettes: List<Palette> = listOf(Mojin, Danye, Songyan, Jiangzi, Xuanzhi, Yuebai, Chayan, Yingxue)

/**
 * 全局色板入口。
 *
 * 这里刻意写成 object + getter：全项目 380 多处 `Ink.Bg` 这类引用一行都不用改，
 * 换主题时 getter 读的是 Compose 的 state，读到的地方会自动重组。
 */
object Ink {
    private var current by mutableStateOf(Mojin)

    val isDark: Boolean get() = current.dark
    val key: String get() = current.key

    val Bg: Color get() = current.Bg
    val BgGlow: Color get() = current.BgGlow
    val Surface: Color get() = current.Surface
    val SurfaceHi: Color get() = current.SurfaceHi
    val SurfaceMax: Color get() = current.SurfaceMax
    val Line: Color get() = current.Line
    val LineSoft: Color get() = current.LineSoft

    val Gold: Color get() = current.Gold
    val GoldBright: Color get() = current.GoldBright
    val GoldDeep: Color get() = current.GoldDeep
    val OnGold: Color get() = current.OnGold

    val Text: Color get() = current.Text
    val TextDim: Color get() = current.TextDim
    val TextFaint: Color get() = current.TextFaint

    val Rose: Color get() = current.Rose
    val Sage: Color get() = current.Sage
    val Blue: Color get() = current.Blue

    val Bar: Color get() = current.Bar
    val Card: Color get() = current.Card
    val Bubble: Color get() = current.Bubble
    val Glass: Color get() = current.Glass

    fun current(): Palette = current

    fun apply(p: Palette) {
        current = p
    }

    fun load(ctx: Context) {
        val k = ctx.getSharedPreferences("jing_theme", Context.MODE_PRIVATE).getString("key", "mojin")
        current = Palettes.find { it.key == k } ?: Mojin
    }

    fun apply(ctx: Context, p: Palette) {
        current = p
        ctx.getSharedPreferences("jing_theme", Context.MODE_PRIVATE).edit().putString("key", p.key).apply()
    }
}

val Display = FontFamily.Serif
val Body = FontFamily.SansSerif

private fun scheme(p: Palette) = if (p.dark) darkColorScheme(
    primary = p.Gold,
    onPrimary = p.OnGold,
    primaryContainer = p.SurfaceMax,
    onPrimaryContainer = p.GoldBright,
    secondary = p.GoldBright,
    onSecondary = p.OnGold,
    background = p.Bg,
    onBackground = p.Text,
    surface = p.Surface,
    onSurface = p.Text,
    surfaceVariant = p.SurfaceHi,
    onSurfaceVariant = p.TextDim,
    outline = p.Line,
    outlineVariant = p.LineSoft,
    error = p.Rose,
    onError = p.OnGold,
    scrim = Color(0xCC000000)
) else lightColorScheme(
    primary = p.Gold,
    onPrimary = p.OnGold,
    primaryContainer = p.SurfaceMax,
    onPrimaryContainer = p.GoldDeep,
    secondary = p.GoldBright,
    onSecondary = p.OnGold,
    background = p.Bg,
    onBackground = p.Text,
    surface = p.Surface,
    onSurface = p.Text,
    surfaceVariant = p.SurfaceHi,
    onSurfaceVariant = p.TextDim,
    outline = p.Line,
    outlineVariant = p.LineSoft,
    error = p.Rose,
    onError = p.OnGold,
    scrim = Color(0x66000000)
)

private fun type(p: Palette) = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = 2.sp, color = p.Text),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = 1.sp, color = p.Text),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 34.sp, color = p.Text),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp, color = p.Text),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 26.sp, color = p.Text),
    titleLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp, color = p.Text),
    titleMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, color = p.Text),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = p.TextDim),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 24.sp, color = p.Text),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 21.sp, color = p.TextDim),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, color = p.TextFaint),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp, color = p.Text),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp, color = p.TextDim),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 9.5.sp, lineHeight = 12.sp, letterSpacing = 1.sp, color = p.TextFaint)
)

private val JingShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun JingTheme(content: @Composable () -> Unit) {
    val p = Ink.current()
    MaterialTheme(
        colorScheme = scheme(p),
        typography = type(p),
        shapes = JingShapes,
        content = content
    )
}
