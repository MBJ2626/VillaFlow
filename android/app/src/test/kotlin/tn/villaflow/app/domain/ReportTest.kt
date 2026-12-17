package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.advance
import tn.villaflow.app.expense
import tn.villaflow.app.movement
import tn.villaflow.app.owner
import tn.villaflow.app.reimbursement
import tn.villaflow.app.snapshot

class ReportTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val december = Period.of(YearMonth.of(2026, 12))

    private fun Expense.on(date: String) = copy(content = content.copy(date = LocalDate.parse(date)))

    private fun CashMovement.on(date: String) = copy(content = content.copy(date = LocalDate.parse(date)))

    private fun CashMovement.from(expenseId: String) =
        copy(origin = OperationRef(OperationType.EXPENSE, expenseId))

    private fun dinars(amount: String) = BigDecimal(amount).setScale(3)

    @Test
    fun `a period is compared with as many months, or as many days`() {
        assertEquals(Period.of(YearMonth.of(2026, 11)), december.previous)
        assertEquals(
            Period.of(YearMonth.of(2026, 7), YearMonth.of(2026, 9)),
            Period.of(YearMonth.of(2026, 10), YearMonth.of(2026, 12)).previous
        )
        assertEquals(
            Period(LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 30)),
            Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5)).previous
        )
        assertEquals(YearMonth.of(2026, 12), december.month)
        assertNull(Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5)).month)
    }

    @Test
    fun `totals leave out cancelled expenses, even when they are shown`() {
        val data =
            snapshot(
                expenses =
                listOf(
                    expense("a", amount = "100"),
                    expense("b", amount = "12", source = FundingSource.OWNER_DIRECT),
                    expense("c", amount = "999", voided = true),
                    expense("d", amount = "100").on("2026-11-30")
                )
            ).with(emptyList())
        val report = data.report(december, ReportFilter(), today)
        assertEquals(listOf("b", "a"), report.operations.map { it.id })
        assertEquals(dinars("112"), report.spent.dinars)
        assertEquals(12, report.change)
        assertEquals(
            listOf(FundingSource.CASHBOX to dinars("100"), FundingSource.OWNER_DIRECT to dinars("12")),
            report.sources.map { it.source to it.amount.dinars }
        )
        val withVoided = data.report(december, ReportFilter(includeVoided = true), today)
        assertEquals(setOf("a", "b", "c"), withVoided.operations.map { it.id }.toSet())
        assertEquals(dinars("112"), withVoided.spent.dinars)
        assertEquals(2, withVoided.expenses.count { it.voiding == null })
    }

    @Test
    fun `the trend shows five months, or the whole period up to today`() {
        val data =
            snapshot(
                expenses = listOf(expense("a", amount = "5"), expense("b", amount = "7").on("2026-08-02"))
            ).with(emptyList())
        val month = data.report(december, ReportFilter(), today).trend
        assertEquals((8..12).map { YearMonth.of(2026, it) }, month.map { it.month })
        assertEquals(listOf("7", "0", "0", "0", "5").map(::dinars), month.map { it.amount.dinars })
        val year = Period.of(YearMonth.of(2026, 1), YearMonth.of(2026, 12))
        assertEquals(
            YearMonth.of(2026, 10),
            data.report(year, ReportFilter(), LocalDate.of(2026, 10, 3)).trend.last().month
        )
        assertEquals(12, data.report(year, ReportFilter(), today).trend.size)
    }

    @Test
    fun `nothing spent before gives no percentage`() {
        val data = snapshot(expenses = listOf(expense("a"))).with(emptyList())
        assertNull(data.report(december, ReportFilter(), today).change)
    }

    @Test
    fun `filters keep the running balance of the whole cashbox`() {
        val data =
            snapshot(
                expenses = listOf(
                    expense("a", amount = "30", categoryId = "pool"),
                    expense("b", amount = "20")
                ),
                movements =
                listOf(
                    movement("top", "100").on("2026-11-20"),
                    movement("out-a", "30", Direction.OUT, day = 10, type = MovementType.EXPENSE).from("a"),
                    movement("out-b", "20", Direction.OUT, day = 11, type = MovementType.EXPENSE).from("b"),
                    movement("wrong", "500", day = 12, voided = true)
                )
            ).with(emptyList())
        val all = data.report(december, ReportFilter(), today).cash
        assertEquals(listOf("out-b", "out-a"), all.lines.map { it.movement.id })
        assertEquals(dinars("100") to dinars("50"), all.opening.dinars to all.closing.dinars)
        assertEquals(dinars("50"), all.totals.moneyOut.dinars)
        val pool = data.report(december, ReportFilter(categoryId = "pool"), today)
        assertEquals(
            listOf("out-a" to dinars("70")),
            pool.cash.lines.map {
                it.movement.id to
                    it.balance?.dinars
            }
        )
        assertEquals(dinars("30"), pool.spent.dinars)
        assertEquals(
            listOf("wrong", "out-b", "out-a"),
            data.report(december, ReportFilter(includeVoided = true), today).cash.lines.map { it.movement.id }
        )
    }

    @Test
    fun `type, source and author choose the operations`() {
        val paid =
            ReimbursementContent(
                dinars("40"),
                FundingSource.OWNER_DIRECT,
                LocalDate.of(2026, 12, 14),
                null,
                null
            )
        val data =
            snapshot(
                expenses =
                listOf(
                    expense("a", source = FundingSource.OWNER_DIRECT, author = owner),
                    expense("expense-x", amount = "60", source = FundingSource.MANAGER_PERSONAL)
                ),
                movements = listOf(movement("top", "100")),
                advances = listOf(advance("x", "60", reimbursed = "40")),
                reimbursements = listOf(reimbursement("r", paid, mapOf("x" to dinars("40"))))
            ).with(emptyList())

        fun ids(filter: ReportFilter) = data.report(december, filter, today).operations.map { it.id }.toSet()
        assertEquals(setOf("a", "expense-x", "top", "r"), ids(ReportFilter()))
        assertEquals(setOf("r"), ids(ReportFilter(type = OperationType.REIMBURSEMENT)))
        assertEquals(setOf("a", "r"), ids(ReportFilter(source = FundingSource.OWNER_DIRECT)))
        assertEquals(setOf("a", "r"), ids(ReportFilter(authorId = "owner")))
        assertEquals(listOf("manager" to "Karim", "owner" to "Sami"), data.authors())

        val report = data.report(december, ReportFilter(), today)
        assertEquals(listOf("x"), report.advances.map { it.id })
        assertEquals(dinars("40") to dinars("20"), report.reimbursed.dinars to report.remaining.dinars)
        assertEquals(dinars("110"), report.spent.dinars, "a reimbursement is never an expense")
        assertTrue(data.report(Period.of(YearMonth.of(2025, 1)), ReportFilter(), today).isEmpty)
    }
}
