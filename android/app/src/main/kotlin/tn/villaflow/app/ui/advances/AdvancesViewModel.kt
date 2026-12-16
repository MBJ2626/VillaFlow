package tn.villaflow.app.ui.advances

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AdvanceStatus
import tn.villaflow.app.domain.AdvanceTotals
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.oldestFirst
import tn.villaflow.app.domain.totals

data class AdvancesState(
    val today: LocalDate,
    /** Null until the first answer. */
    val advances: List<Advance>? = null,
    val reimbursements: List<Reimbursement> = emptyList(),
    val loading: Boolean = false,
    val error: AppError? = null
) {
    val totals: AdvanceTotals = advances.orEmpty().totals()

    /** In the order they will be reimbursed. */
    val open: List<Advance> =
        advances.orEmpty().filter { it.status != AdvanceStatus.SETTLED }.oldestFirst()

    /** Latest first. */
    val settled: List<Advance> =
        advances.orEmpty().filter { it.status == AdvanceStatus.SETTLED }.oldestFirst().reversed()

    /** Null when the money is due to several managers, one after the other. */
    val creditor: String? = open.creditor()

    val severalManagers: Boolean = advances.orEmpty().distinctBy { it.managerName }.size > 1
}

fun List<Advance>.creditor(): String? = map { it.managerName }.distinct().singleOrNull()

@HiltViewModel
class AdvancesViewModel @Inject constructor(
    private val repository: AdvanceRepository,
    private val session: SessionStore,
    private val clock: Clock
) : ViewModel() {
    private val mutableState = MutableStateFlow(AdvancesState(LocalDate.now(clock)))
    val state: StateFlow<AdvancesState> = mutableState.asStateFlow()
    private var job: Job? = null

    /** Also called when coming back to the screen, to show what the other member added. */
    fun load() {
        val villaId = session.villa?.id ?: return
        job?.cancel()
        mutableState.update { it.copy(today = LocalDate.now(clock), loading = true) }
        job =
            viewModelScope.launch {
                try {
                    coroutineScope {
                        val paid = async { repository.reimbursements(villaId) }
                        val advances = repository.advances(villaId)
                        val reimbursements = paid.await()
                        mutableState.update {
                            it.copy(
                                advances = advances,
                                reimbursements = reimbursements,
                                loading = false,
                                error = null
                            )
                        }
                    }
                } catch (e: AppException) {
                    mutableState.update { it.copy(loading = false, error = e.error) }
                }
            }
    }
}
