package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** The names are the server codes in upper case. */
enum class MovementType { OPENING_BALANCE, TOP_UP, OTHER_INCOME, EXPENSE, REIMBURSEMENT, ADJUSTMENT }

enum class Direction { IN, OUT }

/** The amount is always positive, with 3 decimals: [direction] tells which way the money went. */
data class MovementContent(
    val type: MovementType,
    val direction: Direction,
    val amount: BigDecimal,
    val date: LocalDate,
    val note: String?
)

data class CashMovement(
    val id: String,
    val content: MovementContent,
    val version: Int,
    val authorId: String,
    val authorName: String,
    val createdAt: Instant,
    val voidReason: String?,
    /** The expense or reimbursement this movement comes from. Null when someone typed it. */
    val origin: OperationRef?,
    /** Title of that expense. */
    val originTitle: String?,
    /** Gives back what a cancelled expense or reimbursement had taken. */
    val isReversal: Boolean,
    val operationId: String? = null,
    val local: LocalState? = null,
    /** Dinars for one euro, that of the operation it comes from. */
    val rate: BigDecimal? = null
) {
    val money: Money get() = Money.of(content.amount, rate)

    val isVoided: Boolean get() = voidReason != null

    val signedAmount: BigDecimal
        get() = if (content.direction == Direction.IN) content.amount else content.amount.negate()
}

data class CashTotals(val moneyIn: Money, val moneyOut: Money) {
    /** In dinars only: what is left has the rate of the day it is shown for. */
    val balance: BigDecimal get() = moneyIn.dinars - moneyOut.dinars
}

/** Cancelled movements stay visible but never count. */
fun List<CashMovement>.totals(): CashTotals {
    val (moneyIn, moneyOut) = filterNot { it.isVoided }.partition { it.content.direction == Direction.IN }
    return CashTotals(moneyIn.map { it.money }.sum(), moneyOut.map { it.money }.sum())
}

/** A movement and what the cashbox held right after it, at the same rate. Null for a cancelled one. */
data class CashLine(val movement: CashMovement, val balance: Money?)

/** Latest first. Needs the whole cashbox, or the balances would start from the wrong amount. */
fun List<CashMovement>.withBalances(): List<CashLine> {
    var balance = ZERO_AMOUNT
    return sortedWith(compareBy({ it.content.date }, { it.createdAt }, { it.id }))
        .map { movement ->
            if (movement.isVoided) {
                CashLine(movement, null)
            } else {
                balance += movement.signedAmount
                CashLine(movement, Money.of(balance, movement.rate))
            }
        }.reversed()
}

fun LocalDate.isIn(month: YearMonth?): Boolean = month == null || YearMonth.from(this) == month
