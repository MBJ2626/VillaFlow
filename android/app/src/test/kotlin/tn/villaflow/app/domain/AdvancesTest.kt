package tn.villaflow.app.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.advance

class AdvancesTest {
    private val pump = advance("pump", "450", day = 12)
    private val gate = advance("gate", "310", reimbursed = "120", day = 5)
    private val paid = advance("paid", "80", reimbursed = "80", day = 1)
    private val all = listOf(pump, gate, paid)

    private fun amounts(vararg parts: Pair<String, String>) =
        parts.associate { (id, amount) -> id to BigDecimal(amount) }

    private fun form(amount: String) = ReimbursementForm("op", "2026-12-16").withAmount(amount, all)

    @Test
    fun `the status follows what was reimbursed`() {
        assertEquals(
            listOf(AdvanceStatus.OPEN, AdvanceStatus.PARTIAL, AdvanceStatus.SETTLED),
            all.map { it.status }
        )
        assertEquals(
            AdvanceTotals(BigDecimal("840.000"), BigDecimal("200.000")),
            all.totals()
        )
        assertEquals(BigDecimal("640.000"), all.totals().remaining)
    }

    @Test
    fun `a reimbursement goes to the oldest advances first and skips the settled ones`() {
        assertEquals(amounts("gate" to "190.000", "pump" to "450.000"), all.allocate(BigDecimal("640.000")))
        assertEquals(amounts("gate" to "190.000", "pump" to "0.001"), all.allocate(BigDecimal("190.001")))
        assertEquals(amounts("gate" to "100.000"), all.allocate(BigDecimal("100.000")))
        assertEquals(amounts(), all.allocate(ZERO_AMOUNT))
    }

    @Test
    fun `the parts follow the amount until one is typed by hand`() {
        val automatic = form("640").withAmount("200", all)
        assertEquals(amounts("gate" to "190.000", "pump" to "10.000"), automatic.allocations())
        assertTrue(automatic.errors(all).isEmpty)

        val byHand = automatic.withPart("pump", "50").withAmount("240", all)
        assertEquals(amounts("gate" to "190.000", "pump" to "50.000"), byHand.allocations())
        assertTrue(byHand.errors(all).isEmpty)
        assertEquals(AppError.ALLOCATIONS_MISMATCH, byHand.withAmount("239,999", all).errors(all).total)

        val again = byHand.sharedAutomatically(all)
        assertFalse(again.sharedByHand)
        assertTrue(again.errors(all).isEmpty)
    }

    @Test
    fun `ticking an advance gives it what is still to share`() {
        val without = form("200").toggled(gate)
        assertEquals(setOf("pump"), without.parts.keys)
        val shared = without.toggled(gate)
        assertEquals(amounts("pump" to "10.000", "gate" to "190.000"), shared.allocations())
    }

    @Test
    fun `nobody is reimbursed more than what is due`() {
        assertEquals(AppError.AMOUNT_EXCEEDS_DUE, form("640,001").errors(all).amount)
        val tooMuch = form("200").withPart("gate", "190,001")
        assertEquals(mapOf("gate" to AppError.ALLOCATION_EXCEEDS_REMAINING), tooMuch.errors(all).parts)
        val unreadable = form("200").withPart("gate", "")
        assertEquals(mapOf("gate" to AppError.AMOUNT_INVALID), unreadable.errors(all).parts)
        assertEquals(AppError.AMOUNT_INVALID, form("0").errors(all).amount)
    }

    @Test
    fun `an advance settled meanwhile is refused instead of silently dropped`() {
        val open = form("640")
        val now = listOf(pump, gate.copy(reimbursed = gate.amount))
        assertFalse(open.errors(now).isEmpty)
    }

    @Test
    fun `the cashbox pays up to its last millime`() {
        assertFalse(form("185,5").exceedsCash(BigDecimal("185.500")))
        assertTrue(form("185,501").exceedsCash(BigDecimal("185.500")))
    }
}
