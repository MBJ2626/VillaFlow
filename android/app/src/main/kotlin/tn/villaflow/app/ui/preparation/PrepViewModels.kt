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
import tn.villaflow.app.domain.PrepPoints
import tn.villaflow.app.domain.PrepProgress
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PrepZone
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.ShoppingTarget
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.closeSummary
import tn.villaflow.app.domain.points
import tn.villaflow.app.domain.progress
import tn.villaflow.app.domain.shoppingTarget
import tn.villaflow.app.domain.zones
import tn.villaflow.app.ui.SubmitViewModel

/**
 * A change shown before the server confirms it. It stays until the server sends a newer version of the
 * task, and goes at once if the server refuses: the screen never claims what was not saved.
 */
private data class Shown(val task: PrepTask, val baseVersion: Int, val sending: Boolean)

/**
 * The answer to "Ajouter aux achats" on a task: its product is now on the shopping list, either [added] by
 * this tap or found there already ([lineId]).
 */
data class Shopped(val taskId: String, val itemId: String, val lineId: String?, val added: Boolean)

private data class Seen(
    val data: VillaData?,
    val shown: Map<String, Shown>,
    val error: AppError?,
    val shopped: Shopped?,
    val shopping: String?
)

data class PrepScreenState(
    val loaded: Boolean = false,
    val session: PrepSession? = null,
    /** In order, with the changes being sent already applied. */
    val tasks: List<PrepTask> = emptyList(),
    /** Tasks whose change the server has not confirmed yet. */
    val sending: Set<String> = emptySet(),
    val today: LocalDate = LocalDate.MIN,
    val error: AppError? = null,
    /** For the level of the products the tasks point to. */
    val stock: StockData = StockData(),
    val shopped: Shopped? = null,
    /** A product being put on the shopping list: its button waits. */
    val shopping: String? = null,
    /** Names of the members, by id, for who dealt with a point. */
    val names: Map<String, String> = emptyMap()
) {
    val zones: List<PrepZone> get() = tasks.zones()
    val progress: PrepProgress get() = tasks.progress()
    val flagged: List<PrepTask> get() = tasks.filter { it.isFlagged }
    val points: PrepPoints get() = tasks.points()
    val summary: CloseSummary get() = tasks.closeSummary()

    /** Both members tick, flag and write notes (audit choice 3B, 19/12/2026), while the preparation is open. */
    val canTick: Boolean get() = session?.isOpen == true
    val canAdd: Boolean get() = session?.isOpen == true

    /** A point is dealt with during the preparation or after its closing (choice 1A, 19/12/2026). */
    val canResolve: Boolean get() = session != null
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
    private val members: SessionStore,
    private val stock: StockRepository,
    private val clock: Clock
) : SubmitViewModel() {
    private val askedSession: String? = handle["sessionId"]
    private val askedTask: String? = handle["taskId"]

    /** The room, for the screen of one room. */
    val zone: String? = handle["zone"]

    private val shown = MutableStateFlow<Map<String, Shown>>(emptyMap())
    private val error = MutableStateFlow<AppError?>(null)
    private val shopped = MutableStateFlow<Shopped?>(null)
    private val shopping = MutableStateFlow<String?>(null)
    private val today = LocalDate.now(clock)

    private val mutableState = MutableStateFlow(PrepScreenState(today = today))
    val state: StateFlow<PrepScreenState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(villa.data, shown, error, shopped, shopping) { data, shown, error, shopped, shopping ->
                Seen(data, shown, error, shopped, shopping)
            }
                .collect { (data, changes, error, shoppedNow, shoppingNow) ->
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
                        today = today,
                        error = error,
                        stock = data.stock,
                        shopped = shoppedNow,
                        shopping = shoppingNow,
                        names = data.overview.members.associate { it.userId to it.name }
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

    /** "Correction traitée": the point leaves "À traiter" and stays, dealt with. */
    fun resolve(task: PrepTask) {
        if (!task.isFlagged) return
        change(task, task.resolvedNow(members.me?.userId, clock.instant())) { repository.resolve(task) }
    }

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

    /**
     * Puts the task's product on the shopping list, or finds the line already there: the server keeps one
     * open line per product. Never an expense nor a stock movement.
     */
    fun addToShopping(task: PrepTask) {
        val itemId = task.stockItemId ?: return
        val villaId = members.villa?.id ?: return
        if (shopping.value != null) return
        error.value = null
        when (val target = state.value.stock.shoppingTarget(itemId, UUID.randomUUID().toString())) {
            null -> return
            is ShoppingTarget.Existing ->
                shopped.value =
                    Shopped(task.id, itemId, target.line.id, added = false)
            is ShoppingTarget.New -> viewModelScope.launch {
                shopping.value = task.id
                try {
                    stock.addShopping(villaId, target.form)
                    shopped.value = Shopped(task.id, itemId, null, added = true)
                } catch (e: AppException) {
                    if (e.error == AppError.ALREADY_LISTED) {
                        // The other phone listed it a moment ago: open that line.
                        sync.refresh()
                        val line = (
                            state.value.stock.shoppingTarget(
                                itemId,
                                ""
                            ) as? ShoppingTarget.Existing
                            )?.line
                        shopped.value = Shopped(task.id, itemId, line?.id, added = false)
                    } else {
                        error.value = e.error
                    }
                } finally {
                    shopping.value = null
                }
                sync.refresh()
            }
        }
    }

    /** Closes the answer; the member may also mark the task "à traiter" because the product is missing. */
    fun forgetShopped(flagMissing: Boolean) {
        val answer = shopped.value ?: return
        shopped.value = null
        val task = state.value.tasks.firstOrNull { it.id == answer.taskId } ?: return
        if (flagMissing && state.value.canTick && task.flag != FlagReason.MISSING_PRODUCT) {
            flag(task, FlagReason.MISSING_PRODUCT)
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
