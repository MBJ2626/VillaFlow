package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tn.villaflow.app.advance
import tn.villaflow.app.expense
import tn.villaflow.app.movement
import tn.villaflow.app.newExpense
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot

class MoneyTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val december = Period.of(YearMonth.of(2026, 12))
    private val last = ExchangeRate(BigDecimal("3.500000"), LocalDate.of(2026, 12, 15))

    private fun euros(text: String) = BigDecimal(text)

    private fun CashMovement.on(date: String) = copy(content = content.copy(date = LocalDate.parse(date)))

    @Test
    fun `euros are rounded to the cent, dinars never`() {
        val money = Money.of(BigDecimal("100.005"), BigDecimal("3.3606"))
        assertEquals(Money(BigDecimal("100.005"), euros("29.76")), money)
        assertNull(Money.of(BigDecimal("100.000"), null).euros)
    }

    @Test
    fun `a total is the sum of the lines shown`() {
        // 0.333 each: 1.00 if the dinars were converted together.
        val line = Money.of(BigDecimal("1.000"), BigDecimal("3"))
        assertEquals(Money(BigDecimal("3.000"), euros("0.99")), List(3) { line }.sum())
        assertEquals(euros("0.00"), emptyList<Money>().sum().euros)
        assertNull(listOf(line, Money(BigDecimal("1.000"), null)).sum().euros)
    }

    @Test
    fun `each expense keeps the rate of its date`() {
        val data =
            snapshot(
                expenses =
                listOf(
                    expense("a", amount = "40").copy(rate = BigDecimal("4")),
                    expense("b", amount = "40").copy(rate = BigDecimal("2"))
                )
            ).copy(rate = last).with(emptyList())
        assertEquals(euros("30.00"), data.dashboard(YearMonth.from(today)).spent.euros)
        assertEquals(euros("30.00"), data.report(december, ReportFilter(), today).spent.euros)
    }

    @Test
    fun `what the server has not converted yet uses the last known rate`() {
        val copy = snapshot(expenses = listOf(expense("old", amount = "35"))).copy(rate = last)
        val data = copy.with(listOf(queued(newExpense("op", "70", FundingSource.MANAGER_PERSONAL))))
        assertEquals(setOf(euros("10.00"), euros("20.00")), data.expenses.map { it.money.euros }.toSet())
        assertEquals(euros("20.00"), data.advances.single().money.euros)
    }

    @Test
    fun `without any rate there are only dinars`() {
        val data = snapshot(expenses = listOf(expense("a", amount = "35"))).with(emptyList())
        assertEquals(Money(BigDecimal("35.000"), null), data.expenses.total())
    }

    @Test
    fun `a past balance keeps its rate, the balance of today follows the last one`() {
        val data =
            snapshot(
                movements =
                listOf(
                    movement("in", "100").on("2026-11-20").copy(rate = BigDecimal("4")),
                    movement("out", "30", Direction.OUT).copy(rate = BigDecimal("2"))
                )
            ).copy(rate = last).with(emptyList())
        val lines = data.movements.withBalances()
        assertEquals(listOf(euros("35.00"), euros("25.00")), lines.map { it.balance?.euros })
        val now = data.report(december, ReportFilter(), today).cash
        assertEquals(euros("25.00") to euros("20.00"), now.opening.euros to now.closing.euros)
        val later = data.report(december, ReportFilter(), LocalDate.of(2027, 1, 5)).cash
        assertEquals(euros("35.00"), later.closing.euros)
    }

    @Test
    fun `what is still due follows the last rate, what was advanced does not`() {
        val data =
            snapshot(
                expenses = listOf(expense("expense-x", source = FundingSource.MANAGER_PERSONAL)),
                advances = listOf(advance("x", "70").copy(rate = BigDecimal("2")))
            ).copy(rate = last).with(emptyList())
        val report = data.report(december, ReportFilter(), today)
        assertEquals(euros("35.00") to euros("20.00"), report.advanced.euros to report.remaining.euros)
    }
}
