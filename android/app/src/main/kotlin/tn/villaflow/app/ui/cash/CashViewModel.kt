package tn.villaflow.app.ui.cash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CashLine
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.CashTotals
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.isIn
import tn.villaflow.app.domain.totals
import tn.villaflow.app.domain.withBalances

data class CashState(
    val today: LocalDate,
    /** Null means every month. */
    val month: YearMonth?,
    /** The whole cashbox. Null until the first answer. */
    val movements: List<CashMovement>? = null,
    val lowThreshold: BigDecimal? = null,
    val loading: Boolean = false,
    val error: AppError? = null
) {
    /** Whatever the month shown. Null until the first answer. */
    val balance: BigDecimal? = movements?.totals()?.balance
    val isLow: Boolean = balance != null && lowThreshold != null && balance < lowThreshold

    private val shown = movements.orEmpty().filter { it.content.date.isIn(month) }
    val totals: CashTotals = shown.totals()
    val lines: List<CashLine> =
        movements.orEmpty().withBalances().filter { it.movement.content.date.isIn(month) }
}

@HiltViewModel
class CashViewModel @Inject constructor(
    private val cash: CashRepository,
    private val session: SessionStore,
    private val clock: Clock
) : ViewModel() {
    private val mutableState =
        LocalDate.now(clock).let { MutableStateFlow(CashState(today = it, month = YearMonth.from(it))) }
    val state: StateFlow<CashState> = mutableState.asStateFlow()
    private var job: Job? = null

    /** Also called when coming back to the screen, to show what the other member added. */
    fun load() {
        val villa = session.villa ?: return
        job?.cancel()
        mutableState.update {
            it.copy(today = LocalDate.now(clock), lowThreshold = villa.lowCashThreshold, loading = true)
        }
        job =
            viewModelScope.launch {
                try {
                    val movements = cash.movements(villa.id)
                    mutableState.update { it.copy(movements = movements, loading = false, error = null) }
                } catch (e: AppException) {
                    mutableState.update { it.copy(loading = false, error = e.error) }
                }
            }
    }

    fun show(month: YearMonth?) = mutableState.update { it.copy(month = month) }
}
