package tn.villaflow.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** "Préparer la villa" (docs/PREPARATION.md): the checklist the manager goes through before an arrival. */
enum class PrepState(val code: String) { IN_PROGRESS("in_progress"), READY("ready") }

/** No "in progress": a task is to do, done, or does not apply this time. */
enum class TaskState(val code: String) { TODO("todo"), DONE("done"), NOT_APPLICABLE("not_applicable") }

/** Why a task is flagged "à traiter". */
enum class FlagReason(val code: String) {
    MISSING_PRODUCT("missing_product"),
    REPAIR("repair"),
    INTERVENTION("intervention"),
    OTHER("other")
}

data class PrepSession(
    val id: String,
    val title: String,
    /** The only deadline: the arrival of the new tenant. */
    val checkinDate: LocalDate,
    val checkinTime: LocalTime?,
    val note: String?,
    val state: PrepState,
    val closedAt: Instant?,
    val version: Int,
    val createdAt: Instant,
    /** When the tenant leaves: optional, never before the check-in, and no deadline for the tasks. */
    val checkoutDate: LocalDate? = null,
    val checkoutTime: LocalTime? = null
) {
    val isOpen: Boolean get() = state == PrepState.IN_PROGRESS
}

data class PrepTask(
    val id: String,
    val sessionId: String,
    val zone: String,
    val zoneOrder: Int,
    val sortOrder: Int,
    val title: String,
    val help: String?,
    val isRequired: Boolean,
    val state: TaskState,
    val naReason: String?,
    val flag: FlagReason?,
    val note: String?,
    val version: Int,
    /** The product of the stock this task is about, copied from the checklist at the start. */
    val stockItemId: String? = null,
    /** A point dealt with ("Correction traitée") keeps its reason, who dealt with it and when. */
    val resolved: FlagReason? = null,
    val resolvedAt: Instant? = null,
    val resolvedBy: String? = null
) {
    val isFlagged: Boolean get() = flag != null

    val isResolved: Boolean get() = !isFlagged && resolved != null

    /** What the phone shows until the server answers: the point moves to "Traités", nothing is lost. */
    fun resolvedNow(by: String?, at: Instant): PrepTask =
        if (flag == null) this else copy(flag = null, resolved = flag, resolvedAt = at, resolvedBy = by)
}

/** The points of a preparation: those still to deal with, and those dealt with, the latest first. */
data class PrepPoints(val toDeal: List<PrepTask>, val dealt: List<PrepTask>)

fun List<PrepTask>.points(): PrepPoints = PrepPoints(
    toDeal = ordered().filter { it.isFlagged },
    dealt = filter { it.isResolved }.sortedByDescending { it.resolvedAt }
)

/** What the server holds of the preparations of the villa. */
data class PrepData(
    val sessions: List<PrepSession> = emptyList(),
    val tasks: List<PrepTask> = emptyList(),
    /** The villa's checklist, deactivated items included. */
    val checklist: List<PrepChecklistItem> = emptyList()
) {
    /** At most one: the server refuses a second. */
    val open: PrepSession? get() = sessions.firstOrNull { it.isOpen }

    /** Closed ones, the latest arrival first. */
    val past: List<PrepSession>
        get() = sessions.filterNot { it.isOpen }.sortedWith(
            compareByDescending<PrepSession> { it.checkinDate }.thenByDescending { it.createdAt }
        )

    fun session(id: String): PrepSession? = sessions.firstOrNull { it.id == id }

    fun task(id: String): PrepTask? = tasks.firstOrNull { it.id == id }

    /** In the order of the villa: room by room, then task by task. */
    fun tasksOf(sessionId: String): List<PrepTask> = tasks.filter { it.sessionId == sessionId }.ordered()
}

fun List<PrepTask>.ordered(): List<PrepTask> = sortedWith(
    compareBy({
        it.zoneOrder
    }, { it.sortOrder }, { it.title })
)

/**
 * Required tasks done over required tasks that apply. "Non applicable" leaves both counts; optional tasks
 * never count, so that they cannot hold the villa back.
 */
data class PrepProgress(val done: Int, val total: Int) {
    /** Null when no required task applies: there is nothing to measure. */
    val fraction: Float? get() = if (total == 0) null else done.toFloat() / total

    val isComplete: Boolean get() = done == total
}

fun List<PrepTask>.progress(): PrepProgress {
    val counted = filter { it.isRequired && it.state != TaskState.NOT_APPLICABLE }
    return PrepProgress(counted.count { it.state == TaskState.DONE }, counted.size)
}

/** One room of the villa and its tasks, in order. */
data class PrepZone(val name: String, val tasks: List<PrepTask>) {
    val progress: PrepProgress get() = tasks.progress()

    /** Every task still to do, optional ones included. */
    val remaining: Int get() = tasks.count { it.state == TaskState.TODO }

    val flagged: Int get() = tasks.count { it.isFlagged }
}

fun List<PrepTask>.zones(): List<PrepZone> = ordered()
    .groupBy { it.zone }
    .map { (name, tasks) -> PrepZone(name, tasks) }

/** What a member reads before marking the villa ready. */
data class CloseSummary(
    val requiredDone: Int,
    val requiredLeft: Int,
    val optionalLeft: Int,
    val flagged: Int
) {
    /** Flagged tasks never block: the other member is told how many remain. */
    val canClose: Boolean get() = requiredLeft == 0
}

fun List<PrepTask>.closeSummary() = CloseSummary(
    requiredDone = count { it.isRequired && it.state == TaskState.DONE },
    requiredLeft = count { it.isRequired && it.state == TaskState.TODO },
    optionalLeft = count { !it.isRequired && it.state == TaskState.TODO },
    flagged = count { it.isFlagged }
)

/** Negative once the arrival is past. */
fun PrepSession.daysUntilCheckin(today: LocalDate): Long = ChronoUnit.DAYS.between(today, checkinDate)

/**
 * The new preparation, or the one being changed. The check-in is required and never in the past. The
 * check-out is optional; when given, it comes after the check-in, and its time needs its date.
 */
data class PrepForm(
    val title: String = "",
    val checkinDate: LocalDate? = null,
    val checkinTime: LocalTime? = null,
    val note: String = "",
    val checkoutDate: LocalDate? = null,
    val checkoutTime: LocalTime? = null
) {
    fun error(today: LocalDate): AppError? = when {
        checkinDate == null -> AppError.CHECKIN_DATE_REQUIRED
        checkinDate.isBefore(today) -> AppError.CHECKIN_DATE_PAST
        checkoutTime != null && checkoutDate == null -> AppError.CHECKOUT_DATE_REQUIRED
        checkoutDate != null && leavesBeforeArriving(checkinDate) -> AppError.CHECKOUT_BEFORE_CHECKIN
        else -> null
    }

    private fun leavesBeforeArriving(checkin: LocalDate): Boolean {
        val checkout = checkoutDate ?: return false
        if (checkout != checkin) return checkout.isBefore(checkin)
        return checkinTime != null && checkoutTime != null && !checkoutTime.isAfter(checkinTime)
    }

    companion object {
        fun of(session: PrepSession) = PrepForm(
            session.title,
            session.checkinDate,
            session.checkinTime,
            session.note.orEmpty(),
            session.checkoutDate,
            session.checkoutTime
        )
    }
}

/**
 * The one line a preparation leaves in the shared history (decision of Benja, 18/12/2026): "Villa prête",
 * and its reopening if that happens. Ticks, flags and notes stay in the preparation itself.
 */
enum class PrepChangeAction(val code: String) {
    CLOSE("close"),
    REOPEN("reopen")
}

data class PrepChange(
    val id: String,
    val sessionId: String,
    val action: PrepChangeAction,
    val author: String,
    val at: Instant
)

/**
 * One task of the villa's checklist, the model each new preparation copies. Never deleted: deactivated.
 * A change only reaches the preparations started after it.
 */
data class PrepChecklistItem(
    val id: String,
    val zone: String,
    val zoneOrder: Int,
    val sortOrder: Int,
    val title: String,
    val help: String?,
    val isRequired: Boolean,
    val stockItemId: String?,
    val isActive: Boolean,
    val version: Int
)

/** A room of the checklist and its active tasks, in order. */
data class ChecklistZone(val name: String, val items: List<PrepChecklistItem>)

fun List<PrepChecklistItem>.activeZones(): List<ChecklistZone> = filter { it.isActive }
    .sortedWith(compareBy({ it.zoneOrder }, { it.sortOrder }, { it.title }))
    .groupBy { it.zone }
    .map { (name, items) -> ChecklistZone(name, items) }

/** Adding or changing a task of the checklist. */
data class ChecklistForm(
    val zone: String = "",
    val title: String = "",
    val isRequired: Boolean = true,
    val stockItemId: String? = null
) {
    fun error(): AppError? = when {
        title.isBlank() -> AppError.TITLE_REQUIRED
        zone.isBlank() -> AppError.ZONE_REQUIRED
        else -> null
    }

    companion object {
        fun of(item: PrepChecklistItem) =
            ChecklistForm(item.zone, item.title, item.isRequired, item.stockItemId)
    }
}

enum class MoveDirection(val step: Int) { UP(-1), DOWN(1) }

/** Every function throws [AppException] when it fails. Online only: ticking needs the network. */
interface PreparationRepository {
    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun start(villaId: String, form: PrepForm, operationId: String): PrepSession

    suspend fun update(session: PrepSession, form: PrepForm)

    suspend fun addTask(
        sessionId: String,
        zone: String,
        title: String,
        isRequired: Boolean,
        operationId: String
    )

    /** Manager only. Fails with VERSION_CONFLICT if someone else changed the task first. */
    suspend fun setState(task: PrepTask, state: TaskState, naReason: String?)

    /** Either member. Changing the reason of a point, or raising one; never called without a reason. */
    suspend fun flag(task: PrepTask, reason: FlagReason?)

    /** Either member, also once the preparation is closed: the point is dealt with and kept. */
    suspend fun resolve(task: PrepTask)

    /** Manager only. Blank clears the note. */
    suspend fun setNote(task: PrepTask, note: String)

    /** Manager only. Fails with REQUIRED_TASKS_LEFT while a required task is to do. */
    suspend fun close(session: PrepSession)

    /** Manager only. */
    suspend fun reopen(session: PrepSession)

    /** Both members. With an [operationId] already known, the server adds nothing. */
    suspend fun addChecklistItem(villaId: String, form: ChecklistForm, operationId: String)

    suspend fun updateChecklistItem(item: PrepChecklistItem, form: ChecklistForm)

    suspend fun deactivateChecklistItem(item: PrepChecklistItem)

    /** Inside its room; at the top or the bottom nothing changes. */
    suspend fun moveChecklistItem(item: PrepChecklistItem, direction: MoveDirection)

    suspend fun moveChecklistZone(villaId: String, zone: String, direction: MoveDirection)

    /** Every active task of the room takes the new name. Fails with ZONE_EXISTS for another room's name. */
    suspend fun renameChecklistZone(villaId: String, zone: String, name: String)

    /** Every active task of the room leaves the checklist, deactivated; started preparations keep theirs. */
    suspend fun deactivateChecklistZone(villaId: String, zone: String)
}
