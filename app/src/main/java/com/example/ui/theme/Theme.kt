package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val NovaDarkColorScheme = darkColorScheme(
    primary = NovaCyan,
    onPrimary = VoidObsidian,
    primaryContainer = Color(0xFF0C3A5E),
    onPrimaryContainer = NovaCyanBright,
    secondary = NovaIndigo,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E2252),
    onSecondaryContainer = Color(0xFFC7D2FE),
    tertiary = NovaMint,
    onTertiary = VoidObsidian,
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = MidnightSlate,
    onBackground = TextDarkPrimary,
    surface = MidnightSlate,
    onSurface = TextDarkPrimary,
    surfaceVariant = SurfaceDark1,
    onSurfaceVariant = TextDarkSecondary,
    surfaceContainerLowest = VoidObsidian,
    surfaceContainerLow = SurfaceDark1,
    surfaceContainer = SurfaceDark2,
    surfaceContainerHigh = SurfaceDark3,
    surfaceContainerHighest = Color(0xFF253556),
    outline = BorderDark,
    outlineVariant = Color(0xFF1B2740),
    error = NovaRose,
    onError = VoidObsidian,
    errorContainer = Color(0xFF4C0519),
    onErrorContainer = Color(0xFFFECDD3),
)

private val NovaLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background = PearlWhite,
    onBackground = TextLightPrimary,
    surface = PearlWhite,
    onSurface = TextLightPrimary,
    surfaceVariant = SurfaceLight1,
    onSurfaceVariant = TextLightSecondary,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SurfaceLight1,
    surfaceContainer = Color(0xFFEAEEF5),
    surfaceContainerHigh = SurfaceLight2,
    surfaceContainerHighest = Color(0xFFD5DCE6),
    outline = BorderLight,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
)

val NovaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun NovaLiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NovaDarkColorScheme else NovaLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = NovaShapes,
        content = content
    )
}
