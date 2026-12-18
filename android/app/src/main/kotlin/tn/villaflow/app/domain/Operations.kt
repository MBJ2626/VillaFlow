package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable

/** The names are the server's entity types in upper case. */
@Serializable
enum class OperationType { EXPENSE, CASHBOX_TRANSACTION, REIMBURSEMENT }

/** What receipts, comments and history are attached to. */
data class OperationRef(val type: OperationType, val id: String)

data class Receipt(val id: String, val fileName: String, val mimeType: String, val path: String)

/** How long its author can correct a comment. The server checks it too. */
private val COMMENT_CORRECTION = Duration.ofMinutes(15)

data class Comment(
    val id: String,
    val body: String,
    val authorId: String,
    val authorName: String,
    val createdAt: Instant,
    val isEdited: Boolean = false
) {
    fun canBeEditedBy(userId: String?, now: Instant) =
        authorId == userId && now < createdAt + COMMENT_CORRECTION
}

enum class ChangeAction { CREATE, UPDATE, VOID }

enum class OperationField {
    AMOUNT,
    TITLE,
    CATEGORY,
    DATE,
    SOURCE,
    SUPPLIER,
    PAYMENT_METHOD,
    DESCRIPTION,
    NOTE,

    /** The products a purchase brings into the stock. */
    STOCK
}

/** Raw server values: the interface knows how to show each field. */
data class FieldChange(val field: OperationField, val old: String?, val new: String?)

data class Change(
    val action: ChangeAction,
    val actorName: String,
    val at: Instant,
    val fields: List<FieldChange>,
    val reason: String?,
    /** What was entered first. Only known for a creation. */
    val amount: BigDecimal? = null
)

/** Who cancelled, and when. Null while the operation is active. */
fun List<Change>.voiding(): Voiding? =
    firstOrNull { it.action == ChangeAction.VOID }?.let { Voiding(it.reason.orEmpty(), it.actorName, it.at) }
