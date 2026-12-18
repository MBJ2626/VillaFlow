package tn.villaflow.app.ui.stocks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockLevel
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.stockLevel
import tn.villaflow.app.ui.SubmitViewModel

data class StockItemDetail(
    val item: StockItem,
    val category: StockCategory?,
    val quantity: java.math.BigDecimal,
    val level: StockLevel,
    /** Latest first. */
    val movements: List<StockMovement>,
    /** Movements undone since. */
    val reversed: Set<String> = emptySet()
)

data class StockItemDetailState(val detail: StockItemDetail? = null, val loaded: Boolean = false)

@HiltViewModel
class StockItemDetailViewModel @Inject constructor(
    private val stock: StockRepository,
    villa: CurrentVilla,
    private val sync: Synchronizer,
    saved: SavedStateHandle
) : SubmitViewModel() {
    private val itemId: String = checkNotNull(saved[ITEM_ID])
    private val mutableState = MutableStateFlow(StockItemDetailState())
    val state: StateFlow<StockItemDetailState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            villa.data.filterNotNull().collect { data ->
                val item = data.stock.item(itemId)
                val quantity = data.stock.quantity(itemId)
                mutableState.value =
                    StockItemDetailState(
                        item?.let {
                            StockItemDetail(
                                it,
                                data.stock.category(it.content.categoryId),
                                quantity,
                                stockLevel(quantity, it.content.minimum),
                                data.stock.movementsOf(itemId),
                                data.stock.movements.mapNotNullTo(mutableSetOf()) { m -> m.reversesId }
                            )
                        },
                        loaded = true
                    )
            }
        }
    }

    /** Takes it out of the lists. Its movements and its history stay. */
    fun archive() {
        val item = state.value.detail?.item ?: return
        send {
            try {
                stock.archive(item)
            } finally {
                sync.refresh()
            }
        }
    }

    fun forgetError() = reset()

    companion object {
        const val ITEM_ID = "itemId"
    }
}
