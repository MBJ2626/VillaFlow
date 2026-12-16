package tn.villaflow.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.Receipt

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
                readableColumns.filterKeys { it in old.orEmpty() }.map { (column, field) ->
                    FieldChange(field, old?.get(column).text(), new?.get(column).text())
                }
            } else {
                emptyList()
            }
        return Change(action, profiles.fullName, createdAt.toInstant(), fields, reason)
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
