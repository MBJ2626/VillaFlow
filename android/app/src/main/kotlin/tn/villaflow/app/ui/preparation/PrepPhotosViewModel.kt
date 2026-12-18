package tn.villaflow.app.ui.preparation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.ui.operations.ReceiptDrafts

private const val PHOTO_TASK = "photoTask"
private const val PHOTO_DRAFTS = "photoDrafts"

data class PhotosState(
    /** By task: those the server holds. */
    val saved: Map<String, List<Receipt>> = emptyMap(),
    /** By task: those still on their way from this phone. */
    val pending: Map<String, List<PendingReceipt>> = emptyMap(),
    /** The task photos are being chosen for, and the chosen ones. */
    val taskId: String? = null,
    val drafts: List<DraftReceipt> = emptyList()
)

/**
 * The optional photos of a preparation's tasks. The manager adds them; both members see them. They travel
 * like receipts: compressed on the phone, then sent in the background, even after the screen is closed.
 */
@HiltViewModel
class PrepPhotosViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    villa: CurrentVilla,
    private val files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val sync: Synchronizer,
    private val members: SessionStore
) : ViewModel() {
    // Kept across a restart: Android may close the app while the camera is open.
    private val chosen = MutableStateFlow(
        handle.get<String>(PHOTO_DRAFTS)?.let { Json.decodeFromString<List<DraftReceipt>>(it) }.orEmpty()
    )
    private val taskId = MutableStateFlow(handle.get<String>(PHOTO_TASK))

    /** Tasks whose photos left this phone while the screen was open. */
    private val watched = MutableStateFlow<Set<String>>(emptySet())

    private val mutableState = MutableStateFlow(PhotosState())
    val state: StateFlow<PhotosState> = mutableState.asStateFlow()

    val drafts = ReceiptDrafts(files, viewModelScope) { change ->
        chosen.update(change)
        handle[PHOTO_DRAFTS] = Json.encodeToString(chosen.value)
    }

    private val isManager get() = members.me?.role == Role.MANAGER

    init {
        viewModelScope.launch {
            combine(villa.data.filterNotNull(), pending(), taskId, chosen) { data, pending, task, drafts ->
                val tasks = data.prep.tasks.mapTo(HashSet()) { it.id }
                PhotosState(data.receipts.filterKeys { it in tasks }, pending, task, drafts)
            }.collect { next ->
                // A photo that left the queue has reached the server: read it.
                val arrived = mutableState.value.pending.values.flatten().any { before ->
                    next.pending.values.flatten().none { it.receipt == before.receipt }
                }
                mutableState.value = next
                if (arrived) sync.wake()
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun pending() = watched.flatMapLatest { tasks ->
        if (tasks.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(tasks.map { id -> queue.pending(id) }) { lists ->
                tasks.zip(lists.toList()).toMap().filterValues { it.isNotEmpty() }
            }
        }
    }

    /** The manager starts choosing photos for a task. */
    fun start(task: String) {
        if (!isManager) return
        taskId.value = task
        handle[PHOTO_TASK] = task
    }

    /** Sends the chosen photos, in the background. */
    fun send() {
        val task = taskId.value ?: return
        val villaId = members.villa?.id ?: return
        val photos = chosen.value
        if (!isManager || photos.isEmpty()) return
        queue.addTaskPhotos(villaId, task, photos)
        watched.update { it + task }
        close(keepFiles = true)
    }

    /** Leaves without sending: the chosen photos are forgotten. */
    fun cancel() = close(keepFiles = false)

    private fun close(keepFiles: Boolean) {
        if (!keepFiles) drafts.discard(chosen.value)
        chosen.value = emptyList()
        taskId.value = null
        handle[PHOTO_DRAFTS] = null
        handle[PHOTO_TASK] = null
    }

    /** Null when the photo cannot be fetched now. */
    suspend fun open(photo: Receipt): File? = try {
        files.open(photo)
    } catch (_: AppException) {
        null
    }
}
