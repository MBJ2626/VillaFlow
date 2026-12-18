package tn.villaflow.app.ui.stocks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.ui.SubmitViewModel

data class StockMovementsState(val item: StockItem? = null, val stock: StockData? = null) {
    /** Latest first. */
    val movements: List<StockMovement> get() = item?.let { stock?.movementsOf(it.id) }.orEmpty()

    fun isReversed(movement: StockMovement) = stock?.isReversed(movement.id) == true

    fun canReverse(movement: StockMovement) = stock?.canReverse(movement) == true
}

/** Every movement of a product, each one open to an undoing. Undoing is online only. */
@HiltViewModel
class StockMovementsViewModel @Inject constructor(
    private val stock: StockRepository,
    villa: CurrentVilla,
    private val sync: Synchronizer,
    saved: SavedStateHandle
) : SubmitViewModel() {
    private val itemId: String = checkNotNull(saved[ITEM_ID])
    private val mutableState = MutableStateFlow(StockMovementsState())
    val state: StateFlow<StockMovementsState> = mutableState.asStateFlow()

    /** One key per undoing asked for: tapping twice records it once. */
    private var operationId = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            villa.data.filterNotNull().collect { data ->
                mutableState.value = StockMovementsState(data.stock.item(itemId), data.stock)
            }
        }
    }

    fun reverse(movement: StockMovement, reason: String) {
        if (reason.isBlank()) return reject(AppError.REASON_REQUIRED)
        send {
            try {
                stock.reverse(movement.id, reason, operationId)
                operationId = UUID.randomUUID().toString()
            } finally {
                sync.refresh()
            }
        }
    }

    fun forget() = reset()

    companion object {
        const val ITEM_ID = "itemId"
    }
}
