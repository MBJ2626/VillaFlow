package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.Serializable

data class ReimbursementErrors(
    val amount: AppError? = null,
    /** By advance id. */
    val parts: Map<String, AppError> = emptyMap(),
    /** When the parts do not add up to the amount. */
    val total: AppError? = null
) {
    val isEmpty: Boolean get() = amount == null && parts.isEmpty() && total == null
}

/** A reimbursement as typed. Serializable so that it survives Android closing the app. */
@Serializable
data class ReimbursementForm(
    val operationId: String,
    val date: String,
    val amount: String = "",
    val source: FundingSource = FundingSource.CASHBOX,
    val paymentMethod: PaymentMethod? = null,
    val note: String = "",
    /** Typed amounts by advance id. An advance left out receives nothing. */
    val parts: Map<String, String> = emptyMap(),
    /** Whether a part was changed by hand. From then on, the amount no longer moves the parts. */
    val sharedByHand: Boolean = false,
    val receipts: List<DraftReceipt> = emptyList()
) {
    fun withAmount(typed: String, advances: List<Advance>): ReimbursementForm =
        copy(amount = typed).let { if (sharedByHand) it else it.sharedAutomatically(advances) }

    fun sharedAutomatically(advances: List<Advance>): ReimbursementForm = copy(
        parts = advances.allocate(parsedAmount() ?: ZERO_AMOUNT).mapValues { formatAmount(it.value) },
        sharedByHand = false
    )

    fun withPart(advanceId: String, typed: String): ReimbursementForm =
        copy(parts = parts + (advanceId to typed), sharedByHand = true)

    /** Ticks an advance with what is still to share, at most its remaining due, or unticks it. */
    fun toggled(advance: Advance): ReimbursementForm {
        if (advance.id in parts) return copy(parts = parts - advance.id, sharedByHand = true)
        val left = (parsedAmount() ?: ZERO_AMOUNT) - shared()
        val part = if (left.signum() > 0) minOf(left, advance.remaining) else advance.remaining
        return withPart(advance.id, formatAmount(part))
    }

    fun shared(): BigDecimal = parts.values.mapNotNull(::parsePositiveAmount).total()

    fun errors(advances: List<Advance>): ReimbursementErrors {
        val typed = parsedAmount()
        val partErrors =
            buildMap {
                parts.forEach { (id, text) ->
                    val part = parsePositiveAmount(text)
                    val remaining = advances.firstOrNull { it.id == id }?.remaining ?: ZERO_AMOUNT
                    if (part == null) {
                        put(id, AppError.AMOUNT_INVALID)
                    } else if (part > remaining) {
                        put(id, AppError.ALLOCATION_EXCEEDS_REMAINING)
                    }
                }
            }
        val amountError =
            when {
                typed == null -> AppError.AMOUNT_INVALID
                typed > advances.totals().remaining -> AppError.AMOUNT_EXCEEDS_DUE
                else -> null
            }
        val mismatch = amountError == null && partErrors.isEmpty() && typed != shared()
        return ReimbursementErrors(
            amountError,
            partErrors,
            if (mismatch) AppError.ALLOCATIONS_MISMATCH else null
        )
    }

    fun exceedsCash(balance: BigDecimal): Boolean = (parsedAmount() ?: ZERO_AMOUNT) > balance

    /** Call once [errors] is empty. */
    fun content() = ReimbursementContent(
        amount = parsedAmount()!!,
        source = source,
        date = LocalDate.parse(date),
        paymentMethod = paymentMethod,
        note = note.trim().ifEmpty { null }
    )

    fun allocations(): Map<String, BigDecimal> = parts.mapValues { parsePositiveAmount(it.value)!! }

    private fun parsedAmount() = parsePositiveAmount(amount)

    companion object {
        fun of(content: ReimbursementContent, operationId: String) = ReimbursementForm(
            operationId = operationId,
            date = content.date.toString(),
            amount = formatAmount(content.amount),
            source = content.source,
            paymentMethod = content.paymentMethod,
            note = content.note.orEmpty()
        )
    }
}
