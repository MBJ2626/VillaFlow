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
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.ShoppingForm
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
    val reversed: Set<String> = emptySet(),
    /** Still to buy or in the basket. */
    val onList: Boolean = false,
    /** What would bring it back to its target, offered when it is added to the list. */
    val suggested: java.math.BigDecimal? = null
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
                                data.stock.movements.mapNotNullTo(mutableSetOf()) { m -> m.reversesId },
                                onList = data.stock.shopping.any { line ->
                                    line.isOpen &&
                                        line.itemId == itemId
                                },
                                suggested = it.content.target?.let { target -> target - quantity }
                                    ?.takeIf { missing -> missing.signum() > 0 }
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

    /** Works offline, like the list itself. */
    fun addToList() {
        val detail = state.value.detail ?: return
        if (detail.onList) return
        send {
            sync.create(
                NewOperation.OfShoppingItem(
                    ShoppingForm.of(detail.item, java.util.UUID.randomUUID().toString(), detail.suggested)
                )
            )
            added.value = true
        }
    }

    /** True once added from here, for the confirmation; the screen stays open. */
    val added = MutableStateFlow(false)

    fun forgetError() = reset()

    companion object {
        const val ITEM_ID = "itemId"
    }
}
