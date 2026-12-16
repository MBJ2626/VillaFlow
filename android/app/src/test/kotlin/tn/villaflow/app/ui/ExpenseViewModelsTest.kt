package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeCategories
import tn.villaflow.app.FakeExpenses
import tn.villaflow.app.FakeOperations
import tn.villaflow.app.FakeReceipts
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.RecentExpense
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.expense
import tn.villaflow.app.manager
import tn.villaflow.app.owner
import tn.villaflow.app.ui.categories.CategoriesViewModel
import tn.villaflow.app.ui.expenses.ExpenseDetailViewModel
import tn.villaflow.app.ui.expenses.ExpenseFormViewModel
import tn.villaflow.app.ui.expenses.ExpenseListViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class ExpenseViewModelsTest {
    private val villas = FakeVillas().apply { overview = VillaOverview(listOf(owner, manager), null, true) }
    private val expenses =
        FakeExpenses().apply {
            recent =
                listOf(
                    RecentExpense("Jardinier", "Ali", "garden", manager.userId),
                    RecentExpense("Chlore", null, "pool", owner.userId),
                    RecentExpense("Jardinier", "Ali", "garden", owner.userId)
                )
        }
    private val categories =
        FakeCategories(
            listOf(
                Category("pool", "Piscine", null, 1, true),
                Category("garden", "Jardin", null, 2, true),
                Category("old", "Ancienne", null, 3, false),
                Category("power", "Électricité", null, 4, true)
            )
        )
    private val operations = FakeOperations()
    private val receipts = FakeReceipts()
    private val saved = SavedStateHandle()
    private val clock = Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneId.of("Africa/Tunis"))

    private fun TestScope.session() = SessionStore(
        FakeAuth(true),
        villas,
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
    )

    private fun TestScope.form(expenseId: String? = null): ExpenseFormViewModel {
        if (expenseId != null) saved[ExpenseFormViewModel.EXPENSE_ID] = expenseId
        return ExpenseFormViewModel(
            expenses,
            categories,
            villas,
            receipts,
            receipts,
            session(),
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
        assertTrue(receipts.queued.isEmpty())
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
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
        expenses.balance = BigDecimal("20.000")
        expenses.failure = AppError.INSUFFICIENT_CASH
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.INSUFFICIENT_CASH, form.submit.value.error)
        assertTrue(form.state.value.lacksCash)
    }

    @Test
    fun `editing keeps a deactivated category and what the expense already took from the cashbox`() =
        runTest {
            expenses.stored = listOf(expense("e", amount = "100", categoryId = "old"))
            expenses.balance = BigDecimal("10.000")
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
        expenses.stored = listOf(expense("e", amount = "100"))
        val form = form("e")
        form.edit { copy(amount = "110") }
        expenses.stored = listOf(expense("e", amount = "130", version = 2))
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
    fun `changing the month drops the old list, filters do not call the server`() = runTest {
        expenses.stored = listOf(expense("1", title = "Jardinier"), expense("2", title = "Peinture"))
        val list = ExpenseListViewModel(expenses, categories, session(), clock)
        list.load()
        advanceUntilIdle()
        list.filter { copy(query = "jard") }
        assertEquals(listOf("1"), list.state.value.visible.map { it.id })
        list.show(null)
        assertNull(list.state.value.expenses)
        advanceUntilIdle()
        assertEquals(listOf("expenses ${YearMonth.of(2027, 1)}", "expenses null"), expenses.calls)
    }

    @Test
    fun `cancelling needs a reason, and a comment is never posted twice`() = runTest {
        expenses.stored = listOf(expense("e"))
        saved[ExpenseFormViewModel.EXPENSE_ID] = "e"
        val detail =
            ExpenseDetailViewModel(expenses, categories, operations, receipts, receipts, session(), saved)
        detail.void(" ")
        assertEquals(AppError.REASON_REQUIRED, detail.submit.value.error)
        detail.void(" Doublon ")
        advanceUntilIdle()
        assertEquals("void e Doublon", expenses.calls.last())

        operations.failure = AppError.NETWORK
        detail.comment("Merci") {}
        advanceUntilIdle()
        detail.comment("Merci") {}
        advanceUntilIdle()
        val (first, second) = operations.calls
        assertEquals(first, second)
    }

    @Test
    fun `moving a category skips the deactivated ones`() = runTest {
        val model = CategoriesViewModel(categories, villas, session())
        advanceUntilIdle()
        model.move(categories.all.last(), -1)
        advanceUntilIdle()
        assertEquals(
            listOf("pool", "power", "garden"),
            model.state.value.categories?.filter { it.isActive }?.map { it.id }
        )
        model.move(categories.all.first(), -1)
        advanceUntilIdle()
        assertEquals("pool", model.state.value.categories?.first()?.id)
    }

    @Test
    fun `a new category goes last and needs a name`() = runTest {
        val model = CategoriesViewModel(categories, villas, session())
        advanceUntilIdle()
        model.save(null, "  ", "other") {}
        assertEquals(AppError.NAME_REQUIRED, model.submit.value.error)
        model.save(null, " Sécurité ", "other") {}
        advanceUntilIdle()
        assertEquals(listOf("add Sécurité 5"), categories.calls)
    }
}
