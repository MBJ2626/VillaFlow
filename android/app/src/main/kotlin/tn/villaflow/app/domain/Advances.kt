package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

enum class AdvanceStatus { OPEN, PARTIAL, SETTLED }

/** What the manager paid for the villa with their own money. */
data class Advance(
    val id: String,
    val expenseId: String,
    val title: String,
    val date: LocalDate,
    val createdAt: Instant,
    val managerName: String,
    val amount: BigDecimal,
    val reimbursed: BigDecimal,
    /** Not null while the server does not know the expense: nothing can be reimbursed yet. */
    val local: LocalState? = null,
    /** Dinars for one euro, that of the expense. */
    val rate: BigDecimal? = null
) {
    val money: Money get() = Money.of(amount, rate)
    val remaining: BigDecimal get() = amount - reimbursed

    val status: AdvanceStatus
        get() =
            when {
                reimbursed.signum() == 0 -> AdvanceStatus.OPEN
                remaining.signum() > 0 -> AdvanceStatus.PARTIAL
                else -> AdvanceStatus.SETTLED
            }
}

data class AdvanceTotals(val advanced: BigDecimal, val reimbursed: BigDecimal) {
    val remaining: BigDecimal get() = advanced - reimbursed
}

fun List<Advance>.totals() = AdvanceTotals(map { it.amount }.total(), map { it.reimbursed }.total())

fun List<Advance>.oldestFirst(): List<Advance> =
    sortedWith(compareBy({ it.date }, { it.createdAt }, { it.id }))

/** Shares [amount] between the advances, oldest first. Advances that receive nothing are left out. */
fun List<Advance>.allocate(amount: BigDecimal): Map<String, BigDecimal> = buildMap {
    var left = amount
    oldestFirst().forEach { advance ->
        val part = minOf(left, advance.remaining)
        if (part.signum() > 0) {
            put(advance.id, part)
            left -= part
        }
    }
}

/** [source] is the cashbox or the owner: the manager does not pay themselves back. */
data class ReimbursementContent(
    val amount: BigDecimal,
    val source: FundingSource,
    val date: LocalDate,
    val paymentMethod: PaymentMethod?,
    val note: String?
)

/** The part of a reimbursement that goes to one advance. */
data class ReimbursementPart(
    val advanceId: String,
    val expenseId: String,
    val title: String,
    val amount: BigDecimal
)

/** Never an expense of the villa: that one was counted when the manager paid. */
data class Reimbursement(
    val id: String,
    val content: ReimbursementContent,
    val version: Int,
    val authorId: String,
    val authorName: String,
    val createdAt: Instant,
    val voidReason: String?,
    val parts: List<ReimbursementPart>,
    val operationId: String? = null,
    val local: LocalState? = null,
    /** Dinars for one euro, frozen by the server at the date of the operation. */
    val rate: BigDecimal? = null
) {
    val money: Money get() = Money.of(content.amount, rate)
}

fun List<Reimbursement>.latestFirst(): List<Reimbursement> =
    sortedWith(compareBy<Reimbursement>({ it.content.date }, { it.createdAt }, { it.id }).reversed())
