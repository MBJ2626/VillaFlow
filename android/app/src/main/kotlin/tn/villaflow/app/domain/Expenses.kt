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
    val receiptCount: Int
)

data class Receipt(val id: String, val fileName: String, val mimeType: String, val path: String)

data class Comment(val id: String, val body: String, val authorName: String, val createdAt: Instant)

enum class ChangeAction { CREATE, UPDATE, VOID }

enum class ExpenseField { AMOUNT, TITLE, CATEGORY, DATE, SOURCE, SUPPLIER, PAYMENT_METHOD, DESCRIPTION }

/** Raw server values: the interface knows how to show each field. */
data class FieldChange(val field: ExpenseField, val old: String?, val new: String?)

data class Change(
    val action: ChangeAction,
    val actorName: String,
    val at: Instant,
    val fields: List<FieldChange>,
    val reason: String?
)

data class ExpenseFilter(
    val query: String = "",
    val source: FundingSource? = null,
    val categoryId: String? = null
)

private val accents = Regex("""\p{Mn}+""")

private fun String.searchable() =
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
fun List<Expense>.total(): BigDecimal = filter { it.voiding == null }
    .fold(BigDecimal.ZERO.setScale(3)) { sum, expense -> sum + expense.content.amount }

fun List<Expense>.byDay(): List<Pair<LocalDate, List<Expense>>> = groupBy { it.content.date }.toList()
