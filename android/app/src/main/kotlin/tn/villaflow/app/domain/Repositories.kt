package tn.villaflow.app.domain

import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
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

    suspend fun overview(villaId: String): VillaOverview

    suspend fun createVilla(name: String, address: String?, operationId: String)

    suspend fun openCashbox(villaId: String, amount: BigDecimal, date: LocalDate, operationId: String)

    suspend fun invite(villaId: String, email: String)

    suspend fun acceptInvitation(invitationId: String)

    suspend fun removeManager(villaId: String, userId: String)

    suspend fun updateVilla(villa: Villa)
}

/** Title, supplier and category of a past expense, to fill the next one faster. */
data class RecentExpense(
    val title: String,
    val supplier: String?,
    val categoryId: String,
    val authorId: String
)

/** Every function throws [AppException] when it fails. */
interface ExpenseRepository {
    /** Latest first. Null means every month. */
    suspend fun expenses(villaId: String, month: YearMonth?): List<Expense>

    suspend fun expense(id: String): Expense

    suspend fun recent(villaId: String): List<RecentExpense>

    suspend fun cashBalance(villaId: String): BigDecimal

    /** With an [operationId] already known, the server returns what it holds and creates nothing. */
    suspend fun create(villaId: String, content: ExpenseContent, operationId: String): SavedExpense

    /** Sends only what differs from [saved]. Fails with VERSION_CONFLICT if someone else was faster. */
    suspend fun update(saved: SavedExpense, content: ExpenseContent): SavedExpense

    suspend fun void(id: String, reason: String)

    suspend fun receipts(expenseId: String): List<Receipt>

    /** Latest first. */
    suspend fun history(expenseId: String): List<Change>

    /** Oldest first. */
    suspend fun comments(expenseId: String): List<Comment>

    suspend fun addComment(villaId: String, expenseId: String, commentId: String, body: String)
}

interface CategoryRepository {
    /** In display order, deactivated ones included: old expenses still use them. */
    suspend fun categories(villaId: String): List<Category>

    suspend fun add(villaId: String, category: Category)

    suspend fun update(category: Category)
}

/** The private bucket. */
interface ReceiptStorage {
    /** Harmless when repeated: the receipt id names both the file and its row. */
    suspend fun upload(villaId: String, expenseId: String, receipt: DraftReceipt, bytes: ByteArray)

    /** A link that stops working after an hour. */
    suspend fun link(receipt: Receipt): String
}

/**
 * Saves a new expense once, whatever happened before. When an earlier answer was lost and the form has
 * changed since, the server still holds the first version: it is corrected instead of duplicated.
 */
suspend fun ExpenseRepository.saveNew(
    villaId: String,
    content: ExpenseContent,
    operationId: String
): SavedExpense {
    val saved = create(villaId, content, operationId)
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

    /** Downloads the receipt the first time, then opens the copy. */
    suspend fun open(receipt: Receipt): File
}

enum class UploadState { WAITING, SENDING, FAILED }

data class PendingReceipt(val receipt: DraftReceipt, val state: UploadState)

/** Sends receipts in the background, even when the app is closed or the network comes and goes. */
interface ReceiptQueue {
    fun add(villaId: String, expenseId: String, receipts: List<DraftReceipt>)

    /** What has not reached the server yet. */
    fun pending(expenseId: String): Flow<List<PendingReceipt>>

    fun retry(expenseId: String)
}
