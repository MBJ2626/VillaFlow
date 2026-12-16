package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType

/** The column of `attachments` that points to this kind of operation. */
internal val OperationType.column get() = "${code}_id"

class SupabaseCommentRepository(private val postgrest: Postgrest) : CommentRepository {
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
