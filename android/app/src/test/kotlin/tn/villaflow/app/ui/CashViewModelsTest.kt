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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeCash
import tn.villaflow.app.FakeExpenses
import tn.villaflow.app.FakeOperations
import tn.villaflow.app.FakeReceipts
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.movement
import tn.villaflow.app.ui.cash.CashFormViewModel
import tn.villaflow.app.ui.cash.CashViewModel
import tn.villaflow.app.ui.cash.MovementDetailViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class CashViewModelsTest {
    private val cash = FakeCash()
    private val expenses = FakeExpenses().apply { balance = BigDecimal("185.500") }
    private val receipts = FakeReceipts()
    private val saved = SavedStateHandle()
    private val clock = Clock.fixed(Instant.parse("2026-12-16T09:00:00Z"), ZoneId.of("Africa/Tunis"))

    private fun TestScope.session() = SessionStore(
        FakeAuth(true),
        FakeVillas(),
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
    )

    private fun TestScope.form(type: MovementType? = null, movementId: String? = null): CashFormViewModel {
        if (type != null) saved[CashFormViewModel.TYPE] = type.name
        if (movementId != null) saved[CashFormViewModel.MOVEMENT_ID] = movementId
        return CashFormViewModel(cash, expenses, receipts, receipts, session(), clock, saved)
            .also { advanceUntilIdle() }
    }

    @Test
    fun `the month changes the totals and the list, never the balance`() = runTest {
        val november = movement("old", "300")
        cash.stored =
            listOf(
                november.copy(content = november.content.copy(date = november.content.date.minusMonths(1))),
                movement("in", "50", day = 2),
                movement("out", "160", Direction.OUT, day = 3)
            )
        val model = CashViewModel(cash, session(), clock)
        model.load()
        advanceUntilIdle()
        val december = model.state.value
        assertEquals(BigDecimal("190.000"), december.balance)
        assertTrue(december.isLow)
        assertEquals(listOf("out", "in"), december.lines.map { it.movement.id })
        assertEquals(BigDecimal("350.000"), december.lines.last().balance)
        assertEquals(BigDecimal("50.000"), december.totals.moneyIn)

        model.show(YearMonth.of(2026, 11))
        val before = model.state.value
        assertEquals(BigDecimal("190.000"), before.balance)
        assertEquals(listOf("old"), before.lines.map { it.movement.id })
        assertEquals(BigDecimal("300.000"), before.totals.moneyIn)
        assertEquals(listOf("movements"), cash.calls)
    }

    @Test
    fun `a balance equal to the threshold is not low`() = runTest {
        cash.stored = listOf(movement("in", "200"))
        val model = CashViewModel(cash, session(), clock)
        model.load()
        advanceUntilIdle()
        assertFalse(model.state.value.isLow)
    }

    @Test
    fun `an adjustment without a reason is marked, then saved with its receipts`() = runTest {
        val form = form(MovementType.ADJUSTMENT)
        form.edit { copy(amount = "3,5") }
        form.drafts.add(listOf("a"))
        advanceUntilIdle()
        assertEquals(BigDecimal("182.000"), form.state.value.balanceAfter)
        form.submit()
        assertEquals(mapOf(OperationField.NOTE to AppError.REASON_REQUIRED), form.state.value.fieldErrors)
        assertTrue(cash.calls.isEmpty())
        form.edit { copy(note = "Comptage") }
        assertTrue(form.state.value.fieldErrors.isEmpty())
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertEquals(listOf("create ADJUSTMENT OUT 3.500 Comptage"), cash.calls)
        assertEquals(listOf("CASHBOX_TRANSACTION new1 a"), receipts.queued)
    }

    @Test
    fun `a lost answer never adds the movement twice`() = runTest {
        val form = form()
        form.edit { copy(amount = "100") }
        cash.loseAnswer = true
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, form.submit.value.error)
        form.edit { copy(note = "Espèces") }
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertEquals(1, cash.created.size)
        assertEquals("update new1 v1 2026-12-16 Espèces", cash.calls.last())
    }

    @Test
    fun `an amount changed after a lost answer is told, and only a new tap adds another movement`() =
        runTest {
            val form = form()
            form.edit { copy(amount = "100") }
            val firstId = form.state.value.form.operationId
            cash.loseAnswer = true
            form.submit()
            advanceUntilIdle()
            form.edit { copy(amount = "120") }
            expenses.balance = BigDecimal("285.500")
            form.submit()
            advanceUntilIdle()
            assertEquals(AppError.SAVED_DIFFERENTLY, form.submit.value.error)
            assertEquals(1, cash.created.size)
            assertEquals(BigDecimal("285.500"), form.state.value.balance)
            assertNotEquals(firstId, form.state.value.form.operationId)
            form.submit()
            advanceUntilIdle()
            assertEquals(2, cash.created.size)
        }

    @Test
    fun `a refused outflow reads the balance again`() = runTest {
        val form = form(MovementType.ADJUSTMENT)
        form.edit { copy(amount = "100", note = "Comptage") }
        assertFalse(form.state.value.lacksCash)
        expenses.balance = BigDecimal("20.000")
        cash.failure = AppError.INSUFFICIENT_CASH
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.INSUFFICIENT_CASH, form.submit.value.error)
        assertTrue(form.state.value.lacksCash)
    }

    @Test
    fun `an edit conflict shows the other member's version`() = runTest {
        cash.stored = listOf(movement("m", "100", note = "Avant"))
        val form = form(movementId = "m")
        form.edit { copy(note = "Moi") }
        cash.stored = listOf(movement("m", "100", note = "Autre", version = 2))
        cash.failure = AppError.VERSION_CONFLICT
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.VERSION_CONFLICT, form.submit.value.error)
        assertEquals("Autre", form.state.value.form.note)
        form.edit { copy(note = "Moi aussi") }
        form.submit()
        advanceUntilIdle()
        assertEquals("update m v2 2026-12-10 Moi aussi", cash.calls.last())
    }

    @Test
    fun `a cancelled movement cannot be edited`() = runTest {
        cash.stored = listOf(movement("m", "100", voided = true))
        assertEquals(AppError.ALREADY_VOIDED, form(movementId = "m").state.value.loadError)
    }

    @Test
    fun `cancelling a top-up already spent is refused and said`() = runTest {
        cash.stored = listOf(movement("m", "100"))
        saved[CashFormViewModel.MOVEMENT_ID] = "m"
        val detail = MovementDetailViewModel(cash, FakeOperations(), receipts, receipts, session(), saved)
        cash.failure = AppError.INSUFFICIENT_CASH
        detail.void("Doublon")
        advanceUntilIdle()
        assertEquals(AppError.INSUFFICIENT_CASH, detail.submit.value.error)
        detail.void("Doublon")
        advanceUntilIdle()
        assertEquals("void m Doublon", cash.calls.last())
        assertTrue(detail.submit.value.done)
    }
}
