package tn.villaflow.app.ui.stocks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.alertCount

/** The number on the Stocks tab: products low or run out, from what the phone already read. */
@HiltViewModel
class StockBadgeViewModel @Inject constructor(villa: CurrentVilla) : ViewModel() {
    val count: StateFlow<Int> =
        villa.data.map { it?.stock?.alertCount() ?: 0 }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), 0)

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
