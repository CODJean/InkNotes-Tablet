package com.inknotes.tablet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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

private val LightColors = lightColorScheme(
    primary = InkPrimary,
    onPrimary = Color.White,
    primaryContainer = InkPrimaryContainer,
    onPrimaryContainer = Color(0xFF0A246A),
    secondary = InkSecondary,
    background = InkSurfaceBg,
    surface = InkCardSurface,
    surfaceVariant = Color(0xFFECEFF6),
    onBackground = InkTextPrimary,
    onSurface = InkTextPrimary,
    onSurfaceVariant = InkTextSecondary,
    outline = InkOutline,
    error = InkDanger
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF38BDF8),
    background = Color(0xFF0F172A),
    surface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF283548),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF334155),
    error = Color(0xFFF87171)
)

@Composable
fun InkNotesTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
