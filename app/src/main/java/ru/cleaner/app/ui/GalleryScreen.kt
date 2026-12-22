package ru.cleaner.app.ui

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.cleaner.app.data.MediaFilter
import ru.cleaner.app.data.MediaItem
import ru.cleaner.app.data.mediaPermissions
import ru.cleaner.app.viewmodel.GalleryViewModel

@Composable
fun GalleryScreen(viewModel: GalleryViewModel = viewModel()) {
    val context = LocalContext.current
    val state = viewModel.state
    var hasAccess by remember { mutableStateOf(context.hasPermissions(mediaPermissions())) }
    var confirmDelete by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasAccess = context.hasPermissions(mediaPermissions())
    }

    val confirmationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onConfirmationResult(confirmed = result.resultCode == Activity.RESULT_OK)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAccess = context.hasPermissions(mediaPermissions())
    }

    LaunchedEffect(hasAccess) {
        if (hasAccess && state.items.isEmpty()) viewModel.load()
    }

    LaunchedEffect(state.pendingConfirmation) {
        state.pendingConfirmation?.let { sender ->
            confirmationLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    val selectedItems = state.selectedItems
    val selectedBytes = selectedItems.sumOf { it.size }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = "Галерея",
            subtitle = "Фото и видео. Отметьте лишнее и удалите. Система покажет подтверждение.",
        )

        if (!hasAccess) {
            PermissionCard(
                title = "Нужен доступ к фото и видео",
                description = "Без него галерея пустая. Разрешите доступ, и фото с видео появятся здесь.",
                actionLabel = "Разрешить доступ",
                onAction = { permissionLauncher.launch(mediaPermissions()) },
            )
        } else {
            state.message?.let { MessageCard(it) }
            if (state.isLoading) BusyStatus(text = "Загружаю фото и видео")
            FilterRow(selected = state.filter, onSelect = viewModel::setFilter)
            SelectionBar(
                count = selectedItems.size,
                bytes = selectedBytes,
                onDelete = { confirmDelete = true },
            )
            if (!state.isLoading && state.visibleItems.isEmpty()) {
                EmptyNote("Здесь пока пусто.")
            }
            MediaGrid(
                mediaItems = state.visibleItems,
                selectedKeys = state.selectedKeys,
                loadThumbnail = viewModel::thumbnail,
                onToggle = viewModel::toggleSelection,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить выбранное?") },
            text = {
                Text(
                    "Удалим ${selectedItems.size} файлов, это ${selectedBytes.toReadableSize()}. " +
                        "Система попросит подтвердить удаление.",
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
private fun FilterRow(selected: MediaFilter, onSelect: (MediaFilter) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(filter.label) },
            )
        }
    }
}

@Composable
private fun SelectionBar(count: Int, bytes: Long, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (count > 0) "Выбрано: $count, ${bytes.toReadableSize()}" else "Выберите фото или видео",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onDelete, enabled = count > 0) {
            Text("Удалить")
        }
    }
}

@Composable
private fun ColumnScope.MediaGrid(
    mediaItems: List<MediaItem>,
    selectedKeys: Set<String>,
    loadThumbnail: suspend (MediaItem) -> Bitmap?,
    onToggle: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(items = mediaItems, key = { it.key }) { item ->
            MediaTile(
                item = item,
                selected = item.key in selectedKeys,
                loadThumbnail = loadThumbnail,
                onToggle = { onToggle(item.key) },
            )
        }
    }
}

@Composable
private fun MediaTile(
    item: MediaItem,
    selected: Boolean,
    loadThumbnail: suspend (MediaItem) -> Bitmap?,
    onToggle: () -> Unit,
) {
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, key1 = item.key) {
        value = loadThumbnail(item)?.asImageBitmap()
    }
    val kindLabel = if (item.isVideo) "Видео" else "Фото"

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { contentDescription = "$kindLabel ${item.name}" }
            .selectable(selected = selected, role = Role.Checkbox, onClick = onToggle),
    ) {
        thumbnail?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (item.isVideo) {
            VideoBadge(modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
        }
        SelectionMark(selected = selected, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

@Composable
private fun VideoBadge(modifier: Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = "Видео",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.surface,
        )
    }
}

@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
