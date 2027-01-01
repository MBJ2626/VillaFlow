package tn.villaflow.app

import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.CashForm
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.ChangeSignal
import tn.villaflow.app.domain.ChangeSignals
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.Connectivity
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.CurrencyChoices
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.LoggedChange
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.MovementContent
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.Notification
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.PurchaseLine
import tn.villaflow.app.domain.QueueState
import tn.villaflow.app.domain.QueuedOperation
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.ReimbursementContent
import tn.villaflow.app.domain.ReimbursementForm
import tn.villaflow.app.domain.ReimbursementPart
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.SettledLine
import tn.villaflow.app.domain.ShoppingForm
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockCountForm
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemContent
import tn.villaflow.app.domain.StockMovementForm
import tn.villaflow.app.domain.StockReceptionForm
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.VillaSnapshot
import tn.villaflow.app.domain.VillaStore
import tn.villaflow.app.domain.Voiding
import tn.villaflow.app.domain.with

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

fun movement(
    id: String,
    amount: String,
    direction: Direction = Direction.IN,
    day: Int = 10,
    minute: Int = 0,
    voided: Boolean = false,
    type: MovementType = if (direction == Direction.IN) MovementType.TOP_UP else MovementType.ADJUSTMENT,
    note: String? = null,
    version: Int = 1
) = CashMovement(
    id = id,
    content =
    MovementContent(
        type,
        direction,
        BigDecimal(amount).setScale(3),
        LocalDate.of(2026, 12, day),
        note
    ),
    version = version,
    authorId = "manager",
    authorName = "Karim",
    createdAt = Instant.parse("2026-12-10T09:00:00Z").plusSeconds(minute * 60L),
    voidReason = if (voided) "Doublon" else null,
    origin = null,
    originTitle = null,
    isReversal = false
)

fun advance(id: String, amount: String, reimbursed: String = "0", day: Int = 10) = Advance(
    id = id,
    expenseId = "expense-$id",
    title = id,
    date = LocalDate.of(2026, 12, day),
    createdAt = Instant.parse("2026-12-10T09:00:00Z"),
    managerName = "Karim",
    amount = BigDecimal(amount).setScale(3),
    reimbursed = BigDecimal(reimbursed).setScale(3)
)

fun reimbursement(
    id: String,
    content: ReimbursementContent,
    parts: Map<String, BigDecimal>,
    version: Int = 1
) = Reimbursement(
    id = id,
    content = content,
    version = version,
    authorId = "owner",
    authorName = "Sami",
    createdAt = Instant.parse("2026-12-10T09:00:00Z"),
    voidReason = null,
    parts = parts.map { (advance, amount) -> ReimbursementPart(advance, "expense-$advance", advance, amount) }
)

fun snapshot(
    members: List<Member> = listOf(owner, manager),
    categories: List<Category> = emptyList(),
    expenses: List<Expense> = emptyList(),
    movements: List<CashMovement> = emptyList(),
    advances: List<Advance> = emptyList(),
    reimbursements: List<Reimbursement> = emptyList(),
    changes: List<LoggedChange> = emptyList(),
    comments: Map<String, List<Comment>> = emptyMap(),
    notifications: List<Notification> = emptyList()
) = VillaSnapshot(
    members,
    null,
    categories,
    expenses,
    movements,
    advances,
    reimbursements,
    changes,
    comments,
    emptyMap(),
    notifications,
    Instant.parse("2026-12-16T09:00:00Z")
)

fun newExpense(
    id: String,
    amount: String,
    source: FundingSource = FundingSource.CASHBOX,
    day: Int = 10,
    receipts: List<DraftReceipt> = emptyList()
) = NewOperation.OfExpense(
    ExpenseForm(
        id,
        LocalDate.of(2026, 12, day).toString(),
        amount,
        id,
        "category",
        source,
        receipts = receipts
    )
)

fun newMovement(id: String, amount: String) =
    NewOperation.OfMovement(CashForm(id, "2026-12-10", amount = amount))

fun newReimbursement(id: String, amount: String, parts: Map<String, String>) =
    NewOperation.OfReimbursement(ReimbursementForm(id, "2026-12-10", amount, parts = parts))

fun queued(
    operation: NewOperation,
    state: QueueState = QueueState.PENDING,
    user: Member = owner,
    error: AppError? = null
) = QueuedOperation(operation, villa.id, user.userId, Instant.parse("2026-12-16T09:00:00Z"), state, error)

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
    /** What the server already holds for the next creation, after a lost answer. */
    var alreadyCreated: ExpenseContent? = null

    override suspend fun create(villaId: String, content: ExpenseContent, operationId: String): SavedExpense {
        record("create ${content.title} ${content.amount} ${content.source} $operationId")
        return SavedExpense("new", alreadyCreated ?: content, 1)
    }

    override suspend fun update(saved: SavedExpense, content: ExpenseContent): SavedExpense {
        record("update ${saved.id} v${saved.version} ${content.title} ${content.amount}")
        return SavedExpense(saved.id, content, saved.version + 1)
    }

    override suspend fun void(id: String, reason: String) = record("void $id $reason")
}

class FakeComments :
    Recorder(),
    CommentRepository {
    override suspend fun addComment(
        villaId: String,
        operation: OperationRef,
        commentId: String,
        body: String
    ) = record("comment ${operation.type} ${operation.id} $commentId $body")

    override suspend fun editComment(commentId: String, body: String) = record("edit $commentId $body")
}

/** What it changes is what [store] reads next. */
class FakeNotifications(private val store: FakeStore) :
    Recorder(),
    NotificationRepository {
    val disabled = mutableSetOf<NotificationType>()

    override suspend fun markRead(id: String) {
        record("read $id")
        change { if (it.id == id) it.copy(isRead = true) else it }
    }

    override suspend fun markAllRead(villaId: String, upTo: Instant) {
        record("read all $upTo")
        change { if (it.createdAt <= upTo) it.copy(isRead = true) else it }
    }

    override suspend fun disabledTypes(villaId: String): Set<NotificationType> {
        record("preferences")
        return disabled.toSet()
    }

    override suspend fun setEnabled(
        villaId: String,
        userId: String,
        type: NotificationType,
        enabled: Boolean
    ) {
        record("$type $enabled $userId")
        if (enabled) disabled -= type else disabled += type
    }

    private fun change(edit: (Notification) -> Notification) {
        store.onServer = store.onServer.copy(notifications = store.onServer.notifications.map(edit))
    }
}

fun notification(
    id: String,
    type: NotificationType? = NotificationType.EXPENSE_CREATED,
    operation: OperationRef? = OperationRef(OperationType.EXPENSE, "e"),
    at: String = "2026-12-16T08:00:00Z",
    isRead: Boolean = false
) = Notification(id, type, "Titre $id", "Texte $id", operation, Instant.parse(at), isRead)

/** Like the server, gives back what it already holds for a known operation id. */
class FakeCash :
    Recorder(),
    CashRepository {
    val created = mutableMapOf<String, CashMovement>()

    /** The movement is saved, but the phone never hears about it. */
    var loseAnswer = false

    override suspend fun create(
        villaId: String,
        content: MovementContent,
        operationId: String
    ): CashMovement {
        record("create ${content.type} ${content.direction} ${content.amount} ${content.note}")
        val saved =
            created.getOrPut(operationId) {
                movement("new${created.size + 1}", content.amount.toPlainString()).copy(content = content)
            }
        if (loseAnswer) {
            loseAnswer = false
            throw AppException(AppError.NETWORK)
        }
        return saved
    }

    override suspend fun update(saved: CashMovement, content: MovementContent): CashMovement {
        record("update ${saved.id} v${saved.version} ${content.date} ${content.note}")
        return saved.copy(content = content, version = saved.version + 1)
    }

    override suspend fun void(id: String, reason: String) = record("void $id $reason")
}

class FakeAdvances :
    Recorder(),
    AdvanceRepository {
    val created = mutableMapOf<String, Reimbursement>()
    var loseAnswer = false

    override suspend fun create(
        villaId: String,
        content: ReimbursementContent,
        parts: Map<String, BigDecimal>,
        operationId: String
    ): Reimbursement {
        record("create ${content.source} ${content.amount} $parts")
        val saved = created.getOrPut(operationId) { reimbursement("new${created.size + 1}", content, parts) }
        if (loseAnswer) {
            loseAnswer = false
            throw AppException(AppError.NETWORK)
        }
        return saved
    }

    override suspend fun update(saved: Reimbursement, content: ReimbursementContent): Reimbursement {
        record(
            "update ${saved.id} v${saved.version} ${content.date} ${content.paymentMethod} ${content.note}"
        )
        return saved.copy(content = content, version = saved.version + 1)
    }

    override suspend fun void(id: String, reason: String) = record("void $id $reason")
}

class FakeStock :
    Recorder(),
    StockRepository {
    override suspend fun create(
        villaId: String,
        content: StockItemContent,
        quantity: BigDecimal,
        operationId: String
    ) = throw AppException(AppError.UNKNOWN)

    override suspend fun update(saved: StockItem, content: StockItemContent) =
        throw AppException(AppError.UNKNOWN)

    override suspend fun archive(saved: StockItem) = throw AppException(AppError.UNKNOWN)

    override suspend fun record(form: StockMovementForm) =
        record("record ${form.operationId} ${form.kind} ${form.quantity}")

    override suspend fun count(villaId: String, form: StockCountForm) =
        record("count ${form.operationId} " + form.lines.joinToString { "${it.itemName}=${it.counted}" })

    override suspend fun reverse(movementId: String, reason: String, operationId: String) =
        record("reverse $movementId $reason")

    val purchased = mutableMapOf<String, SavedExpense>()

    override suspend fun purchase(
        villaId: String,
        content: ExpenseContent,
        lines: List<PurchaseLine>,
        operationId: String,
        settles: List<SettledLine>
    ): SavedExpense {
        record(
            "purchase $operationId ${content.amount} " + lines.joinToString {
                "${it.itemId}=${it.quantity}"
            } +
                settles.joinToString("") { " settles ${it.shoppingItemId}" }
        )
        return purchased.getOrPut(operationId) { SavedExpense("bought${purchased.size + 1}", content, 1) }
    }

    override suspend fun receive(form: StockReceptionForm) =
        record("receive ${form.expenseId} " + form.lines.joinToString { "${it.itemId}=${it.quantity}" })

    override suspend fun addShopping(villaId: String, form: ShoppingForm) =
        record("shop ${form.operationId} ${form.itemId ?: form.label} ${form.wanted}")

    override suspend fun setShoppingState(line: ShoppingItem, state: ShoppingState) =
        record("shop-state ${line.id} $state")

    override suspend fun updateShopping(line: ShoppingItem, wanted: String, priority: ShoppingPriority) =
        record("shop-edit ${line.id} $wanted $priority")
}

/** What it holds is what [store] reads next. */
class FakeCategories(private val store: FakeStore) :
    Recorder(),
    CategoryRepository {
    override suspend fun add(villaId: String, category: Category) {
        record("add ${category.name} ${category.sortOrder}")
        change { it + category }
    }

    override suspend fun update(category: Category) {
        record("update ${category.name} ${category.sortOrder} ${category.isActive}")
        change { all -> all.map { if (it.id == category.id) category else it } }
    }

    private fun change(edit: (List<Category>) -> List<Category>) {
        val categories = edit(store.onServer.categories).sortedBy { it.sortOrder }
        store.onServer = store.onServer.copy(categories = categories)
    }
}

/** Every address gives a photo of the same name, except `bad`. */
class FakeReceipts :
    ReceiptFiles,
    ReceiptQueue {
    val discarded = mutableListOf<String>()
    val queued = mutableListOf<String>()
    val pending = MutableStateFlow(listOf<PendingReceipt>())
    val kept = mutableListOf<String>()

    override fun keep(receipts: List<DraftReceipt>) {
        receipts.mapTo(kept) { it.id }
    }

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

    override fun add(villaId: String, operation: OperationRef, receipts: List<DraftReceipt>) {
        receipts.forEach { queued += "${operation.type} ${operation.id} ${it.id}" }
    }

    override fun addTaskPhotos(villaId: String, taskId: String, photos: List<DraftReceipt>) {
        photos.forEach { queued += "TASK $taskId ${it.id}" }
    }

    override fun pending(operationId: String) = pending

    override fun retry(operationId: String) = Unit
}

class FakeCurrencyChoices : CurrencyChoices {
    private val choices = mutableMapOf<String, Currency>()

    override fun of(userId: String) = choices[userId] ?: Currency.TND

    override fun choose(userId: String, currency: Currency) {
        choices[userId] = currency
    }
}

class FakeConnectivity : Connectivity {
    override val online = MutableStateFlow(true)
}

class FakeSignals : ChangeSignals {
    val flow = MutableSharedFlow<ChangeSignal>()

    override fun changes(villaId: String) = flow
}

class FakeStore : VillaStore {
    var membership: Pair<Villa, Member>? = null
    val snapshot = MutableStateFlow<VillaSnapshot?>(null)
    val queue = MutableStateFlow(listOf<QueuedOperation>())

    /** What the server holds at the next reading. */
    var onServer = snapshot()
    var reads = 0

    /** Both the phone and the server hold [snapshot]. */
    fun holds(snapshot: VillaSnapshot) {
        onServer = snapshot
        this.snapshot.value = snapshot
    }

    var readingTakes = 0L
    var failure: AppError? = null
    var keepFailing = false

    override suspend fun membership() = membership

    override suspend fun remember(villa: Villa, me: Member) {
        membership = villa to me
    }

    override suspend fun forget() {
        membership = null
        snapshot.value = null
    }

    override fun data(villaId: String, userId: String) = combine(snapshot, queue) { read, operations ->
        read?.with(operations.filter { it.userId == userId })
    }

    override suspend fun read(villaId: String) {
        reads++
        delay(readingTakes)
        failure?.let {
            if (!keepFailing) failure = null
            throw AppException(it)
        }
        snapshot.value = onServer
        queue.update { operations -> operations.filter { it.state != QueueState.SYNCED } }
    }

    override suspend fun waiting(userId: String) =
        queue.value.filter { it.userId == userId && it.state == QueueState.PENDING }

    override suspend fun enqueue(operation: QueuedOperation) =
        queue.update { operations -> operations.filterNot { it.id == operation.id } + operation }

    override suspend fun update(operation: QueuedOperation) =
        queue.update { operations -> operations.map { if (it.id == operation.id) operation else it } }

    override suspend fun remove(operationId: String) =
        queue.update { operations -> operations.filterNot { it.id == operationId } }
}
