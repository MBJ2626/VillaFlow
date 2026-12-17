package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.expense
import tn.villaflow.app.movement
import tn.villaflow.app.snapshot

class JournalTest {
    private fun logged(
        id: String,
        operation: OperationRef,
        action: ChangeAction,
        minute: Int,
        amount: String? = null
    ) = LoggedChange(
        id,
        operation,
        Change(
            action,
            "Karim",
            Instant.parse("2026-12-16T09:00:00Z").plusSeconds(minute * 60L),
            emptyList(),
            null,
            amount?.let(::BigDecimal)
        )
    )

    private val pump = OperationRef(OperationType.EXPENSE, "pump")
    private val topUp = OperationRef(OperationType.CASHBOX_TRANSACTION, "topUp")
    private val data =
        snapshot(
            expenses = listOf(
                expense("pump", title = "Pompe à eau", amount = "150", supplier = "Société Générale")
            ),
            movements = listOf(movement("topUp", "300", note = "Virement")),
            changes =
            listOf(
                logged("1", pump, ChangeAction.CREATE, 0, amount = "120.000"),
                logged("2", topUp, ChangeAction.CREATE, 1, amount = "300.000"),
                logged("3", pump, ChangeAction.UPDATE, 2),
                logged("4", OperationRef(OperationType.EXPENSE, "unknown"), ChangeAction.CREATE, 3)
            )
        ).with(emptyList())

    private fun ids(action: ChangeAction? = null, query: String = "") = data.journal(action, query).map {
        it.id
    }

    @Test
    fun `latest first, without what cannot be shown yet`() {
        assertEquals(listOf("3", "2", "1"), ids())
    }

    @Test
    fun `a creation keeps the amount it had, a later change shows the current one`() {
        val (update, _, creation) = data.journal(null, "")
        assertEquals(BigDecimal("120.000"), creation.money.dinars)
        assertEquals(BigDecimal("150.000"), update.money.dinars)
    }

    @Test
    fun `filters by kind of change and by words, accents aside`() {
        assertEquals(listOf("2", "1"), ids(ChangeAction.CREATE))
        assertEquals(listOf("3", "1"), ids(query = "SOCIETE"))
        assertEquals(listOf("2"), ids(query = " virement "))
    }

    @Test
    fun `never finds operations by the person who typed them`() {
        assertEquals(emptyList<String>(), ids(query = "Karim"))
    }
}
