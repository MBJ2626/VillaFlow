package tn.villaflow.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The names are the server's types in upper case. In the order of the settings screen. */
enum class NotificationType {
    EXPENSE_CREATED,
    ADVANCE_CREATED,
    REIMBURSEMENT_CREATED,
    TOP_UP_CREATED,
    CASH_LOW,
    COMMENT_ADDED,
    MONTHLY_REPORT,

    /** A product became low or ran out (spec Stocks section 7). */
    STOCK_LOW,

    /** The manager marked the villa ready for the arrival (docs/PREPARATION.md). */
    PREP_READY,

    /** The manager flagged a task "à traiter". */
    PREP_FLAGGED;

    companion object {
        /** Null for a type that this version of the app does not know. */
        fun of(code: String?) = entries.firstOrNull { it.name.equals(code, ignoreCase = true) }
    }
}

data class Notification(
    val id: String,
    val type: NotificationType?,
    val title: String,
    val body: String,
    val operation: OperationRef?,
    val createdAt: Instant,
    val isRead: Boolean,
    /** The stock product it is about. */
    val productId: String? = null,
    /** The preparation, or the task, it is about. */
    val prep: PrepRef? = null
) {
    val subject: NotificationSubject?
        get() = subjectOf(type, operation, createdAt.villaDay(), productId, prep)
}

/** A preparation, or one of its tasks: a tap opens the preparation either way. */
data class PrepRef(val sessionId: String?, val taskId: String?)

fun prepOf(type: String?, id: String?): PrepRef? = when {
    id == null -> null
    type == "prep_session" -> PrepRef(id, null)
    type == "prep_task" -> PrepRef(null, id)
    else -> null
}

/** What a tap opens. */
sealed interface NotificationSubject {
    data class OfOperation(val operation: OperationRef) : NotificationSubject

    data object OfCashbox : NotificationSubject

    /** Several products became low or ran out at once, after a quick inventory. */
    data object OfRestock : NotificationSubject

    data class OfProduct(val itemId: String) : NotificationSubject

    data class OfMonth(val month: YearMonth) : NotificationSubject

    data class OfPreparation(val prep: PrepRef) : NotificationSubject
}

/** The monthly report is announced on the first day of the month that follows. */
fun subjectOf(
    type: NotificationType?,
    operation: OperationRef?,
    announcedOn: LocalDate,
    productId: String? = null,
    prep: PrepRef? = null
) = when {
    operation != null -> NotificationSubject.OfOperation(operation)
    productId != null -> NotificationSubject.OfProduct(productId)
    prep != null -> NotificationSubject.OfPreparation(prep)
    type == NotificationType.CASH_LOW -> NotificationSubject.OfCashbox
    type == NotificationType.STOCK_LOW -> NotificationSubject.OfRestock
    type == NotificationType.MONTHLY_REPORT ->
        NotificationSubject.OfMonth(YearMonth.from(announcedOn).minusMonths(1))
    else -> null
}

private fun Instant.villaDay(): LocalDate = atZone(ZoneId.of("Africa/Tunis")).toLocalDate()

/** Every function throws [AppException] when it fails. */
interface NotificationRepository {
    suspend fun markRead(id: String)

    /** Those received since [upTo] was on screen stay unread. */
    suspend fun markAllRead(villaId: String, upTo: Instant)

    /** The types this person turned off. */
    suspend fun disabledTypes(villaId: String): Set<NotificationType>

    suspend fun setEnabled(villaId: String, userId: String, type: NotificationType, enabled: Boolean)
}

/** What Firebase knows of this phone. Does nothing in a build without Firebase. */
interface PushTokens {
    val isAvailable: Boolean

    /** Throws when Firebase cannot be reached. */
    suspend fun current(): String

    /** After this, nothing arrives on this phone any more. */
    suspend fun forget()
}

/** Throws [AppException] when it fails. */
interface DeviceRepository {
    /** The phone now belongs to the signed-in person, and to nobody else. */
    suspend fun register(token: String)
}
