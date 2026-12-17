package tn.villaflow.app.domain

import java.math.BigDecimal
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate

/** Who paid. The names are the server codes in upper case. */
enum class FundingSource { CASHBOX, MANAGER_PERSONAL, OWNER_DIRECT }

enum class PaymentMethod { CASH, CARD, TRANSFER, CHECK, OTHER }

data class Category(
    val id: String,
    val name: String,
    val icon: String?,
    val sortOrder: Int,
    val isActive: Boolean
)

/** What a person types and may change later. Amounts always have 3 decimals. */
data class ExpenseContent(
    val title: String,
    val categoryId: String,
    val amount: BigDecimal,
    val date: LocalDate,
    val source: FundingSource,
    val supplier: String?,
    val paymentMethod: PaymentMethod?,
    val description: String?
)

/** What the server holds after a write. */
data class SavedExpense(val id: String, val content: ExpenseContent, val version: Int)

data class Voiding(val reason: String, val byName: String, val at: Instant)

data class Expense(
    val id: String,
    val content: ExpenseContent,
    val version: Int,
    val authorId: String,
    val authorName: String,
    val createdAt: Instant,
    val voiding: Voiding?,
    val receiptCount: Int,
    /** The id the phone gave it, known before the server's. */
    val operationId: String? = null,
    val local: LocalState? = null,
    /** Dinars for one euro, frozen by the server at the date of the operation. */
    val rate: BigDecimal? = null
) {
    val money: Money get() = Money.of(content.amount, rate)
}

data class ExpenseFilter(
    val query: String = "",
    val source: FundingSource? = null,
    val categoryId: String? = null
)

private val accents = Regex("""\p{Mn}+""")

internal fun String.searchable() =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").lowercase()

fun List<Expense>.matching(filter: ExpenseFilter): List<Expense> {
    val query = filter.query.trim().searchable()
    return filter { (_, content) ->
        (filter.source == null || content.source == filter.source) &&
            (filter.categoryId == null || content.categoryId == filter.categoryId) &&
            listOfNotNull(content.title, content.supplier, content.description).any {
                query in it.searchable()
            }
    }
}

/** Voided expenses stay visible but never count. */
fun List<Expense>.total(): Money = filter { it.voiding == null }.map { it.money }.sum()

fun List<Expense>.latestFirst(): List<Expense> =
    sortedWith(compareBy<Expense>({ it.content.date }, { it.createdAt }, { it.id }).reversed())

fun List<Expense>.byDay(): List<Pair<LocalDate, List<Expense>>> = groupBy { it.content.date }.toList()
