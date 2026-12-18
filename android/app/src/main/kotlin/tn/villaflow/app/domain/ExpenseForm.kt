package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** A photo or PDF waiting on the phone. Its id also names the file on the server. */
@Serializable
data class DraftReceipt(val id: String, val fileName: String, val mimeType: String)

/** The form as typed. Serializable so that it survives Android closing the app behind the camera. */
@Serializable
data class ExpenseForm(
    val operationId: String,
    val date: String,
    val amount: String = "",
    val title: String = "",
    val categoryId: String? = null,
    val source: FundingSource = FundingSource.CASHBOX,
    val supplier: String = "",
    val paymentMethod: PaymentMethod? = null,
    val description: String = "",
    val receipts: List<DraftReceipt> = emptyList(),
    /** Products this purchase brings into the stock. Only for a new expense. */
    val stock: List<PurchaseLine> = emptyList(),
    /** Free lines of the shopping list bought with it: they only leave the list. */
    val settles: List<SettledLine> = emptyList()
) {
    fun errors(): Map<OperationField, AppError> = buildMap {
        if (parsedAmount() == null) put(OperationField.AMOUNT, AppError.AMOUNT_INVALID)
        if (title.isBlank()) put(OperationField.TITLE, AppError.TITLE_REQUIRED)
        if (categoryId == null) put(OperationField.CATEGORY, AppError.CATEGORY_REQUIRED)
        if (stock.isNotEmpty()) stock.error()?.let { put(OperationField.STOCK, it) }
    }

    /** Null while something is missing, see [errors]. */
    fun content(): ExpenseContent? {
        if (errors().isNotEmpty()) return null
        return ExpenseContent(
            title = title.trim(),
            categoryId = categoryId!!,
            amount = parsedAmount()!!,
            date = LocalDate.parse(date),
            source = source,
            supplier = supplier.trim().ifEmpty { null },
            paymentMethod = paymentMethod,
            description = description.trim().ifEmpty { null }
        )
    }

    /** Whether the cashbox cannot pay this. An expense being edited gives back what it had taken. */
    fun exceedsCash(balance: BigDecimal, original: ExpenseContent?): Boolean {
        val amount = parsedAmount() ?: return false
        val givenBack = original?.takeIf { it.source == FundingSource.CASHBOX }?.amount ?: BigDecimal.ZERO
        return source == FundingSource.CASHBOX && amount > balance + givenBack
    }

    private fun parsedAmount() = parsePositiveAmount(amount)

    companion object {
        fun of(content: ExpenseContent, operationId: String) = ExpenseForm(
            operationId = operationId,
            date = content.date.toString(),
            amount = formatAmount(content.amount),
            title = content.title,
            categoryId = content.categoryId,
            source = content.source,
            supplier = content.supplier.orEmpty(),
            paymentMethod = content.paymentMethod,
            description = content.description.orEmpty()
        )
    }
}
