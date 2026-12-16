package tn.villaflow.app.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseFilter
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.matching

data class ExpenseListState(
    val today: LocalDate,
    /** Null means every month. */
    val month: YearMonth?,
    val filter: ExpenseFilter = ExpenseFilter(),
    /** Null until the first answer for this period. */
    val expenses: List<Expense>? = null,
    val categories: List<Category> = emptyList(),
    val loading: Boolean = false,
    val error: AppError? = null
) {
    val visible: List<Expense> = expenses.orEmpty().matching(filter)
}

@HiltViewModel
class ExpenseListViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    private val categories: CategoryRepository,
    private val session: SessionStore,
    private val clock: Clock
) : ViewModel() {
    private val mutableState =
        LocalDate.now(clock).let {
            MutableStateFlow(ExpenseListState(today = it, month = YearMonth.from(it)))
        }
    val state: StateFlow<ExpenseListState> = mutableState.asStateFlow()
    private var job: Job? = null

    /** Also called when coming back to the list, to show what the other member added. */
    fun load() {
        val villaId = session.villa?.id ?: return
        job?.cancel()
        val month = state.value.month
        mutableState.update { it.copy(today = LocalDate.now(clock), loading = true) }
        job =
            viewModelScope.launch {
                try {
                    coroutineScope {
                        val all = async { categories.categories(villaId) }
                        val found = expenses.expenses(villaId, month)
                        val names = all.await()
                        mutableState.update {
                            it.copy(expenses = found, categories = names, loading = false, error = null)
                        }
                    }
                } catch (e: AppException) {
                    mutableState.update { it.copy(loading = false, error = e.error) }
                }
            }
    }

    fun show(month: YearMonth?) {
        if (month == state.value.month) return
        mutableState.update { it.copy(month = month, expenses = null, error = null) }
        load()
    }

    fun filter(change: ExpenseFilter.() -> ExpenseFilter) =
        mutableState.update { it.copy(filter = it.filter.change()) }
}
