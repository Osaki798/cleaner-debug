package ru.cleaner.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import ru.cleaner.app.ui.theme.ThemeMode

enum class CleanerTab(val label: String, val icon: ImageVector) {
    HOME("Главная", Icons.Outlined.Home),
    CONTACTS("Контакты", Icons.Outlined.Contacts),
    FILES("Файлы", Icons.Outlined.Folder),
    GALLERY("Галерея", Icons.Outlined.PhotoLibrary),
}

@Composable
fun CleanerApp(themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    var currentTab by rememberSaveable { mutableStateOf(CleanerTab.HOME) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                CleanerTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == currentTab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (currentTab) {
                CleanerTab.HOME -> HomeScreen(
                    onOpen = { currentTab = it },
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                )
                CleanerTab.CONTACTS -> ContactsScreen()
                CleanerTab.FILES -> FilesScreen()
                CleanerTab.GALLERY -> GalleryScreen()
            }
        }
    }
}
