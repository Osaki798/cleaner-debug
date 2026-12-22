package ru.cleaner.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ru.cleaner.app.data.isLowEndDevice
import ru.cleaner.app.ui.CleanerApp
import ru.cleaner.app.ui.theme.CleanerTheme
import ru.cleaner.app.viewmodel.ThemeViewModel

private const val LOW_END_REFRESH_RATE_HZ = 60f

class MainActivity : ComponentActivity() {

    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (isLowEndDevice()) {
            window.attributes = window.attributes.apply {
                preferredRefreshRate = LOW_END_REFRESH_RATE_HZ
            }
        }
        setContent {
            CleanerTheme(themeMode = themeViewModel.themeMode) {
                CleanerApp(
                    themeMode = themeViewModel.themeMode,
                    onThemeModeChange = themeViewModel::selectTheme,
                )
            }
        }
    }
}
