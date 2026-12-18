package tn.villaflow.app.ui.stocks

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.CatalogSection
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.catalog
import tn.villaflow.app.ui.VillaListViewModel

data class StockCatalogState(val query: String = "", val stock: StockData? = null) {
    val sections: List<CatalogSection> = stock?.catalog(query).orEmpty()
}

/** The products the app proposes, minus those the villa already follows. */
@HiltViewModel
class StockCatalogViewModel @Inject constructor(villa: CurrentVilla, sync: Synchronizer) :
    VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(StockCatalogState())
    val state: StateFlow<StockCatalogState> = mutableState.asStateFlow()

    init {
        follow { data -> mutableState.update { it.copy(stock = data.stock) } }
    }

    fun search(query: String) = mutableState.update { it.copy(query = query) }
}
