package com.workmate.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Indigo = Color(0xFF2F3C9E)
private val IndigoLight = Color(0xFFBAC3FF)
private val Teal = Color(0xFF00897B)
private val TealLight = Color(0xFF6FD8C8)

private val LightColors = lightColorScheme(
    primary = Indigo, onPrimary = Color.White, primaryContainer = Color(0xFFDFE0FF), onPrimaryContainer = Color(0xFF000B62),
    secondary = Teal, onSecondary = Color.White, secondaryContainer = Color(0xFFB9F1E6), onSecondaryContainer = Color(0xFF00201C),
    background = Color(0xFFF7F8FC), surface = Color(0xFFF7F8FC), surfaceVariant = Color(0xFFE3E1EC),
    surfaceContainer = Color(0xFFEDEEF6), surfaceContainerHigh = Color(0xFFE6E7F0),
    error = Color(0xFFBA1A1A)
)

private val DarkColors = darkColorScheme(
    primary = IndigoLight, onPrimary = Color(0xFF0F1D80), primaryContainer = Color(0xFF2A3596), onPrimaryContainer = Color(0xFFDFE0FF),
    secondary = TealLight, onSecondary = Color(0xFF003731), secondaryContainer = Color(0xFF005048), onSecondaryContainer = Color(0xFFB9F1E6),
    background = Color(0xFF121318), surface = Color(0xFF121318), surfaceVariant = Color(0xFF46464F),
    surfaceContainer = Color(0xFF1F1F25), surfaceContainerHigh = Color(0xFF292A2F)
)

/** Status colours that Material doesn't define: success / warning / neutral, readable in both themes. */
@Immutable
data class StatusColors(val success: Color, val onSuccess: Color, val warning: Color, val onWarning: Color, val neutral: Color, val onNeutral: Color)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Color(0xFFD7F5DD), Color(0xFF0B5D1E), Color(0xFFFFE9C2), Color(0xFF7A4B00), Color(0xFFE6E7F0), Color(0xFF45464F))
}

private val LightStatus = StatusColors(Color(0xFFD7F5DD), Color(0xFF0B5D1E), Color(0xFFFFE9C2), Color(0xFF7A4B00), Color(0xFFE6E7F0), Color(0xFF45464F))
private val DarkStatus = StatusColors(Color(0xFF1E4D2B), Color(0xFFB4F1C1), Color(0xFF5A3D00), Color(0xFFFFDDA6), Color(0xFF34353B), Color(0xFFC6C6D0))

private val AppTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

val NumberStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold)

@Composable
fun WorkMateTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, typography = AppTypography, content = content)
    }
}
