package tn.villaflow.app.ui.operations

import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.Synchronizer

/** The refused operation a form corrects, when there is one. Until it is saved, nothing is lost of it. */
class RefusedEdit(private val id: String?, private val sync: Synchronizer, private val files: ReceiptFiles) {
    val isActive: Boolean = id != null
    private var receipts = emptyList<DraftReceipt>()
    val receiptIds: Set<String> get() = receipts.mapTo(mutableSetOf()) { it.id }

    /** Null for a form that corrects nothing. */
    suspend fun read(): NewOperation? {
        if (id == null) return null
        val refused = sync.villa().queue.firstOrNull { it.id == id } ?: throw AppException(AppError.NOT_FOUND)
        receipts = refused.operation.receipts
        return refused.operation
    }

    /** Once saved: the receipts taken out of the form are not needed any more. */
    fun saved(kept: List<DraftReceipt>) = (receipts - kept.toSet()).forEach(files::discard)

    companion object {
        /** Name of the route argument. */
        const val QUEUED_ID = "queuedId"
    }
}
