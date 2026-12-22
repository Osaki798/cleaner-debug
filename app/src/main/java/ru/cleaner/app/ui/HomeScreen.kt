package ru.cleaner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.cleaner.app.ui.theme.ThemeMode

@Composable
fun HomeScreen(
    onOpen: (CleanerTab) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(title = "Чистильщик", subtitle = "Порядок в контактах, файлах и галерее")
        HeroCard(onQuickClean = { onOpen(CleanerTab.FILES) })
        SectionCard(
            title = "Контакты",
            description = "Проверьте повторяющиеся номера и адреса почты перед объединением.",
            icon = Icons.Outlined.Contacts,
            onClick = { onOpen(CleanerTab.CONTACTS) },
        )
        SectionCard(
            title = "Файлы",
            description = "Дубликаты, крупные файлы и временные элементы — только в общей памяти.",
            icon = Icons.Outlined.Folder,
            onClick = { onOpen(CleanerTab.FILES) },
        )
        SectionCard(
            title = "Галерея",
            description = "Фото и видео. Отметьте лишние и удалите.",
            icon = Icons.Outlined.PhotoLibrary,
            onClick = { onOpen(CleanerTab.GALLERY) },
        )
        ThemeCard(themeMode = themeMode, onChange = onThemeModeChange)
    }
}

@Composable
private fun HeroCard(onQuickClean: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CleaningServices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
            Text(
                text = "Порядок без риска",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Text(
                text = "Установленные приложения и их данные не трогаем. Файлы удаляются только после вашей проверки и подтверждения.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Button(
                onClick = onQuickClean,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onPrimary,
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text("Быстрая очистка")
            }
        }
    }
}

@Composable
private fun ThemeCard(themeMode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Оформление",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Тёмная тема мягче для глаз при слабом свете. Системная следует настройкам телефона.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = mode == themeMode,
                        onClick = { onChange(mode) },
                        label = { Text(mode.label) },
                    )
                }
            }
        }
    }
}
