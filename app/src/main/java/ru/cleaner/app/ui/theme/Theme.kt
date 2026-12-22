package ru.cleaner.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    LIGHT("Светлая"),
    DARK("Тёмная"),
}

private val LightCleanerColors = lightColorScheme(
    primary = Color(0xFF0B7A6E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD5F0EB),
    onPrimaryContainer = Color(0xFF05302B),
    secondary = Color(0xFF4F6563),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE8E6),
    onSecondaryContainer = Color(0xFF1B2C2A),
    background = Color(0xFFF3F8F7),
    onBackground = Color(0xFF13201E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF13201E),
    surfaceVariant = Color(0xFFE6EEEC),
    onSurfaceVariant = Color(0xFF4A5C59),
    outline = Color(0xFFA9BAB7),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val DarkCleanerColors = darkColorScheme(
    primary = Color(0xFF5CD2C2),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0E4F48),
    onPrimaryContainer = Color(0xFFCDF2EB),
    secondary = Color(0xFFB2CCC8),
    onSecondary = Color(0xFF1E3431),
    secondaryContainer = Color(0xFF344B48),
    onSecondaryContainer = Color(0xFFCEE8E4),
    background = Color(0xFF0E1817),
    onBackground = Color(0xFFDDEBE8),
    surface = Color(0xFF172422),
    onSurface = Color(0xFFDDEBE8),
    surfaceVariant = Color(0xFF223130),
    onSurfaceVariant = Color(0xFFA9BDB9),
    outline = Color(0xFF6E8581),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

@Composable
fun CleanerTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkCleanerColors else LightCleanerColors,
        content = content,
    )
}
