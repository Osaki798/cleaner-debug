package ru.cleaner.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.cleaner.app.data.FileGroup
import ru.cleaner.app.data.StorageScan
import ru.cleaner.app.viewmodel.StorageViewModel
import java.io.File

private const val LARGE_FILE_HINT = "от 100 МБ"

@Composable
fun FilesScreen(viewModel: StorageViewModel = viewModel()) {
    val context = LocalContext.current
    val state = viewModel.state
    var hasAccess by remember { mutableStateOf(context.hasAllFilesAccess()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasAccess = context.hasAllFilesAccess()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAccess = context.hasAllFilesAccess()
    }

    LaunchedEffect(hasAccess) {
        if (hasAccess && state.scan == null) viewModel.scan()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = "Файлы",
            subtitle = "Только общая память пользователя. Android/data и установленные приложения не сканируем и не трогаем.",
        )

        if (!hasAccess) {
            PermissionCard(
                title = "Нужен доступ ко всем файлам",
                description = "Без него приложение не увидит файлы в памяти телефона. Разрешите доступ, и файлы появятся в списке.",
                actionLabel = "Разрешить доступ",
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        context.startActivity(allFilesAccessIntent(context.packageName))
                    } else {
                        permissionLauncher.launch(legacyStoragePermissions)
                    }
                },
            )
        } else {
            state.message?.let { MessageCard(it) }
            if (state.isBusy) BusyStatus(text = state.progress)
            FilesActions(
                busy = state.isBusy,
                selectedCount = state.selectedPaths.size,
                selectedBytes = viewModel.selectedBytes(),
                onRescan = viewModel::scan,
                onDelete = { confirmDelete = true },
            )
            state.scan?.let { scan ->
                Text(
                    text = "Просмотрено файлов: ${scan.scannedFiles}, занято ${scan.totalBytes.toReadableSize()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilesList(
                scan = state.scan,
                selected = state.selectedPaths,
                onToggle = viewModel::toggle,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить выбранное?") },
            text = {
                Text(
                    "Удалим ${state.selectedPaths.size} объектов, это ${viewModel.selectedBytes().toReadableSize()}. " +
                        "Вернуть их будет нельзя.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteSelected()
                    },
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun FilesActions(
    busy: Boolean,
    selectedCount: Int,
    selectedBytes: Long,
    onRescan: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(onClick = onRescan, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text("Обновить список", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onDelete,
            enabled = !busy && selectedCount > 0,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Outlined.DeleteSweep, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                if (selectedCount > 0) "Удалить ${selectedBytes.toReadableSize()}" else "Ничего не выбрано",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ColumnScope.FilesList(
    scan: StorageScan?,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        scan?.let { result ->
            item { SectionTitle("Одинаковые файлы", "В каждой группе первая копия остаётся, остальные можно удалить.") }
            if (result.duplicateGroups.isEmpty()) item { EmptyNote("Одинаковых файлов не нашли.") }
            items(
                items = result.duplicateGroups,
                key = { group -> "group:${group.files.first().file.absolutePath}" },
            ) { group ->
                DuplicateFileGroup(group = group, selected = selected, onToggle = onToggle)
            }

            item { SectionTitle("Большие файлы", "Файлы $LARGE_FILE_HINT. Проверьте, что они вам не нужны.") }
            if (result.largeFiles.isEmpty()) item { EmptyNote("Больших файлов нет.") }
            items(
                items = result.largeFiles,
                key = { stored -> "large:${stored.file.absolutePath}" },
            ) { stored ->
                FileRow(
                    file = stored.file,
                    size = stored.size,
                    subtitle = stored.file.parentLabel(),
                    checked = stored.file.absolutePath in selected,
                    onToggle = { onToggle(stored.file.absolutePath) },
                )
            }

            item { SectionTitle("Быстрая очистка", "Временные файлы, установочные APK и пустые папки. Выбранное можно проверить перед удалением.") }
            if (result.junk.isEmpty()) item { EmptyNote("Мусора не нашли.") }
            items(
                items = result.junk,
                key = { junk -> "junk:${junk.file.absolutePath}" },
            ) { junk ->
                FileRow(
                    file = junk.file,
                    size = junk.size,
                    subtitle = junk.kind.title,
                    checked = junk.file.absolutePath in selected,
                    onToggle = { onToggle(junk.file.absolutePath) },
                )
            }
        }
    }
}

@Composable
private fun DuplicateFileGroup(group: FileGroup, selected: Set<String>, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Копий: ${group.files.size}. Можно освободить ${group.reclaimableBytes.toReadableSize()}",
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        group.files.forEachIndexed { index, stored ->
            val path = stored.file.absolutePath
            FileRow(
                file = stored.file,
                size = stored.size,
                subtitle = if (index == 0) "Первая копия, по умолчанию остаётся" else stored.file.parentLabel(),
                checked = path in selected,
                onToggle = { onToggle(path) },
            )
        }
    }
}

@Composable
private fun FileRow(file: File, size: Long, subtitle: String, checked: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name.ifEmpty { file.absolutePath },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = size.toReadableSize(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun File.parentLabel(): String {
    val root = Environment.getExternalStorageDirectory().absolutePath
    return (parent ?: "").removePrefix(root).ifEmpty { "Память телефона" }
}

private fun allFilesAccessIntent(packageName: String): Intent =
    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))

private fun Context.hasAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        hasPermissions(legacyStoragePermissions)
    }
