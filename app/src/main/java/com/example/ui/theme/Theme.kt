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
    primary = NovaOrange,
    onPrimary = Color.Black,
    primaryContainer = NovaOrangeContainer,
    onPrimaryContainer = NovaOrangeBright,
    secondary = NovaAmberGold,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2A1C08),
    onSecondaryContainer = NovaHoneyGold,
    tertiary = NovaSuccessGreen,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF0F2918),
    onTertiaryContainer = Color(0xFF86EFAC),
    background = VoidObsidian,
    onBackground = TextDarkPrimary,
    surface = VoidObsidian,
    onSurface = TextDarkPrimary,
    surfaceVariant = SurfaceDark1,
    onSurfaceVariant = TextDarkSecondary,
    surfaceContainerLowest = Color(0xFF050507),
    surfaceContainerLow = SurfaceDark1,
    surfaceContainer = SurfaceDark2,
    surfaceContainerHigh = SurfaceDark3,
    surfaceContainerHighest = Color(0xFF2D303A),
    outline = BorderDark,
    outlineVariant = BorderDarkSubtle,
    error = NovaDangerRed,
    onError = Color.White,
    errorContainer = Color(0xFF3B1214),
    onErrorContainer = Color(0xFFFCA5A5),
)

private val NovaLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF7C2D12),
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCFCE7),
    onTertiaryContainer = Color(0xFF14532D),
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
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

val NovaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(36.dp),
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
