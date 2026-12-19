package tn.villaflow.app.ui.preparation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CloseSummary
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.PrepForm
import tn.villaflow.app.domain.PrepProgress
import tn.villaflow.app.domain.PrepRights
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PrepZone
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.domain.closeSummary
import tn.villaflow.app.domain.progress
import tn.villaflow.app.domain.zones
import tn.villaflow.app.ui.SubmitViewModel

/**
 * A change shown before the server confirms it. It stays until the server sends a newer version of the
 * task, and goes at once if the server refuses: the screen never claims what was not saved.
 */
private data class Shown(val task: PrepTask, val baseVersion: Int, val sending: Boolean)

data class PrepScreenState(
    val loaded: Boolean = false,
    val session: PrepSession? = null,
    /** In order, with the changes being sent already applied. */
    val tasks: List<PrepTask> = emptyList(),
    /** Tasks whose change the server has not confirmed yet. */
    val sending: Set<String> = emptySet(),
    val rights: PrepRights = PrepRights(Role.OWNER),
    val today: LocalDate = LocalDate.MIN,
    val error: AppError? = null
) {
    val zones: List<PrepZone> get() = tasks.zones()
    val progress: PrepProgress get() = tasks.progress()
    val flagged: List<PrepTask> get() = tasks.filter { it.isFlagged }
    val summary: CloseSummary get() = tasks.closeSummary()

    /** Ticking, flagging and notes: the manager, on a preparation still in progress. */
    val canTick: Boolean get() = rights.canTick && session?.isOpen == true
    val canAdd: Boolean get() = rights.canAddTask && session?.isOpen == true
}

/**
 * One preparation: its board and each of its rooms. Opened by its id, by the id of one of its tasks (from a
 * notification), or with neither for the one in progress.
 */
@HiltViewModel
class PrepSessionViewModel @Inject constructor(
    handle: SavedStateHandle,
    villa: CurrentVilla,
    private val sync: Synchronizer,
    private val repository: PreparationRepository,
    session: SessionStore,
    clock: Clock
) : SubmitViewModel() {
    private val askedSession: String? = handle["sessionId"]
    private val askedTask: String? = handle["taskId"]

    /** The room, for the screen of one room. */
    val zone: String? = handle["zone"]

    private val shown = MutableStateFlow<Map<String, Shown>>(emptyMap())
    private val error = MutableStateFlow<AppError?>(null)
    private val rights = PrepRights(session.me?.role ?: Role.OWNER)
    private val today = LocalDate.now(clock)

    private val mutableState = MutableStateFlow(PrepScreenState(rights = rights, today = today))
    val state: StateFlow<PrepScreenState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(villa.data, shown, error) { data, shown, error -> Triple(data, shown, error) }
                .collect { (data, changes, error) ->
                    if (data == null) return@collect
                    val prep = data.prep
                    val current = sessionOf(prep)
                    val server = current?.let { prep.tasksOf(it.id) }.orEmpty()
                    // The server's newer version replaces what was shown.
                    val confirmed = changes.filter { (id, change) ->
                        val now = server.firstOrNull { it.id == id }
                        now == null || now.version > change.baseVersion
                    }.keys
                    if (confirmed.isNotEmpty()) shown.update { it - confirmed }
                    val live = changes - confirmed
                    mutableState.value = PrepScreenState(
                        loaded = true,
                        session = current,
                        tasks = server.map { live[it.id]?.task ?: it },
                        sending = live.filterValues { it.sending }.keys,
                        rights = rights,
                        today = today,
                        error = error
                    )
                }
        }
    }

    private fun sessionOf(prep: PrepData): PrepSession? {
        val id = askedSession ?: askedTask?.let { prep.task(it)?.sessionId }
        return if (id != null) {
            prep.session(id)
        } else if (askedTask == null) {
            prep.open
        } else {
            null
        }
    }

    /** One gesture: to do becomes done, done or not applicable goes back to do. */
    fun toggle(task: PrepTask) {
        val next = if (task.state == TaskState.TODO) TaskState.DONE else TaskState.TODO
        change(task, task.copy(state = next, naReason = null)) { repository.setState(task, next, null) }
    }

    fun notApplicable(task: PrepTask, reason: String) =
        change(task, task.copy(state = TaskState.NOT_APPLICABLE, naReason = reason.trim().ifEmpty { null })) {
            repository.setState(task, TaskState.NOT_APPLICABLE, reason)
        }

    fun flag(task: PrepTask, reason: FlagReason?) =
        change(task, task.copy(flag = reason)) { repository.flag(task, reason) }

    fun note(task: PrepTask, note: String) =
        change(task, task.copy(note = note.trim().ifEmpty { null })) { repository.setNote(task, note) }

    fun addTask(zone: String, title: String, isRequired: Boolean) {
        val current = state.value.session ?: return
        if (title.isBlank()) return reject(AppError.TITLE_REQUIRED)
        if (zone.isBlank()) return reject(AppError.ZONE_REQUIRED)
        val operationId = UUID.randomUUID().toString()
        send {
            try {
                repository.addTask(current.id, zone, title, isRequired, operationId)
            } finally {
                sync.refresh()
            }
        }
    }

    fun close() = sessionAction { repository.close(it) }

    fun reopen() = sessionAction { repository.reopen(it) }

    fun forgetError() {
        error.value = null
        reset()
    }

    private fun sessionAction(block: suspend (PrepSession) -> Unit) {
        val current = state.value.session ?: return
        send {
            try {
                block(current)
            } finally {
                sync.refresh()
            }
        }
    }

    private fun change(task: PrepTask, result: PrepTask, block: suspend () -> Unit) {
        if (task.id in state.value.sending) return
        error.value = null
        shown.update { it + (task.id to Shown(result, task.version, sending = true)) }
        viewModelScope.launch {
            try {
                block()
                // Saved: it stays shown until the next reading brings the server's version.
                shown.update { all ->
                    all[task.id]?.let { all + (task.id to it.copy(sending = false)) } ?: all
                }
            } catch (e: AppException) {
                shown.update { it - task.id }
                error.value = e.error
            }
            sync.refresh()
        }
    }
}

/** Starting a preparation, or changing its title, check-in and note. */
@HiltViewModel
class PrepFormViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    private val repository: PreparationRepository,
    private val session: SessionStore,
    clock: Clock
) : SubmitViewModel() {
    private val sessionId: String? = handle["sessionId"]
    private val operationId = handle.get<String>("operationId") ?: UUID.randomUUID().toString().also {
        handle["operationId"] = it
    }
    val today: LocalDate = LocalDate.now(clock)
    val isNew: Boolean get() = sessionId == null

    private val mutableForm = MutableStateFlow<PrepForm?>(null)
    val form: StateFlow<PrepForm?> = mutableForm.asStateFlow()

    /** The preparation that was started, once it is. */
    var startedId: String? = null
        private set

    init {
        viewModelScope.launch {
            val data = sync.villa()
            val saved = sessionId?.let { data.prep.session(it) }
            mutableForm.value = saved?.let { PrepForm.of(it) }
                ?: PrepForm()
        }
    }

    private var prefilled = false

    /** Once, on a new preparation: the member can then change or clear it. */
    fun prefill(title: String) {
        if (prefilled || !isNew) return
        prefilled = true
        mutableForm.update { form -> form?.takeIf { it.title.isEmpty() }?.copy(title = title) ?: form }
    }

    fun edit(change: (PrepForm) -> PrepForm) {
        mutableForm.update { it?.let(change) }
        reset()
    }

    fun save() {
        val form = form.value ?: return
        form.error(today)?.let { return reject(it) }
        val villaId = session.villa?.id ?: return reject(AppError.NOT_A_MEMBER)
        send {
            try {
                if (sessionId == null) {
                    startedId = repository.start(villaId, form, operationId).id
                } else {
                    val saved =
                        villa.now()?.prep?.session(sessionId) ?: throw AppException(AppError.NOT_FOUND)
                    repository.update(saved, form)
                }
            } finally {
                sync.refresh()
            }
        }
    }
}
