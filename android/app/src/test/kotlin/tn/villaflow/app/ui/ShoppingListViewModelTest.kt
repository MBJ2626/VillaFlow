package tn.villaflow.app.ui

import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.Phone
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.ShoppingForm
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemContent
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.stocks.ShoppingListViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class ShoppingListViewModelTest {
    private val at = Instant.parse("2026-12-18T09:00:00Z")
    private val paper = StockItem(
        "paper",
        StockItemContent(
            "Papier toilette",
            "shelf",
            StockUnit.ROLL,
            BigDecimal("4.000"),
            BigDecimal("12.000"),
            null,
            null,
            null
        ),
        false,
        1,
        at
    )
    private val listed = ShoppingItem(
        "l1",
        null,
        "Ampoule E27",
        null,
        StockUnit.UNIT,
        ShoppingPriority.NORMAL,
        null,
        ShoppingState.TO_BUY,
        3,
        "Karim",
        at
    )
    private val phone = Phone().apply {
        store.holds(snapshot().copy(stock = StockData(items = listOf(paper), shopping = listOf(listed))))
    }

    private fun TestScope.model(): ShoppingListViewModel {
        val app = with(phone) { open() }
        return ShoppingListViewModel(phone.stock, app.villa, app.sync).also { advanceUntilIdle() }
    }

    @Test
    fun `the list shows what to buy and suggests the empty paper with its missing quantity`() = runTest {
        val state = model().state.value
        assertEquals(listOf("l1"), state.toBuy.map { it.id })
        assertEquals(
            listOf("paper" to BigDecimal("12.000")),
            state.suggestions.map {
                it.item.item.id to
                    it.quantity
            }
        )
    }

    @Test
    fun `adding a suggestion sends a line with the target quantity`() = runTest {
        val model = model()
        model.addSuggestion(model.state.value.suggestions.single())
        advanceUntilIdle()
        assertTrue(
            phone.stock.calls.single().matches(Regex("shop .+ paper 12")),
            phone.stock.calls.toString()
        )
    }

    @Test
    fun `ticking and removing go to the server with the version known`() = runTest {
        val model = model()
        model.toggle(listed)
        advanceUntilIdle()
        model.remove(listed)
        advanceUntilIdle()
        assertEquals(listOf("shop-state l1 BOUGHT", "shop-state l1 CANCELLED"), phone.stock.calls)
    }

    @Test
    fun `a free line needs a name`() = runTest {
        val model = model()
        model.add(ShoppingForm("op", label = " "))
        advanceUntilIdle()
        assertEquals(AppError.NAME_REQUIRED, model.submit.value.error)
        assertTrue(phone.stock.calls.isEmpty())
    }
}
