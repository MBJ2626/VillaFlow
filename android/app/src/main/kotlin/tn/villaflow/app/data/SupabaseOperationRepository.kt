package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.Receipt

/** The column of `attachments` that points to this kind of operation. */
internal val OperationType.column get() = "${code}_id"

class SupabaseOperationRepository(private val postgrest: Postgrest) : OperationRepository {
    override suspend fun receipts(operation: OperationRef): List<Receipt> = serverCall {
        postgrest
            .from("attachments")
            .select(Columns.list("id", "file_name", "mime_type", "storage_path")) {
                filter { eq(operation.type.column, operation.id) }
                order("created_at", Order.ASCENDING)
            }.decodeList<ReceiptRow>()
            .map { it.toDomain() }
    }

    override suspend fun history(operation: OperationRef): List<Change> = serverCall {
        postgrest
            .from("activity_logs")
            .select(Columns.raw("action,old_values,new_values,reason,created_at,profiles(full_name)")) {
                filter {
                    eq("entity_type", operation.type.code)
                    eq("entity_id", operation.id)
                }
                order("created_at", Order.DESCENDING)
            }.decodeList<ChangeRow>()
            .map { it.toDomain() }
    }

    override suspend fun comments(operation: OperationRef): List<Comment> = serverCall {
        postgrest
            .from("comments")
            .select(Columns.raw("id,body,created_at,profiles(full_name)")) {
                filter {
                    eq("entity_type", operation.type.code)
                    eq("entity_id", operation.id)
                }
                order("created_at", Order.ASCENDING)
            }.decodeList<CommentRow>()
            .map { it.toDomain() }
    }

    override suspend fun addComment(
        villaId: String,
        operation: OperationRef,
        commentId: String,
        body: String
    ) = serverCall {
        val comment =
            buildJsonObject {
                put("id", commentId)
                put("property_id", villaId)
                put("entity_type", operation.type.code)
                put("entity_id", operation.id)
                put("body", body)
            }
        postgrest.from("comments").upsert(comment) { ignoreDuplicates = true }
        Unit
    }
}
