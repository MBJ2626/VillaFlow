package tn.villaflow.app.ui.stocks

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.StockFilter
import tn.villaflow.app.domain.StockSummary
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.domain.matching
import tn.villaflow.app.domain.summary
import tn.villaflow.app.ui.VillaListViewModel

data class StocksState(
    val filter: StockFilter = StockFilter(),
    /** Null until the villa was read once. */
    val items: List<TrackedItem>? = null,
    val categories: List<StockCategory> = emptyList(),
    /** Lines still to buy or in the basket. */
    val shopping: Int = 0
) {
    val summary: StockSummary = items.orEmpty().summary()
    val visible: List<TrackedItem> = items.orEmpty().matching(filter, categories)

    /** The categories that hold at least one product: the others would only lead to an empty list. */
    val usedCategories: List<StockCategory> =
        items.orEmpty().map { it.item.content.categoryId }.toSet()
            .let { used -> categories.filter { it.id in used } }
}

@HiltViewModel
class StocksViewModel @Inject constructor(villa: CurrentVilla, sync: Synchronizer, restock: RestockRequest) :
    VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(StocksState())
    val state: StateFlow<StocksState> = mutableState.asStateFlow()

    init {
        follow { data ->
            mutableState.update {
                it.copy(
                    items = data.stock.tracked(),
                    categories = data.stock.categories,
                    shopping = data.stock.shopping.count { line -> line.isOpen }
                )
            }
        }
        viewModelScope.launch {
            restock.pending.filter { it }.collect {
                mutableState.update { it.copy(filter = StockFilter(restock = true)) }
                restock.taken()
            }
        }
    }

    fun filter(change: StockFilter.() -> StockFilter) = mutableState.update {
        it.copy(filter = it.filter.change())
    }
}
