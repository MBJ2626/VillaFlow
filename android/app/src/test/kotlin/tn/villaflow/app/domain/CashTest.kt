package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tn.villaflow.app.movement

class CashTest {
    private fun List<CashLine>.shown() = map { it.movement.id to it.balance?.dinars?.toPlainString() }

    @Test
    fun `each line shows what the cashbox held after it, latest first`() {
        val cash =
            listOf(
                movement("expense", "85.250", Direction.OUT, day = 16),
                movement("opening", "1000", day = 1),
                movement("income", "0.001", day = 12)
            )
        assertEquals(
            listOf("expense" to "914.751", "income" to "1000.001", "opening" to "1000.000"),
            cash.withBalances().shown()
        )
    }

    @Test
    fun `a movement typed later with an earlier date moves the lines after it, not the balance`() {
        val cash = listOf(movement("first", "100", day = 5), movement("second", "50", day = 10))
        val before = cash + movement("late", "30", Direction.OUT, day = 7, minute = 59)
        assertEquals(
            listOf("second" to "120.000", "late" to "70.000", "first" to "100.000"),
            before.withBalances().shown()
        )
        assertEquals(BigDecimal("120.000"), before.totals().balance)
    }

    @Test
    fun `on the same day the order of entry decides`() {
        val cash =
            listOf(movement("b", "40", Direction.OUT, minute = 2), movement("a", "100", minute = 1))
        assertEquals(listOf("b" to "60.000", "a" to "100.000"), cash.withBalances().shown())
    }

    @Test
    fun `a cancelled movement stays visible without counting`() {
        val cash = listOf(movement("a", "100", minute = 1), movement("b", "50", minute = 2, voided = true))
        assertEquals(listOf("b" to null, "a" to "100.000"), cash.withBalances().shown())
        assertEquals(BigDecimal("100.000"), cash.totals().balance)
    }

    @Test
    fun `an empty cashbox holds zero`() {
        assertEquals(BigDecimal("0.000"), emptyList<CashMovement>().totals().balance)
    }

    @Test
    fun `a month keeps its first and last day`() {
        val december = YearMonth.of(2026, 12)
        val days = listOf("2026-11-30", "2026-12-01", "2026-12-31", "2027-01-01")
        assertEquals(
            listOf(false, true, true, false),
            days.map {
                java.time.LocalDate.parse(it).isIn(december)
            }
        )
    }

    @Test
    fun `a top-up only needs an amount, the other movements also need a reason`() {
        val form = CashForm("op", "2026-12-16", amount = "100")
        assertEquals(emptyMap<OperationField, AppError>(), form.errors())
        assertEquals(Direction.IN, form.content()?.direction)
        assertNull(form.content()?.note)

        val income = form.copy(type = MovementType.OTHER_INCOME, note = " ")
        assertEquals(mapOf(OperationField.NOTE to AppError.REASON_REQUIRED), income.errors())
        assertNull(income.content())
        val adjustment = form.copy(type = MovementType.ADJUSTMENT, amount = "0", note = "Comptage")
        assertEquals(mapOf(OperationField.AMOUNT to AppError.AMOUNT_INVALID), adjustment.errors())
    }

    @Test
    fun `the direction typed for an adjustment never turns a top-up into an outflow`() {
        val form = CashForm("op", "2026-12-16", amount = "30,5", adjustment = Direction.OUT)
        assertEquals(BigDecimal("130.500"), form.balanceAfter(BigDecimal("100.000")))
        val adjustment = form.copy(type = MovementType.ADJUSTMENT)
        assertEquals(BigDecimal("69.500"), adjustment.balanceAfter(BigDecimal("100.000")))
        assertNull(form.copy(amount = "").balanceAfter(BigDecimal("100.000")))
    }
}
