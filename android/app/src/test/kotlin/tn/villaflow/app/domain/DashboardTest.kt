package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.expense
import tn.villaflow.app.movement
import tn.villaflow.app.snapshot

class DashboardTest {
    private val today = LocalDate.of(2026, 12, 16)

    private fun VillaSnapshot.dashboard() = with(emptyList()).dashboard(YearMonth.from(today))

    private fun Expense.inMonth(month: Int) =
        copy(content = content.copy(date = content.date.withMonth(month)))

    private fun Expense.enteredAt(time: String) = copy(createdAt = Instant.parse(time))

    @Test
    fun `the month counts every source and leaves out cancelled expenses`() {
        val board =
            snapshot(
                expenses =
                listOf(
                    expense("a", amount = "100.500"),
                    expense("b", amount = "50", source = FundingSource.OWNER_DIRECT),
                    expense("c", amount = "999", voided = true),
                    expense("d", amount = "70").inMonth(11)
                )
            ).dashboard()
        assertEquals(BigDecimal("150.500"), board.spent.dinars)
        assertEquals(2, board.count)
        assertEquals(BigDecimal("70.000"), board.previous.dinars)
    }

    @Test
    fun `January is compared with December of the year before`() {
        val data = snapshot(expenses = listOf(expense("a", amount = "40"))).with(emptyList())
        assertEquals(BigDecimal("40.000"), data.dashboard(YearMonth.of(2027, 1)).previous.dinars)
    }

    @Test
    fun `sources keep their order and drop the unused ones`() {
        val board =
            snapshot(
                expenses =
                listOf(
                    expense("a", amount = "25", source = FundingSource.OWNER_DIRECT),
                    expense("b", amount = "75")
                )
            ).dashboard()
        assertEquals(
            listOf(FundingSource.CASHBOX to 75, FundingSource.OWNER_DIRECT to 25),
            board.sources.map { it.source to it.percent }
        )
    }

    @Test
    fun `the four largest categories are named, the rest is grouped last`() {
        val expenses = (1..6).map { expense("$it", amount = "${it * 10}", categoryId = "c$it") }
        val categories = (1..6).map { Category("c$it", "Catégorie $it", null, it, true) }
        val board = snapshot(expenses = expenses, categories = categories).dashboard()
        assertEquals(listOf("c6", "c5", "c4", "c3", null), board.categories.map { it.category?.id })
        assertEquals(BigDecimal("30.000"), board.categories.last().amount.dinars)
        assertEquals(100, board.categories.sumOf { it.percent })
    }

    @Test
    fun `a fifth category is shown rather than grouped alone`() {
        val expenses = (1..5).map { expense("$it", amount = "10", categoryId = "c$it") }
        val categories = (1..5).map { Category("c$it", "Catégorie $it", null, it, true) }
        val board = snapshot(expenses = expenses, categories = categories).dashboard()
        assertTrue(board.categories.none { it.category == null })
    }

    @Test
    fun `percentages always add up to a hundred`() {
        val thirds = List(3) { BigDecimal("33.333") }
        assertEquals(listOf(34, 33, 33), percentages(thirds))
        assertEquals(listOf(100, 0), percentages(listOf(BigDecimal("1000"), BigDecimal("0.001"))))
        assertEquals(emptyList<Int>(), percentages(emptyList()))
    }

    @Test
    fun `the latest operations follow the time they were entered, without generated movements`() {
        val generated =
            movement("generated", "50", Direction.OUT, minute = 59)
                .copy(origin = OperationRef(OperationType.EXPENSE, "late"))
        val board =
            snapshot(
                expenses =
                listOf(
                    expense("late", day = 1).enteredAt("2026-12-16T08:00:00Z"),
                    expense("early", day = 15).enteredAt("2026-12-01T08:00:00Z")
                ),
                movements = listOf(movement("topUp", "10"), generated)
            ).dashboard()
        assertEquals(listOf("late", "topUp", "early"), board.latest.map { it.id })
    }

    @Test
    fun `an empty villa has an empty board`() {
        val board = snapshot().dashboard()
        assertEquals(ZERO_AMOUNT, board.spent.dinars)
        assertTrue(board.categories.isEmpty() && board.sources.isEmpty() && board.latest.isEmpty())
        assertNull(board.creditor)
    }
}
