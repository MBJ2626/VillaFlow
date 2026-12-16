package tn.villaflow.app.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.advance
import tn.villaflow.app.expense
import tn.villaflow.app.manager
import tn.villaflow.app.movement
import tn.villaflow.app.newExpense
import tn.villaflow.app.newMovement
import tn.villaflow.app.newReimbursement
import tn.villaflow.app.owner
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot

class VillaDataTest {
    private val copy =
        snapshot(
            members = listOf(owner, manager),
            movements = listOf(movement("opening", "200", day = 1)),
            advances = listOf(advance("gate", "310", reimbursed = "120"))
        )

    @Test
    fun `a waiting cash expense already left the cashbox`() {
        val data = copy.with(listOf(queued(newExpense("op", "45,500"), user = manager)))
        assertEquals(BigDecimal("154.500"), data.cashBalance)
        val expense = data.expenses.single()
        assertEquals("op", expense.id)
        assertEquals("Karim", expense.authorName)
        assertEquals(LocalState.WAITING, expense.local)
        assertEquals(OperationRef(OperationType.EXPENSE, "op"), data.movements.last().origin)
        assertTrue(data.advances.none { it.local != null })
    }

    @Test
    fun `a waiting personal expense is owed to the manager, whoever typed it`() {
        val operation = newExpense("op", "60", FundingSource.MANAGER_PERSONAL)
        val data = copy.with(listOf(queued(operation, user = owner)))
        assertEquals(BigDecimal("200.000"), data.cashBalance)
        val advance = data.advances.last()
        assertEquals("Karim", advance.managerName)
        assertEquals(BigDecimal("60.000"), advance.remaining)
        assertEquals(LocalState.WAITING, advance.local)
    }

    @Test
    fun `an expense paid by the owner moves neither the cashbox nor the advances`() {
        val data = copy.with(listOf(queued(newExpense("op", "60", FundingSource.OWNER_DIRECT))))
        assertEquals(BigDecimal("200.000"), data.cashBalance)
        assertEquals(1, data.advances.size)
        assertEquals(1, data.expenses.size)
    }

    @Test
    fun `a waiting reimbursement lowers what is due and is never an expense`() {
        val operation = newReimbursement("op", "90", mapOf("gate" to "90"))
        val data = copy.with(listOf(queued(operation)))
        assertEquals(BigDecimal("110.000"), data.cashBalance)
        assertEquals(BigDecimal("100.000"), data.advances.single().remaining)
        assertEquals("gate", data.reimbursements.single().parts.single().title)
        assertTrue(data.expenses.isEmpty())
    }

    @Test
    fun `an operation the server already holds is never shown twice`() {
        val read =
            copy.copy(
                expenses = listOf(expense("server", amount = "50").copy(operationId = "op")),
                movements = copy.movements + movement("out", "50", Direction.OUT)
            )
        QueueState.entries.forEach { state ->
            val data = read.with(listOf(queued(newExpense("op", "50"), state = state)))
            assertEquals(listOf("server"), data.expenses.map { it.id })
            assertEquals(BigDecimal("150.000"), data.cashBalance)
            assertTrue(data.queue.isEmpty())
        }
    }

    @Test
    fun `a refused operation waits to be corrected and counts nowhere`() {
        val refused = queued(newExpense("op", "500"), state = QueueState.REFUSED)
        val data = copy.with(listOf(refused))
        assertTrue(data.expenses.isEmpty())
        assertEquals(BigDecimal("200.000"), data.cashBalance)
        assertEquals(listOf(refused), data.refused)
        assertTrue(data.waiting.isEmpty())
    }

    @Test
    fun `an operation just accepted shows without waiting for the next reading`() {
        val sent = queued(newMovement("op", "100"), state = QueueState.SYNCED)
        val data = copy.with(listOf(sent))
        assertEquals(BigDecimal("300.000"), data.cashBalance)
        assertEquals(LocalState.SENT, data.movements.last().local)
        assertTrue(data.waiting.isEmpty())
    }

    @Test
    fun `an operation keeps its screen when its definitive id arrives`() {
        val before = copy.with(listOf(queued(newExpense("op", "50"))))
        assertEquals("op", before.expense("op")?.id)
        val after = copy.copy(expenses = listOf(expense("server").copy(operationId = "op"))).with(emptyList())
        assertEquals("server", after.expense("op")?.id)
        assertEquals("server", after.expense("server")?.id)
        assertNull(after.expense("other"))
    }

    @Test
    fun `the opening balance is known from the movements, cancelled ones aside`() {
        val opening = movement("o", "10", type = MovementType.OPENING_BALANCE)
        assertFalse(copy.with(emptyList()).overview.hasOpeningBalance)
        assertTrue(copy.copy(movements = listOf(opening)).with(emptyList()).overview.hasOpeningBalance)
        assertFalse(
            copy.copy(movements = listOf(opening.copy(voidReason = "x")))
                .with(emptyList()).overview.hasOpeningBalance
        )
    }

    @Test
    fun `expenses are listed latest first, waiting ones in their place`() {
        val read = copy.copy(expenses = listOf(expense("old", day = 2), expense("new", day = 20)))
        val data = read.with(listOf(queued(newExpense("op", "5", day = 10))))
        assertEquals(listOf("new", "op", "old"), data.expenses.map { it.id })
    }
}
