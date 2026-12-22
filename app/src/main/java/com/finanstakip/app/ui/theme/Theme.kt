package com.finanstakip.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkCobaltAction = Color(0xFF2856DD)
private val LightCobaltAction = Color(0xFF234BD0)

// Material also uses primary for text, switches, and focus outlines. Filled actions use deeper cobalt with white ink.
internal val LocalPrimaryActionColor = staticCompositionLocalOf { LightCobaltAction }

private val DarkGraphite = darkColorScheme(
    primary = Color(0xFFA1C4FF),
    onPrimary = Color(0xFF15274D),
    primaryContainer = Color(0xFF354F78),
    onPrimaryContainer = Color(0xFFF3F6FC),
    inversePrimary = LightCobaltAction,
    secondary = Color(0xFFBAC7DB),
    onSecondary = Color(0xFF1C222C),
    secondaryContainer = Color(0xFF354F78),
    onSecondaryContainer = Color(0xFFF3F6FC),
    background = Color(0xFF1C222C),
    surface = Color(0xFF283342),
    surfaceTint = Color(0xFFA1C4FF),
    surfaceContainerLowest = Color(0xFF1C222C),
    surfaceContainerLow = Color(0xFF263141),
    surfaceContainer = Color(0xFF283342),
    surfaceContainerHigh = Color(0xFF344256),
    surfaceContainerHighest = Color(0xFF3B4A60),
    surfaceVariant = Color(0xFF364458),
    onBackground = Color(0xFFF3F6FC),
    onSurface = Color(0xFFF3F6FC),
    onSurfaceVariant = Color(0xFFBAC7DB),
    inverseSurface = Color(0xFFE8EEF7),
    inverseOnSurface = Color(0xFF16253D),
    outline = Color(0xFF8599B6),
    outlineVariant = Color(0xFF485B75),
    tertiary = Color(0xFF43D9A0),
    onTertiary = Color(0xFF102F25),
    tertiaryContainer = Color(0xFF194337),
    onTertiaryContainer = Color(0xFFACF0D6),
    error = Color(0xFFFF7B86),
    onError = Color(0xFF4D1420),
    errorContainer = Color(0xFF512B39),
    onErrorContainer = Color(0xFFFFDADF),
)

private val LightGraphite = lightColorScheme(
    primary = LightCobaltAction,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1E0FF),
    onPrimaryContainer = Color(0xFF16253D),
    inversePrimary = Color(0xFFA1C4FF),
    secondary = Color(0xFF465974),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1E0FF),
    onSecondaryContainer = Color(0xFF16253D),
    background = Color(0xFFF1F4F9),
    surface = Color.White,
    surfaceTint = LightCobaltAction,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F8FC),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE8EEF7),
    surfaceContainerHighest = Color(0xFFDBE5F3),
    surfaceVariant = Color(0xFFE9EFF8),
    onBackground = Color(0xFF16253D),
    onSurface = Color(0xFF16253D),
    onSurfaceVariant = Color(0xFF465974),
    inverseSurface = Color(0xFF1C222C),
    inverseOnSurface = Color(0xFFF3F6FC),
    outline = Color(0xFF6A7F9C),
    outlineVariant = Color(0xFFBACAE0),
    tertiary = Color(0xFF087755),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9F2E8),
    onTertiaryContainer = Color(0xFF0C4A36),
    error = Color(0xFFC12B45),
    onError = Color.White,
    errorContainer = Color(0xFFFFE1E5),
    onErrorContainer = Color(0xFF751D32),
)

private val RecordShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

@Composable
fun FinanceProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val actionColor = if (darkTheme) DarkCobaltAction else LightCobaltAction
    CompositionLocalProvider(LocalPrimaryActionColor provides actionColor) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkGraphite else LightGraphite,
            typography = Typography,
            shapes = RecordShapes,
            content = content,
        )
    }
}
