package tn.villaflow.app.ui.operations

import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.LocalState
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.UploadState
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.SubmitViewModel

data class OperationDetails<T>(
    /** The server's id, or the phone's until it is known. */
    val id: String,
    val operation: T,
    /** Not null while the server does not know the operation: nothing can be changed on it yet. */
    val local: LocalState?,
    val receipts: List<Receipt>,
    /** Latest first. */
    val history: List<Change>,
    /** Oldest first. */
    val comments: List<Comment>
)

data class OperationDetailState<T>(
    val details: OperationDetails<T>? = null,
    val pending: List<PendingReceipt> = emptyList(),
    val online: Boolean = true,
    val error: AppError? = null
)

/** One operation with its receipts, comments and history, and the way to cancel it. */
abstract class OperationDetailViewModel<T>(
    /** The id in the route: the phone's own when the screen was opened before the server knew it. */
    private val openedId: String,
    private val type: OperationType,
    villa: CurrentVilla,
    private val comments: CommentRepository,
    private val files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val sync: Synchronizer,
    private val session: SessionStore,
    private val clock: Clock
) : SubmitViewModel() {
    private val mutableState = MutableStateFlow(OperationDetailState<T>())
    val state: StateFlow<OperationDetailState<T>> = mutableState.asStateFlow()
    private var commentId = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            combine(villa.data, sync.state) { data, sync -> data to sync }.collect { (data, sync) ->
                val details = data?.let { detailsIn(it, openedId) }
                val missing = if (data == null) sync.error else AppError.NOT_FOUND
                mutableState.update {
                    it.copy(
                        // What is on screen stays if the operation disappears, and says so.
                        details = details ?: it.details,
                        online = sync.online,
                        error = missing.takeIf { details == null }
                    )
                }
            }
        }
        viewModelScope.launch { followReceipts(villa) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followReceipts(villa: CurrentVilla) {
        val waiting = villa.data.filterNotNull().map { data ->
            val operation = data.queue.firstOrNull { it.id == openedId }?.operation
            operation?.receipts.orEmpty().map { PendingReceipt(it, UploadState.WAITING) }
        }
        val sending =
            state
                .map { it.details?.id ?: openedId }
                .distinctUntilChanged()
                .flatMapLatest(queue::pending)
        combine(waiting, sending) { before, now -> before + now }.collect { pending ->
            val arrived = state.value.pending.any { before ->
                pending.none { it.receipt == before.receipt }
            }
            mutableState.update { it.copy(pending = pending) }
            if (arrived) sync.wake()
        }
    }

    protected abstract fun detailsIn(data: VillaData, id: String): OperationDetails<T>?

    protected fun VillaData.details(id: String, operation: T, local: LocalState?) = OperationDetails(
        id,
        operation,
        local,
        receipts[id].orEmpty(),
        changes.filter { it.operation.id == id }.map { it.change }.sortedByDescending { it.at },
        this.comments[id].orEmpty()
    )

    protected abstract suspend fun cancel(id: String, reason: String)

    fun refresh() = sync.wake()

    /** Null when the receipt cannot be fetched now. */
    suspend fun open(receipt: Receipt): File? = try {
        files.open(receipt)
    } catch (_: AppException) {
        null
    }

    fun retryUploads() = queue.retry(state.value.details?.id ?: openedId)

    /** Forgets the last refusal, so that a dialog does not open with it. */
    fun clearError() {
        if (!submit.value.busy) reset()
    }

    fun void(reason: String) {
        val id = state.value.details?.id ?: return
        if (reason.isBlank()) return reject(AppError.REASON_REQUIRED)
        send {
            cancel(id, reason.trim())
            sync.refresh()
        }
    }

    fun canEdit(comment: Comment) = comment.canBeEditedBy(session.me?.userId, clock.instant())

    fun editComment(commentId: String, body: String) {
        if (body.isBlank()) return
        send {
            comments.editComment(commentId, body.trim())
            sync.refresh()
        }
    }

    fun comment(body: String, onSent: () -> Unit) {
        val villaId = session.villa?.id ?: return
        val id = state.value.details?.id ?: return
        if (body.isBlank()) return
        send {
            // The same id until it is accepted: sending again cannot post it twice.
            comments.addComment(villaId, OperationRef(type, id), commentId, body.trim())
            commentId = UUID.randomUUID().toString()
            onSent()
            sync.refresh()
        }
    }
}
