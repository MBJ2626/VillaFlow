package tn.villaflow.app.ui.stocks

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The home card asks the Stocks tab to open on the products to buy again. The tab keeps its own state
 * between visits, so the ask waits here until the tab takes it.
 */
@Singleton
class RestockRequest @Inject constructor() {
    private val asked = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = asked.asStateFlow()

    fun ask() {
        asked.value = true
    }

    fun taken() {
        asked.value = false
    }
}
