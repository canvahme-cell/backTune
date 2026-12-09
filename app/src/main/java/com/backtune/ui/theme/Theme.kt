package com.backtune.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

private val CoralAccent = Color(0xFFFF6E4A)
private val CoralDeep = Color(0xFFD44D2C)

private val LightColors = lightColorScheme(
    primary = CoralDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD1),
    onPrimaryContainer = Color(0xFF3D0900),
    secondary = Color(0xFF5D5350),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E4E0),
    onSecondaryContainer = Color(0xFF2B1F1C),
    background = Color(0xFFFAF8F6),
    onBackground = Color(0xFF1A1918),
    surface = Color(0xFFFAF8F6),
    onSurface = Color(0xFF1A1918),
    surfaceVariant = Color(0xFFEBE5E2),
    onSurfaceVariant = Color(0xFF635B58),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F0ED),
    surfaceContainer = Color(0xFFEEEAE6),
    surfaceContainerHigh = Color(0xFFE8E2DE),
    surfaceContainerHighest = Color(0xFFE0D9D4),
    outline = Color(0xFFD5CCC7),
)

private val DarkColors = darkColorScheme(
    primary = CoralAccent,
    onPrimary = Color(0xFF3E0A00),
    primaryContainer = Color(0xFF5E2213),
    onPrimaryContainer = Color(0xFFFFDAD1),
    secondary = Color(0xFFD6C2BC),
    onSecondary = Color(0xFF392B27),
    secondaryContainer = Color(0xFF2B282A),
    onSecondaryContainer = Color(0xFFF2E6E2),
    background = Color(0xFF0F1013),
    onBackground = Color(0xFFF3F1F0),
    surface = Color(0xFF0F1013),
    onSurface = Color(0xFFF3F1F0),
    surfaceVariant = Color(0xFF25262B),
    onSurfaceVariant = Color(0xFFB5B0AD),
    surfaceContainerLowest = Color(0xFF141519),
    surfaceContainerLow = Color(0xFF1A1B20),
    surfaceContainer = Color(0xFF202127),
    surfaceContainerHigh = Color(0xFF272930),
    surfaceContainerHighest = Color(0xFF30323A),
    outline = Color(0xFF3B3D47),
)

@Composable
fun BackTuneTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    // Material You: follow the wallpaper palette on Android 12+.
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    // AMOLED: true black backgrounds save power on OLED screens.
    val colorScheme = if (darkTheme && pureBlack) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
        )
    } else {
        base
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = BackTuneTypography,
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            content()
        }
    }
}
