package tn.villaflow.app.ui.operations

import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.SubmitViewModel

data class OperationDetails<T>(
    val operation: T,
    val receipts: List<Receipt>,
    val history: List<Change>,
    val comments: List<Comment>
)

data class OperationDetailState<T>(
    val details: OperationDetails<T>? = null,
    val pending: List<PendingReceipt> = emptyList(),
    val error: AppError? = null
)

/** One operation with its receipts, comments and history, and the way to cancel it. */
abstract class OperationDetailViewModel<T>(
    private val reference: OperationRef,
    private val operations: OperationRepository,
    private val files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore
) : SubmitViewModel() {
    private val mutableState = MutableStateFlow(OperationDetailState<T>())
    val state: StateFlow<OperationDetailState<T>> = mutableState.asStateFlow()
    private var loading: Job? = null
    private var commentId = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            queue.pending(reference.id).collect { pending ->
                val arrived = state.value.pending.any { before ->
                    pending.none { it.receipt == before.receipt }
                }
                mutableState.update { it.copy(pending = pending) }
                if (arrived) load()
            }
        }
    }

    protected abstract suspend fun read(villaId: String): T

    protected abstract suspend fun cancel(reason: String)

    fun load() {
        loading?.cancel()
        loading =
            viewModelScope.launch {
                try {
                    val details = readAll()
                    mutableState.update { it.copy(details = details, error = null) }
                } catch (e: AppException) {
                    mutableState.update { it.copy(error = e.error) }
                }
            }
    }

    private suspend fun readAll(): OperationDetails<T> = coroutineScope {
        val villaId = session.villa?.id ?: throw AppException(AppError.NOT_A_MEMBER)
        val operation = async { read(villaId) }
        val receipts = async { operations.receipts(reference) }
        val history = async { operations.history(reference) }
        val comments = async { operations.comments(reference) }
        OperationDetails(operation.await(), receipts.await(), history.await(), comments.await())
    }

    /** Null when the receipt cannot be fetched now. */
    suspend fun open(receipt: Receipt): File? = try {
        files.open(receipt)
    } catch (_: AppException) {
        null
    }

    fun retryUploads() = queue.retry(reference.id)

    /** Forgets the last refusal, so that a dialog does not open with it. */
    fun clearError() {
        if (!submit.value.busy) reset()
    }

    fun void(reason: String) {
        if (reason.isBlank()) return reject(AppError.REASON_REQUIRED)
        send {
            cancel(reason.trim())
            load()
        }
    }

    fun comment(body: String, onSent: () -> Unit) {
        val villaId = session.villa?.id ?: return
        if (body.isBlank()) return
        send {
            // The same id until it is accepted: sending again cannot post it twice.
            operations.addComment(villaId, reference, commentId, body.trim())
            commentId = UUID.randomUUID().toString()
            onSent()
            load()
        }
    }
}
