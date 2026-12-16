package tn.villaflow.app.ui.expenses

import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseFilter
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.isIn
import tn.villaflow.app.domain.matching
import tn.villaflow.app.ui.VillaListViewModel

data class ExpenseListState(
    val today: LocalDate,
    /** Null means every month. */
    val month: YearMonth?,
    val filter: ExpenseFilter = ExpenseFilter(),
    /** Of every month, latest first. Null until the villa was read once. */
    val expenses: List<Expense>? = null,
    val categories: List<Category> = emptyList()
) {
    val visible: List<Expense> =
        expenses.orEmpty().filter { it.content.date.isIn(month) }.matching(filter)
}

@HiltViewModel
class ExpenseListViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val clock: Clock
) : VillaListViewModel(villa, sync) {
    private val mutableState =
        LocalDate.now(clock).let {
            MutableStateFlow(ExpenseListState(today = it, month = YearMonth.from(it)))
        }
    val state: StateFlow<ExpenseListState> = mutableState.asStateFlow()

    init {
        follow { data ->
            mutableState.update { it.copy(expenses = data.expenses, categories = data.categories) }
        }
    }

    /** The app may stay open overnight. */
    fun onShown() = mutableState.update { it.copy(today = LocalDate.now(clock)) }

    fun show(month: YearMonth?) = mutableState.update { it.copy(month = month) }

    fun filter(change: ExpenseFilter.() -> ExpenseFilter) =
        mutableState.update { it.copy(filter = it.filter.change()) }
}
