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
 * 风格族。
 *
 * 配色决定「什么颜色」，风格决定「什么形状」：圆角多大、卡片有没有描边、
 * 气泡带不带尾巴、标题用衬线还是无衬线。两件事分开，是因为用户换主题时
 * 往往先认风格（像不像 MIUI / 像不像苹果），再挑深浅。
 */
enum class UiStyle(val label: String, val caption: String) {
    Jing("境", "水墨底色，衬线标题，细描边"),
    Miuix("Miuix", "大圆角，浅灰分层，无边框"),
    Material("Material", "色块填充，中等圆角，胶囊按钮"),
    IMessage("iMessage", "气泡对话，纯色干净，四角同圆"),
    Glass("液态玻璃", "半透明，磨砂高光，超大圆角")
}

/**
 * 一套完整色板。
 *
 * 名字沿用「墨 / 纸」这一路，是因为「境」这一族的界面语汇是水墨：底色是纸或夜，
 * 强调色是金缮的漆。所有风格共用同一组语义槽位，换主题只换值，不换布局。
 *
 * 末尾的形状字段都有默认值，且默认值就是「境」原本的数值——
 * 老配色一行都不用改，也不会因为新增字段而变样。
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
    val Glass: Color,

    // ---- 风格：形状与质感。默认值 = 「境」原来的样子 ----
    val style: UiStyle = UiStyle.Jing,
    /** 卡片圆角 */
    val radiusCard: Int = 22,
    /** 输入框圆角 */
    val radiusField: Int = 14,
    /** 主按钮圆角。999 = 胶囊 */
    val radiusButton: Int = 16,
    /** 气泡圆角 */
    val radiusBubble: Int = 18,
    /** 气泡是否带「尖角」（对方左上、自己右下收窄） */
    val bubbleTail: Boolean = true,
    /** 自己的气泡底色 / 字色。不填沿用 SurfaceHi / Text */
    val bubbleUser: Color = SurfaceHi,
    val onBubbleUser: Color = Text,
    /** 对方气泡底色与描边。不填沿用 Bubble / LineSoft */
    val bubbleAi: Color = Bubble,
    val bubbleAiLine: Color = LineSoft,
    /** 背景顶部光晕强度，玻璃风格更亮 */
    val glow: Float = 0.10f,
    /** 标题字体。默认衬线，非「境」风格统一无衬线 */
    val displayFont: FontFamily = FontFamily.Serif,
    val bodyFont: FontFamily = FontFamily.SansSerif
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

// ---------------- Miuix ----------------
// 参考 Miuix（top.yukonga.miuix.kmp）的形状语汇：大圆角、无描边、
// 靠浅灰分层；强调色取 MIUI 的天青蓝，按钮做胶囊。
private val MiuixLight = Palette(
    key = "miuix_light", name = "米柚 · 晴", caption = "白底，天青", dark = false,
    Bg = Color(0xFFF2F3F5), BgGlow = Color(0xFFE7EEF9),
    Surface = Color(0xFFFFFFFF), SurfaceHi = Color(0xFFF7F8FA), SurfaceMax = Color(0xFFEDEFF3),
    Line = Color(0xFFE4E6EB), LineSoft = Color(0xFFF0F1F4),
    Gold = Color(0xFF3482FF), GoldBright = Color(0xFF5B9BFF), GoldDeep = Color(0xFF1F5FC4),
    OnGold = Color(0xFFFFFFFF),
    Text = Color(0xFF14161A), TextDim = Color(0xFF5A5E66), TextFaint = Color(0xFF9096A0),
    Rose = Color(0xFFE5484D), Sage = Color(0xFF2FA36B), Blue = Color(0xFF3482FF),
    Bar = Color(0xF7FFFFFF), Card = Color(0xFFFFFFFF), Bubble = Color(0xFFFFFFFF),
    Glass = Color(0x14000000),
    style = UiStyle.Miuix, radiusCard = 24, radiusField = 18, radiusButton = 999,
    radiusBubble = 22, bubbleTail = false,
    bubbleUser = Color(0xFFE4EEFF), onBubbleUser = Color(0xFF10233F),
    bubbleAi = Color(0xFFFFFFFF), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

private val MiuixDark = Palette(
    key = "miuix_dark", name = "米柚 · 夜", caption = "纯黑，冷蓝", dark = true,
    Bg = Color(0xFF000000), BgGlow = Color(0xFF101720),
    Surface = Color(0xFF1A1B1E), SurfaceHi = Color(0xFF26282C), SurfaceMax = Color(0xFF32353A),
    Line = Color(0xFF34373C), LineSoft = Color(0xFF232528),
    Gold = Color(0xFF4C9AFF), GoldBright = Color(0xFF76B2FF), GoldDeep = Color(0xFF2E6FC4),
    OnGold = Color(0xFF04121F),
    Text = Color(0xFFE9EAEC), TextDim = Color(0xFFA0A4AB), TextFaint = Color(0xFF6B7077),
    Rose = Color(0xFFFF6B6B), Sage = Color(0xFF4CC38A), Blue = Color(0xFF4C9AFF),
    Bar = Color(0xF2000000), Card = Color(0xFF1A1B1E), Bubble = Color(0xFF26282C),
    Glass = Color(0x1FFFFFFF),
    style = UiStyle.Miuix, radiusCard = 24, radiusField = 18, radiusButton = 999,
    radiusBubble = 22, bubbleTail = false,
    bubbleUser = Color(0xFF1E3A5F), onBubbleUser = Color(0xFFDCE9FF),
    bubbleAi = Color(0xFF26282C), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

// ---------------- Material ----------------
// 参考 Material 3：surface 为带主色调的浅紫，卡片靠 tonal 色块分层，
// 按钮全圆角（Stadium），气泡四角同圆。
private val MaterialLight = Palette(
    key = "material_light", name = "材料 · 紫", caption = "浅紫，tonal 分层", dark = false,
    Bg = Color(0xFFFEF7FF), BgGlow = Color(0xFFF2E6FF),
    Surface = Color(0xFFF7F2FA), SurfaceHi = Color(0xFFEDE6F4), SurfaceMax = Color(0xFFE6DEF0),
    Line = Color(0xFFD8CEE6), LineSoft = Color(0xFFEDE7F3),
    Gold = Color(0xFF6750A4), GoldBright = Color(0xFF7F67BE), GoldDeep = Color(0xFF4F378B),
    OnGold = Color(0xFFFFFFFF),
    Text = Color(0xFF1D1B20), TextDim = Color(0xFF49454F), TextFaint = Color(0xFF79747E),
    Rose = Color(0xFFB3261E), Sage = Color(0xFF3E6B48), Blue = Color(0xFF4A6FA5),
    Bar = Color(0xF7FEF7FF), Card = Color(0xFFF7F2FA), Bubble = Color(0xFFF3EDF7),
    Glass = Color(0x14000000),
    style = UiStyle.Material, radiusCard = 16, radiusField = 12, radiusButton = 999,
    radiusBubble = 16, bubbleTail = false,
    bubbleUser = Color(0xFFEADDFF), onBubbleUser = Color(0xFF21005D),
    bubbleAi = Color(0xFFF3EDF7), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

private val MaterialDark = Palette(
    key = "material_dark", name = "材料 · 夜", caption = "深紫，低调", dark = true,
    Bg = Color(0xFF141218), BgGlow = Color(0xFF201A2C),
    Surface = Color(0xFF1D1B20), SurfaceHi = Color(0xFF2B2930), SurfaceMax = Color(0xFF3A3740),
    Line = Color(0xFF49454F), LineSoft = Color(0xFF332F38),
    Gold = Color(0xFFD0BCFF), GoldBright = Color(0xFFE8DDFF), GoldDeep = Color(0xFF9A82DB),
    OnGold = Color(0xFF381E72),
    Text = Color(0xFFE6E1E5), TextDim = Color(0xFFCAC4D0), TextFaint = Color(0xFF938F99),
    Rose = Color(0xFFF2B8B5), Sage = Color(0xFF9BD4A8), Blue = Color(0xFFA8C7FA),
    Bar = Color(0xF2141218), Card = Color(0xFF1D1B20), Bubble = Color(0xFF2B2930),
    Glass = Color(0x1FFFFFFF),
    style = UiStyle.Material, radiusCard = 16, radiusField = 12, radiusButton = 999,
    radiusBubble = 16, bubbleTail = false,
    bubbleUser = Color(0xFF4F378B), onBubbleUser = Color(0xFFEADDFF),
    bubbleAi = Color(0xFF2B2930), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

// ---------------- iMessage ----------------
// 参考 iMessage 的结构：纯底、无描边、四角同圆的胶囊气泡，
// 自己的消息蓝底白字，对方浅灰底。强调色就是系统蓝。
private val IMessageLight = Palette(
    key = "imessage_light", name = "信息 · 白", caption = "纯白，系统蓝", dark = false,
    Bg = Color(0xFFFFFFFF), BgGlow = Color(0xFFF4F6FA),
    Surface = Color(0xFFFFFFFF), SurfaceHi = Color(0xFFF2F2F7), SurfaceMax = Color(0xFFE5E5EA),
    Line = Color(0xFFE2E2E7), LineSoft = Color(0xFFF0F0F4),
    Gold = Color(0xFF007AFF), GoldBright = Color(0xFF3395FF), GoldDeep = Color(0xFF0055B3),
    OnGold = Color(0xFFFFFFFF),
    Text = Color(0xFF000000), TextDim = Color(0xFF636366), TextFaint = Color(0xFF8E8E93),
    Rose = Color(0xFFFF3B30), Sage = Color(0xFF34C759), Blue = Color(0xFF007AFF),
    Bar = Color(0xF7F9F9FB), Card = Color(0xFFFFFFFF), Bubble = Color(0xFFE9E9EB),
    Glass = Color(0x14000000),
    style = UiStyle.IMessage, radiusCard = 18, radiusField = 14, radiusButton = 999,
    radiusBubble = 20, bubbleTail = false,
    bubbleUser = Color(0xFF0B84FF), onBubbleUser = Color(0xFFFFFFFF),
    bubbleAi = Color(0xFFE9E9EB), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

private val IMessageDark = Palette(
    key = "imessage_dark", name = "信息 · 黑", caption = "纯黑，气泡分层", dark = true,
    Bg = Color(0xFF000000), BgGlow = Color(0xFF0B0B10),
    Surface = Color(0xFF1C1C1E), SurfaceHi = Color(0xFF2C2C2E), SurfaceMax = Color(0xFF3A3A3C),
    Line = Color(0xFF3A3A3C), LineSoft = Color(0xFF2A2A2C),
    Gold = Color(0xFF0A84FF), GoldBright = Color(0xFF409CFF), GoldDeep = Color(0xFF0060C0),
    OnGold = Color(0xFFFFFFFF),
    Text = Color(0xFFFFFFFF), TextDim = Color(0xFFAEAEB2), TextFaint = Color(0xFF8E8E93),
    Rose = Color(0xFFFF453A), Sage = Color(0xFF30D158), Blue = Color(0xFF0A84FF),
    Bar = Color(0xF7000000), Card = Color(0xFF1C1C1E), Bubble = Color(0xFF26252A),
    Glass = Color(0x1FFFFFFF),
    style = UiStyle.IMessage, radiusCard = 18, radiusField = 14, radiusButton = 999,
    radiusBubble = 20, bubbleTail = false,
    bubbleUser = Color(0xFF0B84FF), onBubbleUser = Color(0xFFFFFFFF),
    bubbleAi = Color(0xFF26252A), bubbleAiLine = Color(0x00000000),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

// ---------------- 液态玻璃 ----------------
// 参考 iOS 26 的 Liquid Glass：半透明表面、亮边高光、超大圆角。
// 这里不引入真实模糊（低端机会掉帧，且 Compose 的 blur 在滚动列表里很贵），
// 改用「半透明层 + 高光描边 + 背景光晕」模拟同一观感。
private val GlassLight = Palette(
    key = "glass_light", name = "玻璃 · 天光", caption = "半透明白，蓝光", dark = false,
    Bg = Color(0xFFE9EEF7), BgGlow = Color(0xFFD8E4FA),
    Surface = Color(0xCCFFFFFF), SurfaceHi = Color(0x99FFFFFF), SurfaceMax = Color(0x66FFFFFF),
    Line = Color(0x66FFFFFF), LineSoft = Color(0x33FFFFFF),
    Gold = Color(0xFF3E6BEA), GoldBright = Color(0xFF5B85F5), GoldDeep = Color(0xFF2A4FB8),
    OnGold = Color(0xFFFFFFFF),
    Text = Color(0xFF12203A), TextDim = Color(0xFF4A5A75), TextFaint = Color(0xFF7A889D),
    Rose = Color(0xFFD14848), Sage = Color(0xFF2E9968), Blue = Color(0xFF3E6BEA),
    Bar = Color(0xCCF7F9FD), Card = Color(0xCCFFFFFF), Bubble = Color(0x99FFFFFF),
    Glass = Color(0x80FFFFFF),
    style = UiStyle.Glass, radiusCard = 28, radiusField = 20, radiusButton = 999,
    radiusBubble = 24, bubbleTail = false, glow = 0.20f,
    bubbleUser = Color(0xCC3E6BEA), onBubbleUser = Color(0xFFFFFFFF),
    bubbleAi = Color(0xB3FFFFFF), bubbleAiLine = Color(0x66FFFFFF),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

private val GlassDark = Palette(
    key = "glass_dark", name = "玻璃 · 夜玻", caption = "深蓝半透，冷光", dark = true,
    Bg = Color(0xFF070A12), BgGlow = Color(0xFF16233C),
    Surface = Color(0xB31A2338), SurfaceHi = Color(0x80141C2E), SurfaceMax = Color(0x4DFFFFFF),
    Line = Color(0x33FFFFFF), LineSoft = Color(0x1FFFFFFF),
    Gold = Color(0xFF9CB8FF), GoldBright = Color(0xFFC2D4FF), GoldDeep = Color(0xFF5C7BC4),
    OnGold = Color(0xFF081020),
    Text = Color(0xFFF0F4FF), TextDim = Color(0xFFB4C0DA), TextFaint = Color(0xFF7C8AA6),
    Rose = Color(0xFFFF8A80), Sage = Color(0xFF7ED9A6), Blue = Color(0xFF9CB8FF),
    Bar = Color(0xCC080B14), Card = Color(0xB31A2338), Bubble = Color(0x801A2338),
    Glass = Color(0x40FFFFFF),
    style = UiStyle.Glass, radiusCard = 28, radiusField = 20, radiusButton = 999,
    radiusBubble = 24, bubbleTail = false, glow = 0.18f,
    bubbleUser = Color(0xCC4468D8), onBubbleUser = Color(0xFFFFFFFF),
    bubbleAi = Color(0x801A2338), bubbleAiLine = Color(0x33FFFFFF),
    displayFont = FontFamily.SansSerif, bodyFont = FontFamily.SansSerif
)

/**
 * 全部配色。前 8 套是「境」，顺序不能动：老用户存的是 key，
 * 但测试与截图按索引取色（Palettes[0] / Palettes[4]），换序会让断言漂移。
 */
val Palettes: List<Palette> = listOf(
    Mojin, Danye, Songyan, Jiangzi, Xuanzhi, Yuebai, Chayan, Yingxue,
    MiuixLight, MiuixDark,
    MaterialLight, MaterialDark,
    IMessageLight, IMessageDark,
    GlassLight, GlassDark
)

fun palettesOf(style: UiStyle): List<Palette> = Palettes.filter { it.style == style }

/** 每个风格取第一套当封面，用于风格卡的小样。 */
fun coverOf(style: UiStyle): Palette = palettesOf(style).first()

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
    val style: UiStyle get() = current.style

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

    // 形状：组件层只读这几个，不在各处硬编码圆角
    val radiusCard: Int get() = current.radiusCard
    val radiusField: Int get() = current.radiusField
    val radiusButton: Int get() = current.radiusButton
    val radiusBubble: Int get() = current.radiusBubble
    val bubbleTail: Boolean get() = current.bubbleTail
    val bubbleUser: Color get() = current.bubbleUser
    val onBubbleUser: Color get() = current.onBubbleUser
    val bubbleAi: Color get() = current.bubbleAi
    val bubbleAiLine: Color get() = current.bubbleAiLine
    val glow: Float get() = current.glow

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

/**
 * 字体入口。
 *
 * 同样写成 getter：全项目 `fontFamily = Display` 的引用一处都不用改，
 * 换个风格标题就从衬线变成无衬线。
 */
val Display: FontFamily get() = Ink.current().displayFont
val Body: FontFamily get() = Ink.current().bodyFont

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
    displayLarge = TextStyle(fontFamily = p.displayFont, fontWeight = FontWeight.Normal, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = 2.sp, color = p.Text),
    displayMedium = TextStyle(fontFamily = p.displayFont, fontWeight = FontWeight.Normal, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = 1.sp, color = p.Text),
    headlineLarge = TextStyle(fontFamily = p.displayFont, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 34.sp, color = p.Text),
    headlineMedium = TextStyle(fontFamily = p.displayFont, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp, color = p.Text),
    headlineSmall = TextStyle(fontFamily = p.displayFont, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 26.sp, color = p.Text),
    titleLarge = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp, color = p.Text),
    titleMedium = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, color = p.Text),
    titleSmall = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = p.TextDim),
    bodyLarge = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 24.sp, color = p.Text),
    bodyMedium = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 21.sp, color = p.TextDim),
    bodySmall = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, color = p.TextFaint),
    labelLarge = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp, color = p.Text),
    labelMedium = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp, color = p.TextDim),
    labelSmall = TextStyle(fontFamily = p.bodyFont, fontWeight = FontWeight.Medium, fontSize = 9.5.sp, lineHeight = 12.sp, letterSpacing = 1.sp, color = p.TextFaint)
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
