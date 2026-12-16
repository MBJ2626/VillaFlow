package tn.villaflow.app.data

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.ExpenseField
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.RecentExpense
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.Voiding

internal val Enum<*>.code get() = name.lowercase()

@Serializable
internal data class ExpenseRow(
    val id: String,
    @SerialName("category_id") val categoryId: String,
    val title: String,
    val description: String? = null,
    @Serializable(with = AmountSerializer::class) val amount: BigDecimal,
    @SerialName("expense_date") val date: String,
    @SerialName("funding_source") val source: String,
    val supplier: String? = null,
    @SerialName("payment_method") val paymentMethod: String? = null,
    val version: Int,
    @SerialName("created_by") val authorId: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("void_reason") val voidReason: String? = null,
    @SerialName("voided_at") val voidedAt: String? = null,
    // Absent from the answer of a write, which is the bare row.
    val author: NameRow? = null,
    val voider: NameRow? = null,
    val attachments: List<IdRow> = emptyList()
) {
    fun toSaved() = SavedExpense(id, content(), version)

    fun toDomain() = Expense(
        id = id,
        content = content(),
        version = version,
        authorId = authorId,
        authorName = author?.fullName.orEmpty(),
        createdAt = createdAt.toInstant(),
        voiding = voidedAt?.let { Voiding(voidReason.orEmpty(), voider?.fullName.orEmpty(), it.toInstant()) },
        receiptCount = attachments.size
    )

    private fun content() = ExpenseContent(
        title = title,
        categoryId = categoryId,
        amount = amount.setScale(AMOUNT_DECIMALS),
        date = LocalDate.parse(date),
        source = FundingSource.entries.first { it.code == source },
        supplier = supplier,
        paymentMethod = PaymentMethod.entries.firstOrNull { it.code == paymentMethod },
        description = description
    )

    companion object {
        const val COLUMNS =
            "id,category_id,title,description,amount,expense_date,funding_source,supplier,payment_method," +
                "version,created_by,created_at,void_reason,voided_at,attachments(id)," +
                "author:profiles!expenses_created_by_fkey(full_name)," +
                "voider:profiles!expenses_voided_by_fkey(full_name)"
    }
}

private const val AMOUNT_DECIMALS = 3

internal fun ExpenseContent.toJson(): JsonObject = buildJsonObject {
    put("title", title)
    put("category_id", categoryId)
    put("amount", amount.toPlainString())
    put("expense_date", date.toString())
    put("funding_source", source.code)
    put("supplier", supplier)
    put("payment_method", paymentMethod?.code)
    put("description", description)
}

internal fun ExpenseContent.changesFrom(old: ExpenseContent): JsonObject {
    val before = old.toJson()
    return JsonObject(toJson().filter { (key, value) -> before[key] != value })
}

@Serializable
internal data class RecentRow(
    val title: String,
    val supplier: String? = null,
    @SerialName("category_id") val categoryId: String,
    @SerialName("created_by") val authorId: String
) {
    fun toDomain() = RecentExpense(title, supplier, categoryId, authorId)
}

@Serializable
internal data class BalanceRow(@Serializable(with = AmountSerializer::class) val balance: BigDecimal)

@Serializable
internal data class CategoryRow(
    val id: String,
    val name: String,
    val icon: String? = null,
    @SerialName("sort_order") val sortOrder: Int,
    @SerialName("is_active") val isActive: Boolean
) {
    fun toDomain() = Category(id, name, icon, sortOrder, isActive)
}

@Serializable
internal data class ReceiptRow(
    val id: String,
    @SerialName("file_name") val fileName: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("storage_path") val path: String
) {
    fun toDomain() = Receipt(id, fileName, mimeType, path)
}

@Serializable
internal data class CommentRow(
    val id: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    val profiles: NameRow
) {
    fun toDomain() = Comment(id, body, profiles.fullName, createdAt.toInstant())
}

@Serializable
internal data class ChangeRow(
    val action: String,
    @SerialName("old_values") val old: JsonObject? = null,
    @SerialName("new_values") val new: JsonObject? = null,
    val reason: String? = null,
    @SerialName("created_at") val createdAt: String,
    val profiles: NameRow
) {
    fun toDomain(): Change {
        val action = ChangeAction.entries.first { it.code == this.action }
        val fields =
            if (action == ChangeAction.UPDATE) {
                expenseColumns.filterKeys { it in old.orEmpty() }.map { (column, field) ->
                    FieldChange(field, old?.get(column).text(), new?.get(column).text())
                }
            } else {
                emptyList()
            }
        return Change(action, profiles.fullName, createdAt.toInstant(), fields, reason)
    }

    private fun JsonElement?.text() = this?.jsonPrimitive?.contentOrNull
}

private val expenseColumns =
    mapOf(
        "amount" to ExpenseField.AMOUNT,
        "title" to ExpenseField.TITLE,
        "category_id" to ExpenseField.CATEGORY,
        "expense_date" to ExpenseField.DATE,
        "funding_source" to ExpenseField.SOURCE,
        "supplier" to ExpenseField.SUPPLIER,
        "payment_method" to ExpenseField.PAYMENT_METHOD,
        "description" to ExpenseField.DESCRIPTION
    )

internal fun String.toInstant(): Instant = OffsetDateTime.parse(this).toInstant()
