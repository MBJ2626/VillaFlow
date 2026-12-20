package tn.villaflow.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Lengths of the bars of the home screen, between 0 and 1. Only drawings: the figures next to them say
 * the same in full, so rounding to four places is harmless.
 */

private fun share(part: BigDecimal, whole: BigDecimal): Float = if (whole.signum() <= 0) {
    0f
} else {
    part.coerceIn(BigDecimal.ZERO, whole).divide(whole, 4, RoundingMode.HALF_UP).toFloat()
}

/** How much of what was advanced is already reimbursed. */
fun AdvanceTotals.reimbursedShare(): Float = share(reimbursed, advanced)

/** The cashbox on a bar that ends at the larger of the balance and the alert threshold. */
data class CashGauge(val filled: Float, val threshold: Float, val isLow: Boolean)

fun cashGauge(balance: BigDecimal, threshold: BigDecimal?): CashGauge? {
    if (threshold == null || threshold.signum() <= 0) return null
    val end = balance.max(threshold)
    return CashGauge(share(balance, end), share(threshold, end), balance < threshold)
}
