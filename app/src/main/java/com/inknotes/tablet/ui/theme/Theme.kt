package com.inknotes.tablet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.inknotes.tablet.model.AppVisualStyle

val InkPrimary = Color(0xFF1B4FD8)
val InkPrimaryContainer = Color(0xFFDDE7FF)
val InkSecondary = Color(0xFF0EA5E9)
val InkAccentAmber = Color(0xFFF59E0B)
val InkSurfaceBg = Color(0xFFF3F5FA)
val InkCardSurface = Color(0xFFFFFFFF)
val InkToolbarSurface = Color(0xFFFAFAFC)
val InkOutline = Color(0xFFDCE2EE)
val InkTextPrimary = Color(0xFF0F172A)
val InkTextSecondary = Color(0xFF475569)
val InkSuccess = Color(0xFF10B981)
val InkDanger = Color(0xFFDC2626)

@Immutable
data class InkVisualPalette(
    val style: AppVisualStyle,
    val deskBackground: Color,
    val topChromeBg: Color,
    val tabBarBg: Color,
    val floatingIslandBg: Color,
    val libraryBg: Color,
    val cardBg: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderSubtle: Color,
    val isDarkChrome: Boolean
)

val ClassicPalette = InkVisualPalette(
    style = AppVisualStyle.GOODNOTES_CLASSIC,
    deskBackground = Color(0xFFE5EAF4),
    topChromeBg = Color(0xFFFCFCFE),
    tabBarBg = Color(0xFFE8EDF6),
    floatingIslandBg = Color(0xFFFFFFFF),
    libraryBg = Color(0xFFF3F5FA),
    cardBg = Color(0xFFFFFFFF),
    primaryAccent = Color(0xFF1B4FD8),
    secondaryAccent = Color(0xFF0EA5E9),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    borderSubtle = Color(0xFFD8E0EE),
    isDarkChrome = false
)

val SamsungDarkPalette = InkVisualPalette(
    style = AppVisualStyle.SAMSUNG_DARK,
    deskBackground = Color(0xFF12151C),
    topChromeBg = Color(0xFF1B1F2A),
    tabBarBg = Color(0xFF151821),
    floatingIslandBg = Color(0xFF232938),
    libraryBg = Color(0xFF12151C),
    cardBg = Color(0xFF1E2432),
    primaryAccent = Color(0xFF60A5FA),
    secondaryAccent = Color(0xFF38BDF8),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    borderSubtle = Color(0xFF334155),
    isDarkChrome = true
)

val PastelSagePalette = InkVisualPalette(
    style = AppVisualStyle.PASTEL_SAGE,
    deskBackground = Color(0xFFE9EEE9),
    topChromeBg = Color(0xFFF7F8F4),
    tabBarBg = Color(0xFFE3EAE3),
    floatingIslandBg = Color(0xFFFCFDFB),
    libraryBg = Color(0xFFF2F5F0),
    cardBg = Color(0xFFFFFFFF),
    primaryAccent = Color(0xFF4F7A65),
    secondaryAccent = Color(0xFF7E6EA8),
    textPrimary = Color(0xFF1E2A24),
    textSecondary = Color(0xFF53665C),
    borderSubtle = Color(0xFFD2DDD3),
    isDarkChrome = false
)

val OledMidnightPalette = InkVisualPalette(
    style = AppVisualStyle.OLED_MIDNIGHT,
    deskBackground = Color(0xFF05070B),
    topChromeBg = Color(0xFF0E1117),
    tabBarBg = Color(0xFF090B10),
    floatingIslandBg = Color(0xFF161B26),
    libraryBg = Color(0xFF06080D),
    cardBg = Color(0xFF111622),
    primaryAccent = Color(0xFF818CF8),
    secondaryAccent = Color(0xFF22D3EE),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    borderSubtle = Color(0xFF263042),
    isDarkChrome = true
)

fun paletteForStyle(style: AppVisualStyle): InkVisualPalette = when (style) {
    AppVisualStyle.GOODNOTES_CLASSIC -> ClassicPalette
    AppVisualStyle.SAMSUNG_DARK -> SamsungDarkPalette
    AppVisualStyle.PASTEL_SAGE -> PastelSagePalette
    AppVisualStyle.OLED_MIDNIGHT -> OledMidnightPalette
}

val LocalInkPalette = staticCompositionLocalOf { ClassicPalette }

@Composable
fun InkNotesTheme(
    visualStyle: AppVisualStyle = AppVisualStyle.GOODNOTES_CLASSIC,
    content: @Composable () -> Unit
) {
    val palette = paletteForStyle(visualStyle)
    val colorScheme = if (palette.isDarkChrome) {
        darkColorScheme(
            primary = palette.primaryAccent,
            onPrimary = Color(0xFF020617),
            primaryContainer = palette.primaryAccent.copy(alpha = 0.22f),
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.secondaryAccent,
            background = palette.libraryBg,
            surface = palette.cardBg,
            surfaceVariant = palette.floatingIslandBg,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderSubtle,
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = palette.primaryAccent,
            onPrimary = Color.White,
            primaryContainer = palette.primaryAccent.copy(alpha = 0.14f),
            onPrimaryContainer = palette.primaryAccent,
            secondary = palette.secondaryAccent,
            background = palette.libraryBg,
            surface = palette.cardBg,
            surfaceVariant = palette.tabBarBg,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderSubtle,
            error = InkDanger
        )
    }

    CompositionLocalProvider(LocalInkPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
