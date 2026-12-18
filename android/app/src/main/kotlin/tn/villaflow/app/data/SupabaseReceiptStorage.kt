package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.StorageRestException
import io.github.jan.supabase.storage.upload
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import kotlin.time.Duration.Companion.hours
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptStorage

class SupabaseReceiptStorage(private val storage: Storage, private val postgrest: Postgrest) :
    ReceiptStorage {
    override suspend fun upload(
        villaId: String,
        operation: OperationRef,
        receipt: DraftReceipt,
        bytes: ByteArray
    ) = send(villaId, operation.type.column, operation.id, receipt, bytes)

    override suspend fun uploadTaskPhoto(
        villaId: String,
        taskId: String,
        photo: DraftReceipt,
        bytes: ByteArray
    ) = send(villaId, "prep_task_id", taskId, photo, bytes)

    private suspend fun send(
        villaId: String,
        column: String,
        parentId: String,
        receipt: DraftReceipt,
        bytes: ByteArray
    ) = serverCall {
        val path = "$villaId/${receipt.id}.${if (receipt.mimeType == PDF) "pdf" else "jpg"}"
        try {
            storage.from(BUCKET).upload(path, bytes) { contentType = ContentType.parse(receipt.mimeType) }
        } catch (e: StorageRestException) {
            // An earlier attempt sent the file but its answer was lost.
            if (e.statusCode != HttpStatusCode.Conflict.value) throw e
        }
        val row =
            buildJsonObject {
                put("id", receipt.id)
                put("property_id", villaId)
                put(column, parentId)
                put("storage_path", path)
                put("file_name", receipt.fileName)
                put("mime_type", receipt.mimeType)
                put("file_size", bytes.size)
            }
        postgrest.from("attachments").upsert(row) { ignoreDuplicates = true }
        Unit
    }

    override suspend fun link(receipt: Receipt): String =
        serverCall { storage.from(BUCKET).createSignedUrl(receipt.path, 1.hours) }

    private companion object {
        const val BUCKET = "attachments"
        const val PDF = "application/pdf"
    }
}
