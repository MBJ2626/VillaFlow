package tn.villaflow.app.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GaugesTest {
    private fun dt(value: String) = BigDecimal(value)

    @Test
    fun `the reimbursed share of the advances`() {
        assertEquals(0.469f, AdvanceTotals(dt("485.250"), dt("227.600")).reimbursedShare(), 0.0001f)
        assertEquals(1f, AdvanceTotals(dt("100.000"), dt("100.000")).reimbursedShare())
        assertEquals(0f, AdvanceTotals(BigDecimal.ZERO, BigDecimal.ZERO).reimbursedShare())
    }

    @Test
    fun `a cashbox above its threshold fills the bar, the threshold sits inside`() {
        val gauge = cashGauge(dt("1906.600"), dt("200.000"))!!
        assertEquals(1f, gauge.filled)
        assertEquals(0.1049f, gauge.threshold, 0.0001f)
        assertFalse(gauge.isLow)
    }

    @Test
    fun `a cashbox under its threshold stops short of it`() {
        val gauge = cashGauge(dt("50.000"), dt("200.000"))!!
        assertEquals(0.25f, gauge.filled)
        assertEquals(1f, gauge.threshold)
        assertTrue(gauge.isLow)
        assertEquals(0f, cashGauge(BigDecimal.ZERO, dt("200.000"))!!.filled)
    }

    @Test
    fun `no bar without a threshold`() {
        assertNull(cashGauge(dt("10.000"), null))
        assertNull(cashGauge(dt("10.000"), BigDecimal.ZERO))
    }
}
