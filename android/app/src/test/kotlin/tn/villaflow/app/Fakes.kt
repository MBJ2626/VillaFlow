package tn.villaflow.app

import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.domain.RecentExpense
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.Voiding

val villa = Villa("villa", "Villa Yasmine", "Hammamet", BigDecimal("200.000"))
val owner = Member("owner", "Sami", Role.OWNER)
val manager = Member("manager", "Karim", Role.MANAGER)
val invitation =
    ReceivedInvitation("invitation", "Villa Yasmine", "Sami", Instant.parse("2026-12-24T09:00:00Z"))

fun expense(
    id: String,
    title: String = "Test",
    amount: String = "50",
    day: Int = 10,
    source: FundingSource = FundingSource.CASHBOX,
    categoryId: String = "category",
    supplier: String? = null,
    voided: Boolean = false,
    version: Int = 1,
    author: Member = manager
) = Expense(
    id = id,
    content =
    ExpenseContent(
        title = title,
        categoryId = categoryId,
        amount = BigDecimal(amount).setScale(3),
        date = LocalDate.of(2026, 12, day),
        source = source,
        supplier = supplier,
        paymentMethod = null,
        description = null
    ),
    version = version,
    authorId = author.userId,
    authorName = author.name,
    createdAt = Instant.parse("2026-12-10T09:00:00Z"),
    voiding = if (voided) Voiding("Doublon", author.name, Instant.parse("2026-12-12T09:00:00Z")) else null,
    receiptCount = 0
)

/** Records calls, and fails the next one when [failure] is set. */
open class Recorder {
    val calls = mutableListOf<String>()
    var failure: AppError? = null

    protected fun record(call: String) {
        calls += call
        failure?.let {
            failure = null
            throw AppException(it)
        }
    }
}

class FakeAuth(initial: Boolean? = false) :
    Recorder(),
    AuthRepository {
    override val signedIn = MutableStateFlow(initial)

    override suspend fun signIn(email: String, password: String) {
        record("signIn $email $password")
        signedIn.value = true
    }

    override suspend fun signOut() {
        record("signOut")
        signedIn.value = false
    }
}

class FakeVillas :
    Recorder(),
    VillaRepository {
    var name = "Sami"
    var mine: Pair<Villa, Member>? = villa to owner
    var invitations = listOf<ReceivedInvitation>()
    var overview = VillaOverview(listOf(owner), null, hasOpeningBalance = false)

    override suspend fun myName(): String {
        record("myName")
        return name
    }

    override suspend fun saveMyName(name: String) {
        record("saveMyName $name")
        this.name = name
    }

    override suspend fun myVilla() = mine

    override suspend fun receivedInvitations() = invitations

    override suspend fun overview(villaId: String): VillaOverview {
        record("overview")
        return overview
    }

    override suspend fun createVilla(name: String, address: String?, operationId: String) =
        record("createVilla $name $address $operationId")

    override suspend fun openCashbox(
        villaId: String,
        amount: BigDecimal,
        date: LocalDate,
        operationId: String
    ) = record("openCashbox $amount $date $operationId")

    override suspend fun invite(villaId: String, email: String) = record("invite $email")

    override suspend fun acceptInvitation(invitationId: String) = record("accept $invitationId")

    override suspend fun removeManager(villaId: String, userId: String) = record("remove $userId")

    override suspend fun updateVilla(villa: Villa) = record("update $villa")
}

class FakeExpenses :
    Recorder(),
    ExpenseRepository {
    var stored = listOf<Expense>()
    var recent = listOf<RecentExpense>()
    var balance = BigDecimal("185.500")

    /** What the server already holds for the next creation, after a lost answer. */
    var alreadyCreated: ExpenseContent? = null

    override suspend fun expenses(villaId: String, month: YearMonth?): List<Expense> {
        record("expenses $month")
        return stored
    }

    override suspend fun expense(id: String): Expense =
        stored.firstOrNull { it.id == id } ?: throw AppException(AppError.NOT_FOUND)

    override suspend fun recent(villaId: String) = recent

    override suspend fun cashBalance(villaId: String) = balance

    override suspend fun create(villaId: String, content: ExpenseContent, operationId: String): SavedExpense {
        record("create ${content.title} ${content.amount} ${content.source} $operationId")
        return SavedExpense("new", alreadyCreated ?: content, 1)
    }

    override suspend fun update(saved: SavedExpense, content: ExpenseContent): SavedExpense {
        record("update ${saved.id} v${saved.version} ${content.title} ${content.amount}")
        return SavedExpense(saved.id, content, saved.version + 1)
    }

    override suspend fun void(id: String, reason: String) = record("void $id $reason")

    override suspend fun receipts(expenseId: String) = emptyList<Receipt>()

    override suspend fun history(expenseId: String) = emptyList<Change>()

    override suspend fun comments(expenseId: String) = emptyList<Comment>()

    override suspend fun addComment(villaId: String, expenseId: String, commentId: String, body: String) =
        record("comment $commentId $body")
}

class FakeCategories(var all: List<Category>) :
    Recorder(),
    CategoryRepository {
    override suspend fun categories(villaId: String) = all.sortedBy { it.sortOrder }

    override suspend fun add(villaId: String, category: Category) {
        record("add ${category.name} ${category.sortOrder}")
        all = all + category
    }

    override suspend fun update(category: Category) {
        record("update ${category.name} ${category.sortOrder} ${category.isActive}")
        all = all.map { if (it.id == category.id) category else it }
    }
}

/** Every address gives a photo of the same name, except `bad`. */
class FakeReceipts :
    ReceiptFiles,
    ReceiptQueue {
    val discarded = mutableListOf<String>()
    val queued = mutableListOf<String>()
    val pending = MutableStateFlow(listOf<PendingReceipt>())

    override suspend fun import(uri: String) = if (uri ==
        "bad"
    ) {
        throw AppException(AppError.FILE_UNREADABLE)
    } else {
        DraftReceipt(uri, "$uri.jpg", "image/jpeg")
    }

    override fun newPhoto() = "photo"

    override fun draft(receipt: DraftReceipt) = File(receipt.fileName)

    override fun discard(receipt: DraftReceipt) {
        discarded += receipt.id
    }

    override suspend fun open(receipt: Receipt) = File(receipt.fileName)

    override fun add(villaId: String, expenseId: String, receipts: List<DraftReceipt>) {
        receipts.forEach { queued += "$expenseId ${it.id}" }
    }

    override fun pending(expenseId: String) = pending

    override fun retry(expenseId: String) = Unit
}
