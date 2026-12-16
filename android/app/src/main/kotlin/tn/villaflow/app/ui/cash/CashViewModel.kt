package tn.villaflow.app.ui.cash

import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.CashLine
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashTotals
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.isIn
import tn.villaflow.app.domain.totals
import tn.villaflow.app.domain.withBalances
import tn.villaflow.app.ui.VillaListViewModel

data class CashState(
    val today: LocalDate,
    /** Null means every month. */
    val month: YearMonth?,
    /** The whole cashbox. Null until the villa was read once. */
    val movements: List<CashMovement>? = null,
    val lowThreshold: BigDecimal? = null
) {
    /** Whatever the month shown. */
    val balance: BigDecimal? = movements?.totals()?.balance
    val isLow: Boolean = balance != null && lowThreshold != null && balance < lowThreshold

    private val shown = movements.orEmpty().filter { it.content.date.isIn(month) }
    val totals: CashTotals = shown.totals()
    val lines: List<CashLine> =
        movements.orEmpty().withBalances().filter { it.movement.content.date.isIn(month) }
}

@HiltViewModel
class CashViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val session: SessionStore,
    private val clock: Clock
) : VillaListViewModel(villa, sync) {
    private val mutableState =
        LocalDate.now(clock).let { MutableStateFlow(CashState(today = it, month = YearMonth.from(it))) }
    val state: StateFlow<CashState> = mutableState.asStateFlow()

    init {
        follow { data ->
            mutableState.update {
                it.copy(movements = data.movements, lowThreshold = session.villa?.lowCashThreshold)
            }
        }
    }

    /** The threshold may have changed in the settings, and the app may stay open overnight. */
    fun onShown() = mutableState.update {
        it.copy(today = LocalDate.now(clock), lowThreshold = session.villa?.lowCashThreshold)
    }

    fun show(month: YearMonth?) = mutableState.update { it.copy(month = month) }
}
