package tn.villaflow.app.ui.history

import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.JournalEntry
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.journal
import tn.villaflow.app.ui.VillaListViewModel

data class HistoryState(
    val today: LocalDate,
    private val data: VillaData? = null,
    /** Null means all of them. */
    val action: ChangeAction? = null,
    val query: String = ""
) {
    val entries: List<JournalEntry> = data?.journal(action, query).orEmpty()
    val categories: List<Category> get() = data?.categories.orEmpty()
    val isFiltered: Boolean get() = action != null || query.isNotBlank()
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val clock: Clock
) : VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(HistoryState(LocalDate.now(clock)))
    val state: StateFlow<HistoryState> = mutableState.asStateFlow()

    init {
        follow { data -> mutableState.update { it.copy(data = data) } }
    }

    /** The app may stay open overnight. */
    fun onShown() = mutableState.update { it.copy(today = LocalDate.now(clock)) }

    fun show(action: ChangeAction?) = mutableState.update { it.copy(action = action) }

    fun search(query: String) = mutableState.update { it.copy(query = query) }
}
