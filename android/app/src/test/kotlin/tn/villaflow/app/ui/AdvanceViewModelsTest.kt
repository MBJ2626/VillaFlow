package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.Phone
import tn.villaflow.app.advance
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.ReimbursementContent
import tn.villaflow.app.movement
import tn.villaflow.app.newExpense
import tn.villaflow.app.queued
import tn.villaflow.app.reimbursement
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.advances.AdvancesViewModel
import tn.villaflow.app.ui.advances.ReimbursementFormViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class AdvanceViewModelsTest {
    private val pump = advance("pump", "450", day = 12)
    private val gate = advance("gate", "310", reimbursed = "120", day = 5)
    private val settled = advance("paid", "80", reimbursed = "80", day = 1)
    private val phone =
        Phone().apply {
            store.holds(
                snapshot(movements = listOf(movement("m", "1000")), advances = listOf(pump, gate, settled))
            )
        }
    private val advances = phone.advances
    private val store = phone.store
    private val saved = SavedStateHandle()
    private val clock = clockAt("2026-12-16T09:00:00Z")

    private lateinit var app: Phone.App

    private fun TestScope.open() = with(phone) { open(clock) }.also { app = it }

    private fun TestScope.form(id: String? = null): ReimbursementFormViewModel {
        if (id != null) saved[ReimbursementFormViewModel.REIMBURSEMENT_ID] = id
        val app = open()
        val receipts = phone.receipts
        return ReimbursementFormViewModel(advances, app.sync, receipts, receipts, app.session, clock, saved)
            .also { advanceUntilIdle() }
    }

    @Test
    fun `advances are split by what is still due`() = runTest {
        val model = AdvancesViewModel(open().villa, app.sync, clock)
        advanceUntilIdle()
        val state = model.state.value
        assertEquals(listOf("gate", "pump"), state.open.map { it.id })
        assertEquals(listOf("paid"), state.settled.map { it.id })
        assertEquals(BigDecimal("640.000"), state.totals.remaining)
        assertEquals("Karim", state.creditor)
    }

    @Test
    fun `the form proposes to pay everything from the cashbox, oldest first`() = runTest {
        val form = form()
        val state = form.state.value
        assertEquals("640,000", state.form.amount)
        assertEquals(FundingSource.CASHBOX, state.form.source)
        assertFalse(state.touched)
        form.submit()
        advanceUntilIdle()
        assertTrue(form.submit.value.done)
        assertEquals(listOf("create CASHBOX 640.000 {gate=190.000, pump=450.000}"), advances.calls)
    }

    @Test
    fun `the owner pays when the cashbox cannot`() = runTest {
        store.holds(store.onServer.copy(movements = listOf(movement("m", "185.5"))))
        val form = form()
        assertEquals(FundingSource.OWNER_DIRECT, form.state.value.form.source)
        assertTrue(form.state.value.lacksCash)
        form.changeAmount("185,5")
        assertFalse(form.state.value.lacksCash)
        assertEquals(setOf("gate"), form.state.value.form.parts.keys)
    }

    @Test
    fun `parts that do not add up are marked until corrected`() = runTest {
        val form = form()
        form.edit { withPart("gate", "100") }
        form.submit()
        assertEquals(AppError.ALLOCATIONS_MISMATCH, form.state.value.errors.total)
        assertTrue(advances.calls.isEmpty())
        form.changeAmount("550")
        assertTrue(form.state.value.errors.isEmpty)
    }

    @Test
    fun `an advance reimbursed meanwhile by the other member is dropped, with the new dues`() = runTest {
        val form = form()
        store.onServer = store.onServer.copy(advances = listOf(pump, gate.copy(reimbursed = gate.amount)))
        advances.failure = AppError.ALLOCATION_EXCEEDS_REMAINING
        form.submit()
        advanceUntilIdle()
        val state = form.state.value
        assertEquals(AppError.ADVANCE_INVALID, form.submit.value.error)
        assertEquals(BigDecimal("450.000"), state.dues?.remaining)
        assertEquals(setOf("pump"), state.form.parts.keys)
        assertEquals("640,000", state.form.amount, "what was typed stays")
        form.submit()
        assertEquals(AppError.AMOUNT_EXCEEDS_DUE, form.state.value.errors.amount)
    }

    @Test
    fun `another sharing than the one already saved is told, not added`() = runTest {
        val form = form()
        form.changeAmount("100")
        val first = form.state.value.form
        val parts = mapOf("pump" to BigDecimal("100.000"))
        advances.created[first.operationId] = reimbursement("r", first.content(), parts)
        form.submit()
        advanceUntilIdle()
        assertEquals(AppError.SAVED_DIFFERENTLY, form.submit.value.error)
        assertEquals(1, advances.created.size)
        assertNotEquals(first.operationId, form.state.value.form.operationId)
    }

    @Test
    fun `editing sends the date, method and note only`() = runTest {
        val content =
            ReimbursementContent(
                BigDecimal("100.000"),
                FundingSource.CASHBOX,
                LocalDate.of(2026, 12, 14),
                null,
                null
            )
        store.holds(
            snapshot(
                reimbursements =
                listOf(reimbursement("r", content, mapOf("gate" to BigDecimal("100.000"))))
            )
        )
        val form = form("r")
        assertNull(form.state.value.dues)
        form.edit { copy(paymentMethod = PaymentMethod.CASH, note = "Remis en main propre") }
        form.submit()
        advanceUntilIdle()
        assertEquals("update r v1 2026-12-14 CASH Remis en main propre", advances.calls.last())
        assertTrue(form.submit.value.done)
    }

    @Test
    fun `what was typed survives Android closing the app`() = runTest {
        form().changeAmount("200")
        val state = form().state.value
        assertEquals("200", state.form.amount)
        assertEquals(setOf("gate", "pump"), state.form.parts.keys)
    }

    @Test
    fun `an advance the server does not know yet is not proposed`() = runTest {
        val waiting = newExpense("new", "30", source = FundingSource.MANAGER_PERSONAL)
        store.queue.value = listOf(queued(waiting))
        assertEquals(setOf("gate", "pump"), form().state.value.form.parts.keys)
    }
}
