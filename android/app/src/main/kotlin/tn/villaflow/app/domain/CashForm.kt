package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** A movement as typed. Serializable so that it survives Android closing the app behind the camera. */
@Serializable
data class CashForm(
    val operationId: String,
    val date: String,
    val type: MovementType = MovementType.TOP_UP,
    /** Only an adjustment can take money out. */
    val adjustment: Direction = Direction.OUT,
    val amount: String = "",
    val note: String = "",
    val receipts: List<DraftReceipt> = emptyList()
) {
    val needsReason: Boolean get() = type == MovementType.OTHER_INCOME || type == MovementType.ADJUSTMENT

    private val direction get() = if (type == MovementType.ADJUSTMENT) adjustment else Direction.IN

    fun errors(): Map<OperationField, AppError> = buildMap {
        if (parsePositiveAmount(amount) == null) put(OperationField.AMOUNT, AppError.AMOUNT_INVALID)
        if (needsReason && note.isBlank()) put(OperationField.NOTE, AppError.REASON_REQUIRED)
    }

    /** Null while something is missing, see [errors]. */
    fun content(): MovementContent? {
        if (errors().isNotEmpty()) return null
        return MovementContent(
            type = type,
            direction = direction,
            amount = parsePositiveAmount(amount)!!,
            date = LocalDate.parse(date),
            note = note.trim().ifEmpty { null }
        )
    }

    /** What the cashbox would hold, below zero when it cannot pay. Null without a valid amount. */
    fun balanceAfter(balance: BigDecimal): BigDecimal? = parsePositiveAmount(amount)?.let {
        if (direction == Direction.IN) balance + it else balance - it
    }

    companion object {
        fun of(content: MovementContent, operationId: String) = CashForm(
            operationId = operationId,
            date = content.date.toString(),
            type = content.type,
            adjustment = content.direction,
            amount = formatAmount(content.amount),
            note = content.note.orEmpty()
        )
    }
}
