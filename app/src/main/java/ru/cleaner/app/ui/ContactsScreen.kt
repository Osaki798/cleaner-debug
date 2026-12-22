package ru.cleaner.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.cleaner.app.data.DuplicateGroup
import ru.cleaner.app.viewmodel.ContactsViewModel

private val contactPermissions: Array<String> = arrayOf(
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.WRITE_CONTACTS,
) + if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) legacyStoragePermissions else emptyArray<String>()

@Composable
fun ContactsScreen(viewModel: ContactsViewModel = viewModel()) {
    val context = LocalContext.current
    val state = viewModel.state
    var hasAccess by remember { mutableStateOf(context.hasPermissions(contactPermissions)) }
    var confirmMerge by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasAccess = results.values.all { granted -> granted }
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
            title = "Контакты",
            subtitle = "Находим одних и тех же людей по номеру и почте.",
        )

        if (!hasAccess) {
            PermissionCard(
                title = "Нужен доступ к контактам",
                description = "Контакты читаются только на этом телефоне и никуда не отправляются.",
                actionLabel = "Разрешить доступ",
                onAction = { permissionLauncher.launch(contactPermissions) },
            )
        } else {
            state.message?.let { MessageCard(it) }
            if (state.isBusy) BusyStatus(text = null)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = viewModel::scan,
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Проверить")
                }
                Button(
                    onClick = { confirmMerge = true },
                    enabled = !state.isBusy && state.selectedKeepers.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.CallMerge, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Объединить (${state.selectedKeepers.size})")
                }
            }

            state.scan?.let { scan ->
                Text(
                    text = if (scan.groups.isEmpty()) {
                        "Дублей не нашли. Контактов: ${scan.totalContacts}."
                    } else {
                        "Контактов: ${scan.totalContacts}. Групп дублей: ${scan.groups.size}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = state.scan?.groups.orEmpty(),
                    key = { group -> group.keeper.id },
                ) { group ->
                    DuplicateGroupCard(
                        group = group,
                        checked = group.keeper.id in state.selectedKeepers,
                        onToggle = { viewModel.toggleGroup(group.keeper.id) },
                    )
                }
            }
        }
    }

    if (confirmMerge) {
        AlertDialog(
            onDismissRequest = { confirmMerge = false },
            title = { Text("Объединить контакты?") },
            text = {
                Text(
                    "Лишние карточки удалятся, а их номера и почта перейдут в оставшуюся. " +
                        "Копия удалённых сохранится в папку «Загрузки».",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmMerge = false
                        viewModel.mergeSelected()
                    },
                ) {
                    Text("Объединить")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmMerge = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun DuplicateGroupCard(group: DuplicateGroup, checked: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = group.keeper.name.ifBlank { "Без имени" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Останется: ${(group.keeper.phones + group.keeper.emails).take(2).joinToString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Удалится: ${group.extras.joinToString { it.name.ifBlank { "Без имени" } }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
