package com.mobilecourse.snaproll.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SlateBg = Color(0xFF0F172A)
val SlateCard = Color(0xFF1E293B)
val SlateSurface = Color(0xFF273449)
val EmeraldAccent = Color(0xFF10B981)
val SkyAccent = Color(0xFF38BDF8)
val AmberAccent = Color(0xFFF59E0B)
val CoralAccent = Color(0xFFFB7185)
val IndigoAccent = Color(0xFF818CF8)

private val SnapRollDarkScheme = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF052E16),
    secondary = SkyAccent,
    tertiary = AmberAccent,
    background = SlateBg,
    surface = SlateCard,
    surfaceVariant = SlateSurface,
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = CoralAccent
)

@Composable
fun SnapRollTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SnapRollDarkScheme,
        content = content
    )
}
