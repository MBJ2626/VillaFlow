package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeCategories
import tn.villaflow.app.FakeComments
import tn.villaflow.app.Phone
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.QueueState
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemContent
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.expense
import tn.villaflow.app.manager
import tn.villaflow.app.movement
import tn.villaflow.app.newExpense
import tn.villaflow.app.owner
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.categories.CategoriesViewModel
import tn.villaflow.app.ui.expenses.ExpenseDetailViewModel
import tn.villaflow.app.ui.expenses.ExpenseFormViewModel
import tn.villaflow.app.ui.expenses.ExpenseListViewModel
import tn.villaflow.app.ui.operations.RefusedEdit

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class ExpenseViewModelsTest {
    private val recent =
        listOf(
            expense("3", "Jardinier", categoryId = "garden", supplier = "Ali", author = manager),
            expense("2", "Chlore", categoryId = "pool", author = owner),
            expense("1", "Jardinier", categoryId = "garden", supplier = "Ali", author = owner)
        )
    private val all =
        listOf(
            Category("pool", "Piscine", null, 1, true),
            Category("garden", "Jardin", null, 2, true),
            Category("old", "Ancienne", null, 3, false),
            Category("power", "Électricité", null, 4, true)
        )
    private val phone = Phone()
    private val store = phone.store.apply { holds(villaWith(recent, "185.5")) }
    private val expenses = phone.expenses
    private val receipts = phone.receipts
    private val categories = FakeCategories(store)
    private val comments = FakeComments()
    private val saved = SavedStateHandle()
    private val clock = clockAt("2026-12-31T23:30:00Z")

    private lateinit var app: Phone.App

    private fun TestScope.open() = with(phone) { open(clock) }.also { app = it }

    private fun villaWith(expenses: List<Expense>, balance: String) =
        snapshot(categories = all, expenses = expenses, movements = listOf(movement("m", balance)))

    private fun TestScope.form(expenseId: String? = null): ExpenseFormViewModel {
        if (expenseId != null) saved[ExpenseFormViewModel.EXPENSE_ID] = expenseId
        open()
        return ExpenseFormViewModel(
            expenses,
            app.villa,
            app.sync,
            receipts,
            receipts,
            app.session,
            clock,
            saved
        ).also { advanceUntilIdle() }
    }

    private fun ExpenseFormViewModel.fill() = edit { copy(amount = "85", title = "Chlore") }

    @Test
    fun `a new form is ready to type, with my last category and today in Tunis`() = runTest {
        val state = form().state.value
        assertEquals("2027-01-01", state.form.date)
        assertEquals("pool", state.form.categoryId)
        assertEquals(FundingSource.CASHBOX, state.form.source)
        assertEquals(listOf("pool", "garden", "power"), state.choices?.categories?.map { it.id })
        assertEquals(listOf("Jardinier", "Chlore"), state.choices?.titles?.keys?.toList())
    }

    @Test
    fun `a suggested title brings back the category it had`() = runTest {
        val form = form()
        form.useTitle("Jardinier")
        assertEquals("Jardinier", form.state.value.form.title)
        assertEquals("garden", form.state.value.form.categoryId)
    }

    @Test
    fun `a product picked from the title menu names the purchase and comes into stock once`() = runTest {
        val chlorine =
            StockItem(
                "chl",
                StockItemContent("Chlore", "pool", StockUnit.KG, BigDecimal.ZERO, null, null, null, null),
                false,
                1,
                Instant.parse("2026-12-18T09:00:00Z")
            )
        store.holds(villaWith(recent, "185.5").copy(stock = StockData(items = listOf(chlorine))))
        val form = form()
        form.edit { copy(categoryId = "garden") }
        form.useProduct("chl")
        form.useProduct("chl")
        val typed = form.state.value.form
        assertEquals("Chlore", typed.title)
        assertEquals("pool", typed.categoryId)
        assertEquals(listOf("chl" to StockUnit.KG), typed.stock.map { it.itemId to it.unit })
    }

    @Test
    fun `a product never bought before keeps the category the user chose`() = runTest {
        val tablets =
            StockItem(
                "tab",
                StockItemContent(
                    "Pastilles",
                    "shelf-pool",
                    StockUnit.BOX,
                    BigDecimal.ZERO,
                    null,
                    null,
                    null,
                    null
                ),
                false,
                1,
                Instant.parse("2026-12-18T09:00:00Z")
            )
        val shelves = listOf(StockCategory("shelf-pool", "Piscine", 5, true))
        store.holds(villaWith(recent, "185.5").copy(stock = StockData(shelves, listOf(tablets))))
        val form = form()
        form.edit { copy(categoryId = "garden") }
        form.useProduct("tab")
        assertEquals("garden", form.state.value.form.categoryId)
    }

    @Test
    fun `a product bought before takes the category of its first purchase`() = runTest {
        val firstThenOther =
            listOf(
                expense("6", "chlore", categoryId = "power", author = owner),
                expense("5", "Chlore", categoryId = "pool", author = owner)
            )
        val chlorine =
            StockItem(
                "chl",
                StockItemContent(
                    "Chlore",
                    "shelf-pool",
                    StockUnit.KG,
                    BigDecimal.ZERO,
                    null,
                    null,
                    null,
                    null
                ),
                false,
                1,
                Instant.parse("2026-12-18T09:00:00Z")
            )
        store.holds(villaWith(firstThenOther, "185.5").copy(stock = StockData(items = listOf(chlorine))))
        val form = form()
        form.edit { copy(categoryId = "garden") }
        form.useProduct("chl")
        assertEquals("pool", form.state.value.form.categoryId)
    }

    @Test
    fun `picking another product for the title replaces the first one while it has no quantity`() = runTest {
        fun product(id: String, name: String) = StockItem(
            id,
            StockItemContent(name, "shelf", StockUnit.UNIT, BigDecimal.ZERO, null, null, null, null),
            false,
            1,
            Instant.parse("2026-12-18T09:00:00Z")
        )
        store.holds(
            villaWith(recent, "185.5").copy(
                stock = StockData(items = listOf(product("a", "Ampoules"), product("s", "Savon")))
            )
        )
        val form = form()
        form.useProduct("a")
        form.useProduct("s")
        assertEquals(listOf("s"), form.state.value.form.stock.map { it.itemId })
        form.edit { copy(stock = stock.map { it.copy(quantity = "2") }) }
        form.useProduct("a")
        assertEquals(listOf("s", "a"), form.state.value.form.stock.map { it.itemId })
    }

    @Test
    fun `opened from the shopping list, the purchase holds the basket and settles its lines`() = runTest {
        val paper = StockItem(
            "paper",
            StockItemContent(
                "Papier toilette",
                "shelf",
                StockUnit.ROLL,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null
            ),
            false,
            1,
            Instant.parse("2026-12-18T09:00:00Z")
        )
        fun line(id: String, itemId: String?, label: String?, state: ShoppingState, wanted: String?) =
            ShoppingItem(
                id, itemId, label,
                wanted?.let {
                    BigDecimal(it).setScale(3)
                },
                StockUnit.ROLL, ShoppingPriority.NORMAL,
                null, state, 1, "Karim", Instant.parse("2026-12-18T09:00:00Z")
            )
        store.holds(
            villaWith(recent, "185.5").copy(
                stock = StockData(
                    items = listOf(paper),
                    shopping = listOf(
                        line("l1", "paper", null, ShoppingState.BOUGHT, "9"),
                        line("l2", null, "Ampoule E27", ShoppingState.BOUGHT, null),
                        line("l3", null, "Éponges", ShoppingState.TO_BUY, null)
                    )
                )
            )
        )
        saved[ExpenseFormViewModel.FROM_SHOPPING] = true
        val form = form()
        val typed = form.state.value.form
        assertEquals("", typed.title, "two articles: the title is left to type")
        assertEquals(
            listOf(Triple("paper", "9", "l1")),
            typed.stock.map {
                Triple(it.itemId, it.quantity, it.shoppingItemId)
            }
        )
        assertEquals(listOf("l2"), typed.settles.map { it.shoppingItemId })
        form.edit { copy(amount = "30", title = "Courses") }
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertEquals(
            1,
            phone.stock.calls.count {
                it.startsWith("purchase") &&
                    it.endsWith("paper=9 settles l2")
            }
        )
    }

    @Test
    fun `missing fields are marked after the first attempt and cleared one by one`() = runTest {
        val form = form()
        assertTrue(form.state.value.fieldErrors.isEmpty())
        form.submit()
        assertEquals(setOf(OperationField.AMOUNT, OperationField.TITLE), form.state.value.fieldErrors.keys)
        form.edit { copy(title = "Chlore") }
        assertEquals(setOf(OperationField.AMOUNT), form.state.value.fieldErrors.keys)
        assertTrue(expenses.calls.isEmpty())
    }

    @Test
    fun `receipts are sent once the expense exists`() = runTest {
        val form = form()
        form.fill()
        form.drafts.add(listOf("a", "bad", "b"))
        advanceUntilIdle()
        assertEquals(AppError.FILE_UNREADABLE, form.drafts.state.value.error)
        expenses.failure = AppError.NETWORK
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertFalse(form.state.value.sent)
        assertTrue(receipts.queued.isEmpty())
        assertEquals(listOf("a", "b"), receipts.kept)
        app.sync.synchronize()
        assertEquals(listOf("EXPENSE new a", "EXPENSE new b"), receipts.queued)
        assertEquals(1, expenses.calls.toSet().size, "both attempts carry the same operation id")
    }

    @Test
    fun `an amount changed after a lost answer corrects the first expense`() = runTest {
        val form = form()
        expenses.alreadyCreated = expense("new", title = "Chlore", amount = "80").content
        form.fill()
        form.submit()
        advanceUntilIdle()
        assertEquals("update new v1 Chlore 85.000", expenses.calls.last())
    }

    @Test
    fun `what was typed survives Android closing the app`() = runTest {
        form().apply {
            fill()
            drafts.add(listOf("a"))
            advanceUntilIdle()
        }
        val restored = form().state.value.form
        assertEquals(
            listOf("85", "Chlore", "a"),
            listOf(restored.amount, restored.title, restored.receipts.single().id)
        )
    }

    @Test
    fun `too little cash is announced, and the balance read again after a refusal`() = runTest {
        val form = form()
        form.edit { copy(amount = "185,501", title = "Pompe") }
        assertTrue(form.state.value.lacksCash)
        form.edit { copy(source = FundingSource.MANAGER_PERSONAL) }
        assertFalse(form.state.value.lacksCash)

        form.edit { copy(source = FundingSource.CASHBOX, amount = "100") }
        store.onServer = villaWith(recent, "20")
        expenses.failure = AppError.INSUFFICIENT_CASH
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.INSUFFICIENT_CASH, form.submit.value.error)
        assertTrue(form.state.value.lacksCash)
    }

    @Test
    fun `editing keeps a deactivated category and what the expense already took from the cashbox`() =
        runTest {
            store.holds(villaWith(listOf(expense("e", amount = "100", categoryId = "old")), "10"))
            val form = form("e")
            assertEquals("100,000", form.state.value.form.amount)
            assertTrue(form.state.value.choices!!.categories.any { it.id == "old" })
            form.edit { copy(amount = "110") }
            assertFalse(form.state.value.lacksCash)
            form.submit()
            advanceUntilIdle()
            assertEquals("update e v1 Test 110.000", expenses.calls.last())
        }

    @Test
    fun `a conflict shows the other member's version instead of overwriting it`() = runTest {
        store.holds(villaWith(listOf(expense("e", amount = "100")), "185.5"))
        val form = form("e")
        form.edit { copy(amount = "110") }
        store.onServer = villaWith(listOf(expense("e", amount = "130", version = 2)), "185.5")
        expenses.failure = AppError.VERSION_CONFLICT
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.VERSION_CONFLICT, form.submit.value.error)
        assertEquals("130,000", form.state.value.form.amount)
        form.edit { copy(amount = "140") }
        form.submit()
        advanceUntilIdle()
        assertEquals("update e v2 Test 140.000", expenses.calls.last())
    }

    @Test
    fun `the month and the filters choose among what the phone holds`() = runTest {
        store.holds(villaWith(listOf(expense("1", "Jardinier"), expense("2", "Peinture")), "185.5"))
        val list = ExpenseListViewModel(open().villa, app.sync, clock)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), list.state.value.visible.map { it.id }, "January is empty")
        list.show(null)
        assertEquals(2, list.state.value.visible.size)
        list.filter { copy(query = "jard") }
        assertEquals(listOf("1"), list.state.value.visible.map { it.id })
        assertEquals(0, store.reads)
    }

    @Test
    fun `a refused expense is corrected in place, and its removed receipt goes once it is saved`() = runTest {
        val kept = DraftReceipt("kept", "kept.jpg", "image/jpeg")
        val removed = DraftReceipt("removed", "removed.jpg", "image/jpeg")
        val refused = newExpense("op", "500", receipts = listOf(kept, removed))
        store.queue.value = listOf(queued(refused, QueueState.REFUSED, error = AppError.INSUFFICIENT_CASH))
        saved[RefusedEdit.QUEUED_ID] = "op"
        val form = form()
        assertEquals("500", form.state.value.form.amount)
        form.drafts.remove(removed)
        assertTrue(receipts.discarded.isEmpty())
        form.edit { copy(amount = "50") }
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertEquals("create op 50.000 CASHBOX op", expenses.calls.single())
        assertEquals(listOf("removed"), receipts.discarded)
        app.sync.synchronize()
        assertTrue(store.queue.value.isEmpty())
    }

    @Test
    fun `cancelling needs a reason, and a comment is never posted twice`() = runTest {
        store.holds(villaWith(listOf(expense("e")), "185.5"))
        saved[ExpenseFormViewModel.EXPENSE_ID] = "e"
        val detail =
            ExpenseDetailViewModel(
                expenses,
                open().villa,
                comments,
                receipts,
                receipts,
                app.sync,
                app.session,
                clock,
                saved
            )
        advanceUntilIdle()
        detail.void(" ")
        assertEquals(AppError.REASON_REQUIRED, detail.submit.value.error)
        detail.void(" Doublon ")
        advanceUntilIdle()
        assertEquals("void e Doublon", expenses.calls.last())

        comments.failure = AppError.NETWORK
        detail.comment("Merci") {}
        advanceUntilIdle()
        detail.comment("Merci") {}
        advanceUntilIdle()
        val (first, second) = comments.calls
        assertEquals(first, second)
    }

    @Test
    fun `moving a category skips the deactivated ones`() = runTest {
        val model = CategoriesViewModel(categories, phone.villas, open().villa, app.sync, app.session)
        advanceUntilIdle()
        model.move(all.last(), -1)
        advanceUntilIdle()
        assertEquals(
            listOf("pool", "power", "garden"),
            model.state.value.categories?.filter { it.isActive }?.map { it.id }
        )
        model.move(all.first(), -1)
        advanceUntilIdle()
        assertEquals("pool", model.state.value.categories?.first()?.id)
    }

    @Test
    fun `a new category goes last and needs a name`() = runTest {
        val model = CategoriesViewModel(categories, phone.villas, open().villa, app.sync, app.session)
        advanceUntilIdle()
        model.save(null, "  ", "other") {}
        assertEquals(AppError.NAME_REQUIRED, model.submit.value.error)
        model.save(null, " Sécurité ", "other") {}
        advanceUntilIdle()
        assertEquals(listOf("add Sécurité 5"), categories.calls)
    }
}
