package tn.villaflow.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private const val TREND_MONTHS = 5
private const val PERCENT = 100

/** Both days included. */
data class Period(val from: LocalDate, val to: LocalDate) {
    /** Null unless the period is exactly one calendar month. */
    val month: YearMonth? get() = YearMonth.from(from).takeIf { isWholeMonths && it == YearMonth.from(to) }

    private val isWholeMonths get() = from.dayOfMonth == 1 && to == YearMonth.from(to).atEndOfMonth()

    /** What to compare with: as many months, or as many days. */
    val previous: Period
        get() =
            if (isWholeMonths) {
                val months = ChronoUnit.MONTHS.between(from, to.plusDays(1))
                Period(from.minusMonths(months), from.minusDays(1))
            } else {
                Period(from.minusDays(ChronoUnit.DAYS.between(from, to) + 1), from.minusDays(1))
            }

    operator fun contains(date: LocalDate) = date in from..to

    companion object {
        fun of(month: YearMonth) = Period(month.atDay(1), month.atEndOfMonth())

        fun of(first: YearMonth, last: YearMonth) = Period(first.atDay(1), last.atEndOfMonth())
    }
}

/** Null means all of them. An operation without category never matches a category. */
data class ReportFilter(
    val categoryId: String? = null,
    val source: FundingSource? = null,
    val authorId: String? = null,
    val type: OperationType? = null,
    val includeVoided: Boolean = false
) {
    /** Whether some operations that count are left out. */
    val isPartial: Boolean
        get() = categoryId != null || source != null || authorId != null || type != null
}

data class MonthTotal(val month: YearMonth, val amount: Money)

data class CashReport(
    /** Latest first. The balance is that of the whole cashbox, whatever the filter. */
    val lines: List<CashLine>,
    val totals: CashTotals,
    val opening: Money,
    val closing: Money
)

data class Report(
    val period: Period,
    val filter: ReportFilter,
    /** Latest first. */
    val operations: List<ListedOperation>,
    val spent: Money,
    val expenseCount: Int,
    /** Against [Period.previous], in whole percent. Null when nothing was spent then. */
    val change: Int?,
    /** Oldest first, up to the end of the period. */
    val trend: List<MonthTotal>,
    val sources: List<SourceShare>,
    val categories: List<CategoryShare>,
    val cash: CashReport,
    /** Of the period, with what was given back since. */
    val advances: List<Advance>,
    /** Paid back during the period, whatever the date of the advance. */
    val reimbursed: Money,
    /** Still due today, on every advance. */
    val remaining: Money
) {
    val expenses: List<Expense>
        get() = operations.filterIsInstance<ListedOperation.OfExpense>().map { it.expense }
    val advanced: Money get() = advances.map { it.money }.sum()
    val isEmpty: Boolean get() = operations.isEmpty() && cash.lines.isEmpty() && advances.isEmpty()
}

/** [today] keeps the months to come out of the trend. */
fun VillaData.report(period: Period, filter: ReportFilter, today: LocalDate): Report {
    val all = operations()
    val matching = all.filter { it.matches(filter) && (filter.includeVoided || it.voidReason == null) }
    val shown =
        matching.filter { it.date in period }
            .sortedWith(compareBy<ListedOperation>({ it.date }, { it.createdAt }, { it.id }).reversed())
    val expenses = matching.expenses()
    fun spentIn(dates: Period) = expenses.filter { it.content.date in dates }.total()
    val counted = shown.expenses()
    val spent = counted.total()
    val before = spentIn(period.previous)
    val lastMonth =
        minOf(YearMonth.from(period.to), maxOf(YearMonth.from(today), YearMonth.from(period.from)))
    val months = ChronoUnit.MONTHS.between(YearMonth.from(period.from), lastMonth) + 1
    return Report(
        period = period,
        filter = filter,
        operations = shown,
        spent = spent,
        expenseCount = counted.size,
        change = spent.dinars.changeFrom(before.dinars),
        trend =
        (maxOf(months, TREND_MONTHS.toLong()) - 1 downTo 0).map { ago ->
            lastMonth.minusMonths(ago).let { MonthTotal(it, spentIn(Period.of(it))) }
        },
        sources = counted.bySource(),
        categories = counted.byCategory(categories, named = Int.MAX_VALUE),
        cash = cashReport(period, filter, all.associateBy { it.id }, today),
        advances =
        advances.filter { advance ->
            advance.date in period &&
                expense(advance.expenseId)?.let { ListedOperation.OfExpense(it).matches(filter) } == true
        }.oldestFirst(),
        reimbursed =
        shown.filter { it is ListedOperation.OfReimbursement && it.voidReason == null }
            .map { it.money }
            .sum(),
        remaining = Money.of(advances.totals().remaining, rate?.dinars)
    )
}

/** Everyone who entered something, including a manager who has left since. */
fun VillaData.authors(): List<Pair<String, String>> =
    operations().map { it.authorId to it.authorName }.distinct().sortedBy { it.second }

private fun ListedOperation.matches(filter: ReportFilter): Boolean {
    val (type, source) =
        when (this) {
            is ListedOperation.OfExpense -> OperationType.EXPENSE to expense.content.source
            is ListedOperation.OfMovement -> OperationType.CASHBOX_TRANSACTION to FundingSource.CASHBOX
            is ListedOperation.OfReimbursement -> OperationType.REIMBURSEMENT to reimbursement.content.source
        }
    val category = (this as? ListedOperation.OfExpense)?.expense?.content?.categoryId
    return (filter.type == null || type == filter.type) &&
        (filter.source == null || source == filter.source) &&
        (filter.categoryId == null || category == filter.categoryId) &&
        (filter.authorId == null || authorId == filter.authorId)
}

/**
 * A movement follows the operation it comes from. The two movements of a cancelled expense always show:
 * the money did leave the cashbox, then came back.
 */
private fun VillaData.cashReport(
    period: Period,
    filter: ReportFilter,
    operations: Map<String, ListedOperation>,
    today: LocalDate
): CashReport {
    val lines =
        movements.withBalances().filter { (movement) ->
            movement.content.date in period &&
                (filter.includeVoided || !movement.isVoided) &&
                operations[movement.origin?.id ?: movement.id]?.matches(filter) == true
        }
    // A balance of the past has the rate of its last movement: it never moves again.
    val history = movements.withBalances().filter { it.balance != null }
    fun balanceAt(day: LocalDate): Money {
        val last = history.firstOrNull { it.movement.content.date <= day }?.balance ?: Money.ZERO
        return if (day < today) last else Money.of(last.dinars, rate?.dinars)
    }
    return CashReport(
        lines = lines,
        totals = lines.map { it.movement }.totals(),
        opening = balanceAt(period.from.minusDays(1)),
        closing = balanceAt(period.to)
    )
}

private fun List<ListedOperation>.expenses() =
    filterIsInstance<ListedOperation.OfExpense>().map { it.expense }.filter { it.voiding == null }

private fun BigDecimal.changeFrom(before: BigDecimal): Int? = if (before.signum() == 0) {
    null
} else {
    ((this - before) * BigDecimal(PERCENT)).divide(before, 0, RoundingMode.HALF_UP).toInt()
}
