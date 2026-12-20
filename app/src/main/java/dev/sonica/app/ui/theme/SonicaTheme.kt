package dev.sonica.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.sonica.app.core.data.AppTheme

val SonicaAmber = Color(0xFFE5A00D)
val SonicaCoral = Color(0xFFFF6B4A)
val SonicaBg = Color(0xFF0B0C10)
val SonicaSurface = Color(0xFF151720)
val SonicaSurfaceVariant = Color(0xFF202432)
val SonicaOnSurface = Color(0xFFFFFFFF)
val SonicaOnSurfaceMuted = Color(0xFFB3BACD)

private fun colorSchemeFor(theme: AppTheme): ColorScheme = when (theme) {
    AppTheme.PLEXAMP_DARK -> darkColorScheme(
        primary = Color(0xFFE5A00D),
        onPrimary = Color(0xFF140D00),
        primaryContainer = Color(0xFF3A2904),
        onPrimaryContainer = Color(0xFFFFDE9E),
        secondary = Color(0xFFFF7A59),
        onSecondary = Color(0xFF1F0600),
        tertiary = Color(0xFF64D2FF),
        background = Color(0xFF0B0C10),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF14161F),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF1F2330),
        onSurfaceVariant = Color(0xFFB3BACD),
        surfaceContainerLowest = Color(0xFF08090C),
        surfaceContainerLow = Color(0xFF11131B),
        surfaceContainer = Color(0xFF161923),
        surfaceContainerHigh = Color(0xFF1E2230),
        surfaceContainerHighest = Color(0xFF272C3D),
        outline = Color(0xFF363C52)
    )

    AppTheme.OLED_BLACK -> darkColorScheme(
        primary = Color(0xFFF5B025),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFF332400),
        onPrimaryContainer = Color(0xFFFFE1A3),
        secondary = Color(0xFFFF6B4A),
        onSecondary = Color(0xFF000000),
        background = Color(0xFF000000),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF0D0E12),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF181A22),
        onSurfaceVariant = Color(0xFFB8BFCE),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0A0B0E),
        surfaceContainer = Color(0xFF111318),
        surfaceContainerHigh = Color(0xFF181B22),
        surfaceContainerHighest = Color(0xFF22252F),
        outline = Color(0xFF343846)
    )

    AppTheme.MOONLIGHT -> darkColorScheme(
        primary = Color(0xFF64B5F6),
        onPrimary = Color(0xFF041424),
        primaryContainer = Color(0xFF132D4A),
        onPrimaryContainer = Color(0xFFD0E8FF),
        secondary = Color(0xFF90CAF9),
        onSecondary = Color(0xFF041424),
        background = Color(0xFF090E1A),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF11192B),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF1B2740),
        onSurfaceVariant = Color(0xFFB0C0DC),
        surfaceContainerLowest = Color(0xFF060A14),
        surfaceContainerLow = Color(0xFF0E1525),
        surfaceContainer = Color(0xFF131D31),
        surfaceContainerHigh = Color(0xFF1B2740),
        surfaceContainerHighest = Color(0xFF243352),
        outline = Color(0xFF33456B)
    )

    AppTheme.BUBBLE_GUM -> darkColorScheme(
        primary = Color(0xFFFF5CA8),
        onPrimary = Color(0xFF260013),
        primaryContainer = Color(0xFF47122D),
        onPrimaryContainer = Color(0xFFFFD6E8),
        secondary = Color(0xFFB388FF),
        onSecondary = Color(0xFF14002B),
        background = Color(0xFF120B16),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF1C1222),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF291B33),
        onSurfaceVariant = Color(0xFFCBB8D9),
        surfaceContainerLowest = Color(0xFF0D0710),
        surfaceContainerLow = Color(0xFF170E1D),
        surfaceContainer = Color(0xFF1F1426),
        surfaceContainerHigh = Color(0xFF2A1C34),
        surfaceContainerHighest = Color(0xFF362543),
        outline = Color(0xFF4B365C)
    )

    AppTheme.SUNSET -> darkColorScheme(
        primary = Color(0xFFFF7A59),
        onPrimary = Color(0xFF240900),
        primaryContainer = Color(0xFF4A1B0E),
        onPrimaryContainer = Color(0xFFFFD8CC),
        secondary = Color(0xFFFFB74D),
        onSecondary = Color(0xFF241300),
        background = Color(0xFF130D0B),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF1D1412),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF2B1E1B),
        onSurfaceVariant = Color(0xFFD1BDB7),
        surfaceContainerLowest = Color(0xFF0D0807),
        surfaceContainerLow = Color(0xFF18100E),
        surfaceContainer = Color(0xFF211714),
        surfaceContainerHigh = Color(0xFF2C1F1C),
        surfaceContainerHighest = Color(0xFF382925),
        outline = Color(0xFF523D37)
    )
}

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
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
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
fun SonicaTheme(
    appTheme: AppTheme = AppTheme.PLEXAMP_DARK,
    content: @Composable () -> Unit
) {
    val colors = colorSchemeFor(appTheme)
    MaterialTheme(
        colorScheme = colors,
        typography = SonicaTypography
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
            content()
        }
    }
}
