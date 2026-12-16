package tn.villaflow.app.ui.advances

import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceStatus
import tn.villaflow.app.domain.AdvanceTotals
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.oldestFirst
import tn.villaflow.app.domain.totals
import tn.villaflow.app.ui.VillaListViewModel

data class AdvancesState(
    val today: LocalDate,
    /** Null until the villa was read once. */
    val advances: List<Advance>? = null,
    val reimbursements: List<Reimbursement> = emptyList()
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

    /** An advance the server does not know yet cannot be reimbursed. */
    val canReimburse: Boolean = open.any { it.local == null }

    val severalManagers: Boolean = advances.orEmpty().distinctBy { it.managerName }.size > 1
}

fun List<Advance>.creditor(): String? = map { it.managerName }.distinct().singleOrNull()

@HiltViewModel
class AdvancesViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val clock: Clock
) : VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(AdvancesState(LocalDate.now(clock)))
    val state: StateFlow<AdvancesState> = mutableState.asStateFlow()

    init {
        follow { data ->
            mutableState.update {
                it.copy(advances = data.advances, reimbursements = data.reimbursements)
            }
        }
    }

    /** The app may stay open overnight. */
    fun onShown() = mutableState.update { it.copy(today = LocalDate.now(clock)) }
}
