package dev.sonica.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val SonicaAmber = Color(0xFFF5A623)
val SonicaCoral = Color(0xFFFF6B4A)
val SonicaBg = Color(0xFF0D0E12)
val SonicaSurface = Color(0xFF151821)
val SonicaSurfaceVariant = Color(0xFF1F2330)
val SonicaOnSurface = Color(0xFFF2F4F8)
val SonicaOnSurfaceMuted = Color(0xFF9BA3B8)

private val SonicaDarkColors = darkColorScheme(
    primary = SonicaAmber,
    onPrimary = Color(0xFF1A1200),
    secondary = SonicaCoral,
    onSecondary = Color(0xFF200700),
    tertiary = Color(0xFF64D2FF),
    background = SonicaBg,
    onBackground = SonicaOnSurface,
    surface = SonicaSurface,
    onSurface = SonicaOnSurface,
    surfaceVariant = SonicaSurfaceVariant,
    onSurfaceVariant = SonicaOnSurfaceMuted,
    outline = Color(0xFF2E3447)
)

private val SonicaTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun SonicaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SonicaDarkColors,
        typography = SonicaTypography,
        content = content
    )
}
