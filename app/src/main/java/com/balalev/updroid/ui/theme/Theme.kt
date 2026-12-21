package com.balalev.updroid.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.balalev.updroid.domain.model.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = UpDroidPrimaryDark,
    onPrimary = UpDroidOnPrimaryDark,
    primaryContainer = UpDroidPrimaryContainerDark,
    onPrimaryContainer = UpDroidOnPrimaryContainerDark,
    secondary = UpDroidSecondaryDark,
    onSecondary = UpDroidOnSecondaryDark,
    secondaryContainer = UpDroidSecondaryContainerDark,
    onSecondaryContainer = UpDroidOnSecondaryContainerDark,
    tertiary = UpDroidTertiaryDark,
    onTertiary = UpDroidOnTertiaryDark,
    tertiaryContainer = UpDroidTertiaryContainerDark,
    onTertiaryContainer = UpDroidOnTertiaryContainerDark,
    surface = UpDroidSurfaceDark,
    surfaceContainerLow = UpDroidSurfaceContainerLowDark,
    surfaceContainer = UpDroidSurfaceContainerDark,
    surfaceContainerHigh = UpDroidSurfaceContainerHighDark,
    surfaceContainerHighest = UpDroidSurfaceContainerHighestDark
)

private val LightColorScheme = lightColorScheme(
    primary = UpDroidPrimaryLight,
    onPrimary = UpDroidOnPrimaryLight,
    primaryContainer = UpDroidPrimaryContainerLight,
    onPrimaryContainer = UpDroidOnPrimaryContainerLight,
    secondary = UpDroidSecondaryLight,
    onSecondary = UpDroidOnSecondaryLight,
    secondaryContainer = UpDroidSecondaryContainerLight,
    onSecondaryContainer = UpDroidOnSecondaryContainerLight,
    tertiary = UpDroidTertiaryLight,
    onTertiary = UpDroidOnTertiaryLight,
    tertiaryContainer = UpDroidTertiaryContainerLight,
    onTertiaryContainer = UpDroidOnTertiaryContainerLight,
    surface = UpDroidSurfaceLight,
    surfaceContainerLow = UpDroidSurfaceContainerLowLight,
    surfaceContainer = UpDroidSurfaceContainerLight,
    surfaceContainerHigh = UpDroidSurfaceContainerHighLight,
    surfaceContainerHighest = UpDroidSurfaceContainerHighestLight
)

val UpDroidShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpDroidTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (dynamicColor) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (darkTheme) DarkColorScheme else LightColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = UpDroidShapes,
        typography = Typography,
        content = content
    )
}
