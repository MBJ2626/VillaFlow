package tn.villaflow.app.ui.home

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
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Dashboard
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.dashboard
import tn.villaflow.app.domain.toRestock
import tn.villaflow.app.ui.VillaListViewModel
import tn.villaflow.app.ui.stocks.RestockRequest

data class HomeState(
    val today: LocalDate,
    private val data: VillaData? = null,
    val lowThreshold: BigDecimal? = null
) {
    /** Of the current month. Null until the villa was read once. */
    val board: Dashboard? = data?.dashboard(YearMonth.from(today))
    val overview: VillaOverview? get() = data?.overview
    val categories: List<Category> get() = data?.categories.orEmpty()
    val prep: PrepData get() = data?.prep ?: PrepData()
    val unread: Int get() = data?.notifications.orEmpty().count { !it.isRead }

    /** Products low or run out, those run out first. */
    val restock: List<TrackedItem> get() = data?.stock?.tracked().orEmpty().toRestock()
    val isCashLow: Boolean
        get() = board != null && lowThreshold != null && board.cashBalance < lowThreshold
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    villa: CurrentVilla,
    sync: Synchronizer,
    private val session: SessionStore,
    private val clock: Clock,
    private val restock: RestockRequest
) : VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(HomeState(LocalDate.now(clock)))
    val state: StateFlow<HomeState> = mutableState.asStateFlow()

    init {
        follow { data ->
            mutableState.update { it.copy(data = data, lowThreshold = session.villa?.lowCashThreshold) }
        }
    }

    /** The Stocks tab opens on the products the card lists. */
    fun showRestock() = restock.ask()

    /** The threshold may have changed in the settings, and the month while the app stayed open. */
    fun onShown() = mutableState.update {
        it.copy(today = LocalDate.now(clock), lowThreshold = session.villa?.lowCashThreshold)
    }
}
