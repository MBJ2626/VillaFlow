package tn.villaflow.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

private const val NAMED_CATEGORIES = 4
private const val LATEST = 10
private val HUNDRED = BigDecimal(100)

/** Any operation a person entered, for the lists that mix them. */
sealed interface ListedOperation {
    val id: String
    val createdAt: Instant
    val amount: BigDecimal
    val date: LocalDate
    val authorId: String
    val authorName: String

    /** Null while the operation counts. */
    val voidReason: String?
    val local: LocalState?
    val words: List<String?>

    /** Dinars for one euro. */
    val rate: BigDecimal?
    val money: Money get() = Money.of(amount, rate)

    data class OfExpense(val expense: Expense) : ListedOperation {
        override val id get() = expense.id
        override val createdAt get() = expense.createdAt
        override val amount get() = expense.content.amount
        override val date get() = expense.content.date
        override val authorId get() = expense.authorId
        override val authorName get() = expense.authorName
        override val voidReason get() = expense.voiding?.reason
        override val local get() = expense.local
        override val rate get() = expense.rate
        override val words
            get() = with(expense) { listOf(content.title, content.supplier, content.description) }
    }

    data class OfMovement(val movement: CashMovement) : ListedOperation {
        override val id get() = movement.id
        override val createdAt get() = movement.createdAt
        override val amount get() = movement.content.amount
        override val date get() = movement.content.date
        override val authorId get() = movement.authorId
        override val authorName get() = movement.authorName
        override val voidReason get() = movement.voidReason
        override val local get() = movement.local
        override val rate get() = movement.rate
        override val words get() = listOf(movement.content.note)
    }

    data class OfReimbursement(val reimbursement: Reimbursement) : ListedOperation {
        override val id get() = reimbursement.id
        override val createdAt get() = reimbursement.createdAt
        override val amount get() = reimbursement.content.amount
        override val date get() = reimbursement.content.date
        override val authorId get() = reimbursement.authorId
        override val authorName get() = reimbursement.authorName
        override val voidReason get() = reimbursement.voidReason
        override val local get() = reimbursement.local
        override val rate get() = reimbursement.rate
        override val words
            get() = reimbursement.parts.map { it.title } + reimbursement.content.note
    }
}

data class SourceShare(val source: FundingSource, val amount: Money, val percent: Int)

/** A null [category] groups the smallest ones. */
data class CategoryShare(val category: Category?, val amount: Money, val percent: Int)

data class Dashboard(
    val month: YearMonth,
    val spent: Money,
    val count: Int,
    /** The whole month before. */
    val previous: Money,
    val sources: List<SourceShare>,
    val categories: List<CategoryShare>,
    val cashBalance: BigDecimal,
    val advances: AdvanceTotals,
    /** Null when nothing is due, or to several managers. */
    val creditor: String?,
    /** In the order they were entered, latest first: what the other member just added comes on top. */
    val latest: List<ListedOperation>
)

fun VillaData.dashboard(month: YearMonth): Dashboard {
    val counted = expenses.filter { it.voiding == null && it.content.date.isIn(month) }
    return Dashboard(
        month = month,
        spent = counted.total(),
        count = counted.size,
        previous = expenses.filter { it.content.date.isIn(month.minusMonths(1)) }.total(),
        sources = counted.bySource(),
        categories = counted.byCategory(categories),
        cashBalance = cashBalance,
        advances = advances.totals(),
        creditor = advances.filter {
            it.remaining.signum() > 0
        }.map { it.managerName }.distinct().singleOrNull(),
        latest = operations().sortedWith(compareBy({ it.createdAt }, { it.id })).reversed().take(LATEST)
    )
}

/** Generated movements are left out: their expense or reimbursement already stands for them. */
fun VillaData.operations(): List<ListedOperation> = expenses.map(ListedOperation::OfExpense) +
    movements.filter { it.origin == null }.map(ListedOperation::OfMovement) +
    reimbursements.map(ListedOperation::OfReimbursement)

internal fun List<Expense>.bySource(): List<SourceShare> {
    val totals =
        FundingSource.entries
            .map { source -> source to filter { it.content.source == source }.total() }
            .filter { (_, amount) -> amount.dinars.signum() > 0 }
    return totals.zip(percentages(totals.map { it.second.dinars })) { (source, amount), percent ->
        SourceShare(source, amount, percent)
    }
}

/** Beyond [named] categories, the smallest ones are grouped. */
internal fun List<Expense>.byCategory(
    categories: List<Category>,
    named: Int = NAMED_CATEGORIES
): List<CategoryShare> {
    val totals =
        groupBy { it.content.categoryId }
            .map { (id, expenses) -> categories.firstOrNull { it.id == id } to expenses.total() }
            .sortedWith(
                compareByDescending<Pair<Category?, Money>> {
                    it.second.dinars
                }.thenBy { it.first?.sortOrder }
            )
    // A group of one would hide a name for nothing.
    val others = if (totals.size - 1 <= named) emptyList() else totals.drop(named)
    val shown =
        if (others.isEmpty()) totals else totals.take(named) + (null to others.map { it.second }.sum())
    return shown.zip(percentages(shown.map { it.second.dinars })) { (category, amount), percent ->
        CategoryShare(category, amount, percent)
    }
}

/** Whole percentages that add up to 100: the points lost by rounding go to the largest remainders. */
fun percentages(amounts: List<BigDecimal>): List<Int> {
    val total = amounts.total()
    if (total.signum() == 0) return amounts.map { 0 }
    val parts = amounts.map { (it * HUNDRED).divideAndRemainder(total) }
    val whole = parts.map { it[0].setScale(0, RoundingMode.DOWN).toInt() }
    val served =
        parts.indices.sortedByDescending { parts[it][1] }.take(HUNDRED.toInt() - whole.sum()).toSet()
    return whole.mapIndexed { index, percent -> if (index in served) percent + 1 else percent }
}
