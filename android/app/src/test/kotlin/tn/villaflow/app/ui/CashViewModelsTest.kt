package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeComments
import tn.villaflow.app.Phone
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.movement
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.cash.CashFormViewModel
import tn.villaflow.app.ui.cash.CashViewModel
import tn.villaflow.app.ui.cash.MovementDetailViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class CashViewModelsTest {
    private val phone = Phone().apply { store.holds(snapshot(movements = listOf(movement("m", "185.5")))) }
    private val cash = phone.cash
    private val receipts = phone.receipts
    private val store = phone.store
    private val saved = SavedStateHandle()
    private val clock = clockAt("2026-12-16T09:00:00Z")

    private lateinit var app: Phone.App

    private fun TestScope.open() = with(phone) { open(clock) }.also { app = it }

    private fun hold(vararg movements: CashMovement) = store.holds(snapshot(movements = movements.toList()))

    private fun TestScope.form(type: MovementType? = null, movementId: String? = null): CashFormViewModel {
        if (type != null) saved[CashFormViewModel.TYPE] = type.name
        if (movementId != null) saved[CashFormViewModel.MOVEMENT_ID] = movementId
        open()
        return CashFormViewModel(cash, app.villa, app.sync, receipts, receipts, app.session, clock, saved)
            .also { advanceUntilIdle() }
    }

    @Test
    fun `the month changes the totals and the list, never the balance`() = runTest {
        val november = movement("old", "300")
        hold(
            november.copy(content = november.content.copy(date = november.content.date.minusMonths(1))),
            movement("in", "50", day = 2),
            movement("out", "160", Direction.OUT, day = 3)
        )
        val model = CashViewModel(open().villa, app.sync, app.session, clock)
        model.onShown()
        advanceUntilIdle()
        val december = model.state.value
        assertEquals(BigDecimal("190.000"), december.balance)
        assertTrue(december.isLow)
        assertEquals(listOf("out", "in"), december.lines.map { it.movement.id })
        assertEquals(BigDecimal("350.000"), december.lines.last().balance?.dinars)
        assertEquals(BigDecimal("50.000"), december.totals.moneyIn.dinars)

        model.show(YearMonth.of(2026, 11))
        val before = model.state.value
        assertEquals(BigDecimal("190.000"), before.balance)
        assertEquals(listOf("old"), before.lines.map { it.movement.id })
        assertEquals(BigDecimal("300.000"), before.totals.moneyIn.dinars)
    }

    @Test
    fun `a balance equal to the threshold is not low`() = runTest {
        hold(movement("in", "200"))
        val model = CashViewModel(open().villa, app.sync, app.session, clock)
        model.onShown()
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
    fun `a lost answer keeps the movement on the phone, to send it again with the same id`() = runTest {
        val form = form()
        form.edit { copy(amount = "100") }
        cash.loseAnswer = true
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertFalse(form.state.value.sent)
        assertEquals(listOf(form.state.value.form.operationId), store.queue.value.map { it.id })
        app.sync.synchronize()
        assertEquals(1, cash.created.size)
        assertTrue(store.queue.value.isEmpty())
    }

    @Test
    fun `an amount the server already knows otherwise is told, and only a new tap adds a movement`() =
        runTest {
            val form = form()
            form.edit { copy(amount = "120") }
            val firstId = form.state.value.form.operationId
            cash.created[firstId] = movement("first", "100")
            store.onServer = snapshot(movements = listOf(movement("m", "285.5")))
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
        store.onServer = snapshot(movements = listOf(movement("m", "20.")))
        cash.failure = AppError.INSUFFICIENT_CASH
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.INSUFFICIENT_CASH, form.submit.value.error)
        assertTrue(form.state.value.lacksCash)
    }

    @Test
    fun `an edit conflict shows the other member's version`() = runTest {
        hold(movement("m", "100", note = "Avant"))
        val form = form(movementId = "m")
        form.edit { copy(note = "Moi") }
        store.onServer = snapshot(movements = listOf(movement("m", "100", note = "Autre", version = 2)))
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
        hold(movement("m", "100", voided = true))
        assertEquals(AppError.ALREADY_VOIDED, form(movementId = "m").state.value.loadError)
    }

    @Test
    fun `cancelling a top-up already spent is refused and said`() = runTest {
        hold(movement("m", "100"))
        saved[CashFormViewModel.MOVEMENT_ID] = "m"
        val detail = MovementDetailViewModel(
            cash,
            open().villa,
            FakeComments(),
            receipts,
            receipts,
            app.sync,
            app.session,
            clock,
            saved
        )
        advanceUntilIdle()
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
