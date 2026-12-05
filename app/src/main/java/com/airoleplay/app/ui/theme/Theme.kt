package com.airoleplay.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 墨黑底 + 暖金，整套色板只有一处强调色，其余靠明度分层。 */
object Ink {
    val Bg = Color(0xFF07070A)
    val BgGlow = Color(0xFF15100B)
    val Surface = Color(0xFF121216)
    val SurfaceHi = Color(0xFF191920)
    val SurfaceMax = Color(0xFF22222B)
    val Line = Color(0xFF26262E)
    val LineSoft = Color(0xFF1C1C22)

    val Gold = Color(0xFFD7B57C)
    val GoldBright = Color(0xFFF0D6A6)
    val GoldDeep = Color(0xFF8A6B3C)

    val Text = Color(0xFFEDE9E1)
    val TextDim = Color(0xFF9C968A)
    val TextFaint = Color(0xFF615D57)

    val Rose = Color(0xFFCE7C6C)
    val Sage = Color(0xFF83A98F)
    val Blue = Color(0xFF7E93B8)
}

val Display = FontFamily.Serif
val Body = FontFamily.SansSerif

private val JingColors = darkColorScheme(
    primary = Ink.Gold,
    onPrimary = Color(0xFF171207),
    primaryContainer = Color(0xFF2A2114),
    onPrimaryContainer = Ink.GoldBright,
    secondary = Ink.GoldBright,
    onSecondary = Color(0xFF171207),
    background = Ink.Bg,
    onBackground = Ink.Text,
    surface = Ink.Surface,
    onSurface = Ink.Text,
    surfaceVariant = Ink.SurfaceHi,
    onSurfaceVariant = Ink.TextDim,
    outline = Ink.Line,
    outlineVariant = Ink.LineSoft,
    error = Ink.Rose,
    onError = Color(0xFF1B0C0A),
    scrim = Color(0xCC000000)
)

private val JingType = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = 2.sp, color = Ink.Text),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = 1.sp, color = Ink.Text),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 34.sp, color = Ink.Text),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp, color = Ink.Text),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 26.sp, color = Ink.Text),
    titleLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp, color = Ink.Text),
    titleMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, color = Ink.Text),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Ink.TextDim),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 24.sp, color = Ink.Text),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 21.sp, color = Ink.TextDim),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, color = Ink.TextFaint),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp, color = Ink.Text),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp, color = Ink.TextDim),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 9.5.sp, lineHeight = 12.sp, letterSpacing = 1.sp, color = Ink.TextFaint)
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
    isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = JingColors,
        typography = JingType,
        shapes = JingShapes,
        content = content
    )
}
