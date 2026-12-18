package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.manager
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot

class StockHistoryTest {
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private val paper = StockItem(
        "paper",
        StockItemContent("Papier toilette", "c", StockUnit.ROLL, qty("4"), null, null, null, null),
        false,
        1,
        Instant.parse("2026-12-16T08:00:00Z")
    )
    private val start = StockMovement(
        "m1", "paper", StockMovementKind.IN, StockReason.INITIAL, Direction.IN,
        qty(
            "10"
        ),
        qty("0"), qty("10"),
        LocalDate.of(2026, 12, 16), null, "Karim", Instant.parse("2026-12-16T08:00:00Z")
    )
    private val exit = start.copy(
        id = "m2",
        kind = StockMovementKind.OUT,
        reason = StockReason.CONSUMPTION,
        direction = Direction.OUT,
        quantity = qty("4"),
        before = qty("10"),
        after = qty("6"),
        createdAt = Instant.parse("2026-12-16T10:00:00Z")
    )
    private val base = snapshot().copy(
        stock = StockData(items = listOf(paper), movements = listOf(start, exit)),
        stockChanges = listOf(
            StockChange(
                "l1",
                "paper",
                null,
                StockChangeAction.CREATE,
                "Karim",
                Instant.parse("2026-12-16T08:00:00Z")
            ),
            StockChange(
                "l2",
                null,
                "m2",
                StockChangeAction.CREATE,
                "Karim",
                Instant.parse("2026-12-16T10:00:00Z")
            ),
            StockChange(
                "l3",
                "paper",
                null,
                StockChangeAction.ARCHIVE,
                "Sami",
                Instant.parse("2026-12-16T11:00:00Z")
            )
        )
    )

    @Test
    fun `a movement typed offline already counts, until the server's copy replaces it`() {
        val form = StockMovementForm(
            operationId = "op",
            itemId = "paper",
            itemName = "Papier toilette",
            unit = StockUnit.ROLL,
            kind = StockMovementKind.ADJUSTMENT,
            quantity = "2",
            date = "2026-12-16",
            comment = "Inventaire"
        )
        val data = base.with(listOf(queued(NewOperation.OfStockMovement(form), user = manager)))
        assertEquals(qty("2"), data.stock.quantity("paper"))
        val local = data.stock.movements.last()
        assertEquals(LocalState.WAITING, local.local)
        assertEquals(Direction.OUT to qty("4"), local.direction to local.quantity)

        val arrived = base.copy(
            stock = base.stock.copy(
                movements =
                base.stock.movements + local.copy(id = "m3", local = null, operationId = "op")
            )
        ).with(listOf(queued(NewOperation.OfStockMovement(form), state = QueueState.SYNCED, user = manager)))
        assertEquals(qty("2"), arrived.stock.quantity("paper"))
    }

    @Test
    fun `the history tells money and stock together, latest first, and filters them alike`() {
        val data = base.with(emptyList())
        val all = data.history(null, "")
        assertEquals(listOf("l3", "l2", "l1"), all.map { it.id })
        assertEquals(listOf("l3"), data.history(ChangeAction.VOID, "").map { it.id })
        assertEquals(listOf("l2", "l1"), data.history(ChangeAction.CREATE, "papier").map { it.id })
        assertEquals(emptyList<String>(), data.history(null, "chlore").map { it.id })
    }
}
