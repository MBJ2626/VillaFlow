package tn.villaflow.app.domain

import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Every function throws [AppException] when it fails. */
interface AuthRepository {
    /** Null while the stored session is being read. */
    val signedIn: Flow<Boolean?>

    suspend fun signIn(email: String, password: String)

    /** Forgets the session on this phone, even offline. */
    suspend fun signOut()
}

/** Every function throws [AppException] when it fails. Operation ids make a retry harmless. */
interface VillaRepository {
    suspend fun myName(): String

    suspend fun saveMyName(name: String)

    /** The villa of the signed-in person and their own membership, or null before onboarding. */
    suspend fun myVilla(): Pair<Villa, Member>?

    suspend fun receivedInvitations(): List<ReceivedInvitation>

    suspend fun createVilla(name: String, address: String?, operationId: String)

    suspend fun openCashbox(villaId: String, amount: BigDecimal, date: LocalDate, operationId: String)

    suspend fun invite(villaId: String, email: String)

    suspend fun acceptInvitation(invitationId: String)

    suspend fun removeManager(villaId: String, userId: String)

    suspend fun updateVilla(villa: Villa)
}

/** Every function throws [AppException] when it fails. */
interface ExpenseRepository {
    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun create(villaId: String, content: ExpenseContent, operationId: String): SavedExpense

    /** Sends only what differs from [saved]. Fails with VERSION_CONFLICT if someone else was faster. */
    suspend fun update(saved: SavedExpense, content: ExpenseContent): SavedExpense

    suspend fun void(id: String, reason: String)
}

/** Every function throws [AppException] when it fails. Online only, like every change. */
interface StockRepository {
    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun create(
        villaId: String,
        content: StockItemContent,
        quantity: BigDecimal,
        operationId: String
    ): StockItem

    /** Sends only what differs from [saved]. Fails with VERSION_CONFLICT if someone else was faster. */
    suspend fun update(saved: StockItem, content: StockItemContent): StockItem

    suspend fun archive(saved: StockItem): StockItem

    /** Sending the same [StockMovementForm.operationId] again records nothing new. */
    suspend fun record(form: StockMovementForm)

    /** A quick inventory; sending the same [StockCountForm.operationId] again changes nothing. */
    suspend fun count(villaId: String, form: StockCountForm)

    /** Undoes [movementId] with the opposite movement, dated today. */
    suspend fun reverse(movementId: String, reason: String, operationId: String)

    /**
     * One expense, paid once like any other, and the products it brought. The [operationId] keys both:
     * sent again, the server returns the expense and adds nothing.
     */
    suspend fun purchase(
        villaId: String,
        content: ExpenseContent,
        lines: List<PurchaseLine>,
        operationId: String,
        settles: List<SettledLine> = emptyList()
    ): SavedExpense

    /** Products bought with an expense already entered. No money moves. */
    suspend fun receive(form: StockReceptionForm)

    /** Sending the same [ShoppingForm.operationId] again adds nothing. */
    suspend fun addShopping(villaId: String, form: ShoppingForm)

    /** Online only. Fails with VERSION_CONFLICT if someone else changed the line first. */
    suspend fun setShoppingState(line: ShoppingItem, state: ShoppingState)

    /** Online only. [wanted] blank clears the quantity. */
    suspend fun updateShopping(line: ShoppingItem, wanted: String, priority: ShoppingPriority)
}

/** Every function throws [AppException] when it fails. */
interface CommentRepository {
    /** With a [commentId] already known, the server adds nothing. */
    suspend fun addComment(villaId: String, operation: OperationRef, commentId: String, body: String)

    /** Fails with COMMENT_LOCKED after a quarter of an hour. */
    suspend fun editComment(commentId: String, body: String)
}

/** Every function throws [AppException] when it fails. */
interface CashRepository {
    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun create(villaId: String, content: MovementContent, operationId: String): CashMovement

    /** Only the date and the note can change. */
    suspend fun update(saved: CashMovement, content: MovementContent): CashMovement

    suspend fun void(id: String, reason: String)
}

/** Every function throws [AppException] when it fails. */
interface AdvanceRepository {
    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun create(
        villaId: String,
        content: ReimbursementContent,
        parts: Map<String, BigDecimal>,
        operationId: String
    ): Reimbursement

    /** Only the date, the payment method and the note can change. */
    suspend fun update(saved: Reimbursement, content: ReimbursementContent): Reimbursement

    suspend fun void(id: String, reason: String)
}

interface CategoryRepository {
    suspend fun add(villaId: String, category: Category)

    suspend fun update(category: Category)
}

/** The private bucket. */
interface ReceiptStorage {
    /** Harmless when repeated: the receipt id names both the file and its row. */
    suspend fun upload(villaId: String, operation: OperationRef, receipt: DraftReceipt, bytes: ByteArray)

    /** The same for a photo of a preparation task. Manager only, while the preparation is in progress. */
    suspend fun uploadTaskPhoto(villaId: String, taskId: String, photo: DraftReceipt, bytes: ByteArray)

    /** A link that stops working after an hour. */
    suspend fun link(receipt: Receipt): String
}

/**
 * Saves a new expense once, whatever happened before. When an earlier answer was lost and the form has
 * changed since, the server still holds the first version: it is corrected instead of duplicated. Past
 * that first version, someone has already changed it: what they did stays.
 */
suspend fun ExpenseRepository.saveNew(
    villaId: String,
    content: ExpenseContent,
    operationId: String
): SavedExpense {
    val saved = create(villaId, content, operationId)
    return if (saved.content == content || saved.version > 1) saved else update(saved, content)
}

/**
 * Same promise for a cash movement. The server never changes an amount: when an earlier answer was lost
 * and the amount differs since, nothing is added and SAVED_DIFFERENTLY says so.
 */
suspend fun CashRepository.saveNew(
    villaId: String,
    content: MovementContent,
    operationId: String
): CashMovement {
    val saved = create(villaId, content, operationId)
    if (saved.content == content || saved.version > 1) return saved
    if (saved.content.copy(date = content.date, note = content.note) != content) {
        throw AppException(AppError.SAVED_DIFFERENTLY)
    }
    return update(saved, content)
}

/** Same promise for a reimbursement, whose source and parts cannot change either. */
suspend fun AdvanceRepository.saveNew(
    villaId: String,
    content: ReimbursementContent,
    parts: Map<String, BigDecimal>,
    operationId: String
): Reimbursement {
    val saved = create(villaId, content, parts, operationId)
    if (saved.version > 1) return saved
    val sameMoney =
        saved.content.amount == content.amount &&
            saved.content.source == content.source &&
            saved.parts.associate { it.advanceId to it.amount } == parts
    if (!sameMoney) throw AppException(AppError.SAVED_DIFFERENTLY)
    return if (saved.content == content) saved else update(saved, content)
}

/** The receipts kept on this phone: drafts being typed, and copies of those already seen. */
interface ReceiptFiles {
    /** Copies a photo, smaller and upright, or a PDF. Fails with FILE_UNREADABLE or FILE_TOO_LARGE. */
    suspend fun import(uri: String): DraftReceipt

    /** A new address the camera app may write one picture to, for [import]. */
    fun newPhoto(): String

    fun draft(receipt: DraftReceipt): File

    fun discard(receipt: DraftReceipt)

    /** Moves the receipts of a waiting operation where Android never cleans. */
    fun keep(receipts: List<DraftReceipt>)

    /** Downloads the receipt the first time, then opens the copy. */
    suspend fun open(receipt: Receipt): File
}

enum class UploadState { WAITING, SENDING, FAILED }

data class PendingReceipt(val receipt: DraftReceipt, val state: UploadState)

/** Sends receipts in the background, even when the app is closed or the network comes and goes. */
interface ReceiptQueue {
    fun add(villaId: String, operation: OperationRef, receipts: List<DraftReceipt>)

    /** Photos of a preparation task. [pending] follows them by the task's id. */
    fun addTaskPhotos(villaId: String, taskId: String, photos: List<DraftReceipt>)

    /** What has not reached the server yet. */
    fun pending(operationId: String): Flow<List<PendingReceipt>>

    fun retry(operationId: String)
}
