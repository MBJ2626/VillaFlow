package tn.villaflow.app.data

import java.math.BigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import tn.villaflow.app.domain.AMOUNT_DECIMALS
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.LoggedChange
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PrepChange
import tn.villaflow.app.domain.PrepChangeAction
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.StockChange
import tn.villaflow.app.domain.StockChangeAction

@Serializable
internal data class ReceiptRow(
    val id: String,
    @SerialName("file_name") val fileName: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("storage_path") val path: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("expense_id") val expenseId: String? = null,
    @SerialName("cashbox_transaction_id") val movementId: String? = null,
    @SerialName("reimbursement_id") val reimbursementId: String? = null
) {
    val operationId: String? get() = expenseId ?: movementId ?: reimbursementId

    fun toDomain() = Receipt(id, fileName, mimeType, path)
}

@Serializable
internal data class CommentRow(
    val id: String,
    val body: String,
    @SerialName("entity_id") val operationId: String,
    @SerialName("created_at") val createdAt: String,
    // Both missing from the rows kept by version 0.4.
    @SerialName("author_id") val authorId: String = "",
    @SerialName("edited_at") val editedAt: String? = null,
    val profiles: NameRow
) {
    fun toDomain() =
        Comment(id, body, authorId, profiles.fullName, createdAt.toInstant(), isEdited = editedAt != null)
}

@Serializable
internal data class ChangeRow(
    val id: String,
    @SerialName("entity_type") val type: String,
    @SerialName("entity_id") val operationId: String,
    val action: String,
    @SerialName("old_values") val old: JsonObject? = null,
    @SerialName("new_values") val new: JsonObject? = null,
    val reason: String? = null,
    @SerialName("created_at") val createdAt: String,
    val profiles: NameRow
) {
    /** Null for what this version cannot show yet, such as the stock events of a newer server. */
    fun toDomain(): LoggedChange? {
        val known = OperationType.entries.firstOrNull { it.code == type } ?: return null
        val action = ChangeAction.entries.firstOrNull { it.code == this.action } ?: return null
        return LoggedChange(id, OperationRef(known, operationId), change(action))
    }

    /** Null for anything but a product or a movement, or an action this version does not know. */
    fun toStockChange(): StockChange? {
        val action = StockChangeAction.entries.firstOrNull { it.code == this.action } ?: return null
        return when (type) {
            "stock_item" -> StockChange(
                id,
                operationId,
                null,
                action,
                profiles.fullName,
                createdAt.toInstant()
            )
            "stock_movement" -> StockChange(
                id,
                null,
                operationId,
                action,
                profiles.fullName,
                createdAt.toInstant()
            )
            // Only what a person would look for: a line added or taken off. Ticks are not told.
            "shopping_item" -> {
                val cancelled = new?.get("state")?.text() == "cancelled"
                if (action != StockChangeAction.CREATE && !cancelled) return null
                StockChange(
                    id,
                    null,
                    null,
                    action,
                    profiles.fullName,
                    createdAt.toInstant(),
                    shoppingId = operationId,
                    shoppingCancelled = cancelled
                )
            }
            "stock_reception" ->
                StockChange(
                    id,
                    null,
                    null,
                    action,
                    profiles.fullName,
                    createdAt.toInstant(),
                    receptionId = operationId
                )
            else -> null
        }
    }

    /** Null for anything but a preparation or one of its tasks, or an action this version does not know. */
    fun toPrepChange(): PrepChange? {
        val action = PrepChangeAction.entries.firstOrNull { it.code == this.action } ?: return null
        val isSession = when (type) {
            "prep_session" -> true
            "prep_task" -> false
            else -> return null
        }
        return PrepChange(
            id = id,
            sessionId = operationId.takeIf { isSession },
            taskId = operationId.takeUnless { isSession },
            action = action,
            before = old.orEmpty().mapValues { it.value.text() },
            after = new.orEmpty().mapValues { it.value.text() },
            author = profiles.fullName,
            at = createdAt.toInstant()
        )
    }

    private fun change(action: ChangeAction): Change {
        val fields =
            if (action == ChangeAction.UPDATE) {
                readableColumns.filterKeys { it in old.orEmpty() }.map { (column, field) ->
                    FieldChange(field, old?.get(column).text(), new?.get(column).text())
                }
            } else {
                emptyList()
            }
        val amount = new?.get("amount").text().takeIf { action == ChangeAction.CREATE }
        return Change(
            action,
            profiles.fullName,
            createdAt.toInstant(),
            fields,
            reason,
            amount?.let { BigDecimal(it).setScale(AMOUNT_DECIMALS) }
        )
    }

    private fun JsonElement?.text() = this?.jsonPrimitive?.contentOrNull
}

private val readableColumns =
    mapOf(
        "amount" to OperationField.AMOUNT,
        "title" to OperationField.TITLE,
        "category_id" to OperationField.CATEGORY,
        "expense_date" to OperationField.DATE,
        "funding_source" to OperationField.SOURCE,
        "supplier" to OperationField.SUPPLIER,
        "payment_method" to OperationField.PAYMENT_METHOD,
        "description" to OperationField.DESCRIPTION,
        "transaction_date" to OperationField.DATE,
        "payment_date" to OperationField.DATE,
        "note" to OperationField.NOTE
    )
