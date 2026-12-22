package ru.cleaner.app.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.cleaner.app.data.ContactsCleaner
import ru.cleaner.app.data.ContactsScan
import ru.cleaner.app.data.MergeResult

data class ContactsUiState(
    val isBusy: Boolean = false,
    val scan: ContactsScan? = null,
    val selectedKeepers: Set<Long> = emptySet(),
    val message: String? = null,
)

class ContactsViewModel(application: Application) : AndroidViewModel(application) {

    private val cleaner = ContactsCleaner(application)

    var state by mutableStateOf(ContactsUiState())
        private set

    fun scan() = runBusy("Не удалось прочитать контакты") {
        val scan = withContext(Dispatchers.IO) { cleaner.scan() }
        state = state.copy(scan = scan, selectedKeepers = scan.allKeeperIds())
    }

    fun toggleGroup(keeperId: Long) {
        val selected = state.selectedKeepers
        state = state.copy(
            selectedKeepers = if (keeperId in selected) selected - keeperId else selected + keeperId,
        )
    }

    fun mergeSelected() = runBusy("Не удалось объединить контакты") {
        val groups = state.scan?.groups.orEmpty().filter { it.keeper.id in state.selectedKeepers }
        val result = withContext(Dispatchers.IO) { cleaner.merge(groups) }
        val refreshed = withContext(Dispatchers.IO) { cleaner.scan() }
        state = state.copy(
            scan = refreshed,
            selectedKeepers = refreshed.allKeeperIds(),
            message = result.summary(),
        )
    }

    private fun runBusy(errorMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            state = state.copy(isBusy = true, message = null)
            try {
                block()
            } catch (error: Exception) {
                state = state.copy(message = "$errorMessage: ${error.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                state = state.copy(isBusy = false)
            }
        }
    }
}

private fun ContactsScan.allKeeperIds(): Set<Long> = groups.map { it.keeper.id }.toSet()

private fun MergeResult.summary(): String =
    if (removedContacts == 0) {
        "Нечего объединять."
    } else {
        "Удалено дублей: $removedContacts, перенесено номеров и почт: $mergedFields. " +
            "Копия удалённых сохранена в «Загрузки»: $backupName"
    }
