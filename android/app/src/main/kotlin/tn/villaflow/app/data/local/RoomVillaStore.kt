package tn.villaflow.app.data.local

import androidx.room.withTransaction
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import tn.villaflow.app.data.AdvanceRow
import tn.villaflow.app.data.CategoryRow
import tn.villaflow.app.data.ChangeRow
import tn.villaflow.app.data.CommentRow
import tn.villaflow.app.data.ExpenseRow
import tn.villaflow.app.data.Kind
import tn.villaflow.app.data.MembershipRow
import tn.villaflow.app.data.MovementRow
import tn.villaflow.app.data.NameRow
import tn.villaflow.app.data.NotificationRow
import tn.villaflow.app.data.OperationIdRow
import tn.villaflow.app.data.PrepChecklistRow
import tn.villaflow.app.data.PrepSessionRow
import tn.villaflow.app.data.PrepTaskRow
import tn.villaflow.app.data.RateRow
import tn.villaflow.app.data.ReceiptRow
import tn.villaflow.app.data.ReimbursementRow
import tn.villaflow.app.data.SentInvitationRow
import tn.villaflow.app.data.ShoppingItemRow
import tn.villaflow.app.data.StockCategoryRow
import tn.villaflow.app.data.StockItemRow
import tn.villaflow.app.data.StockMovementRow
import tn.villaflow.app.data.VillaReader
import tn.villaflow.app.data.VillaRow
import tn.villaflow.app.data.code
import tn.villaflow.app.data.id
import tn.villaflow.app.data.toInstant
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.QueueState
import tn.villaflow.app.domain.QueuedOperation
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.VillaSnapshot
import tn.villaflow.app.domain.VillaStore
import tn.villaflow.app.domain.with

/** A change is dated when its transaction starts and only visible when it ends. */
private val CHANGES_OVERLAP = Duration.ofMinutes(5)

@Singleton
class RoomVillaStore @Inject constructor(
    private val database: LocalDatabase,
    private val reader: VillaReader,
    private val clock: Clock
) : VillaStore {
    private val dao = database.dao()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun membership(): Pair<Villa, Member>? {
        val row = json.decodeFromString<MembershipRow>(dao.savedVilla()?.membership ?: return null)
        return row.properties!!.toDomain() to row.toDomain()
    }

    override suspend fun remember(villa: Villa, me: Member) = database.withTransaction {
        val saved = dao.savedVilla()
        val isSame = saved?.villaId == villa.id && saved.userId == me.userId
        if (!isSame) dao.deleteRows()
        val membership = json.encodeToString(membershipRow(villa, me))
        dao.save(SavedVilla(villa.id, me.userId, membership, saved?.readAt.takeIf { isSame }))
    }

    override suspend fun forget() = database.withTransaction {
        dao.deleteSavedVilla()
        dao.deleteRows()
    }

    /** The rows and the queue are read together: an operation is never in both, nor in neither. */
    override fun data(villaId: String, userId: String): Flow<VillaData?> = database.invalidationTracker
        .createFlow(SAVED_VILLA, CACHED_ROW, QUEUED_OPERATION)
        .conflate()
        .map {
            database.withTransaction {
                val readAt = dao.savedVilla()?.takeIf { it.villaId == villaId }?.readAt
                if (readAt == null) null else Triple(dao.rows(), dao.queue(), readAt)
            }
        }.distinctUntilChanged()
        .map { stored ->
            stored?.let { (rows, queue, readAt) ->
                snapshot(rows, Instant.ofEpochMilli(readAt))
                    .with(queue.filter { it.villaId == villaId && it.userId == userId }.map { it.toDomain() })
            }
        }.flowOn(Dispatchers.Default)

    override suspend fun read(villaId: String) {
        val sentBefore = dao.queue().filter { it.state == QueueState.SYNCED.name }.map { it.operationId }
        val lastChange = dao.rows(Kind.CHANGE.name).maxOfOrNull { it.read<ChangeRow>().createdAt.toInstant() }
        val rows = reader.read(villaId, lastChange?.minus(CHANGES_OVERLAP))
        // Someone removed from the villa no longer sees any row: not even theirs.
        if (rows.getValue(Kind.MEMBER).isEmpty()) throw AppException(AppError.NOT_A_MEMBER)
        val known =
            listOf(Kind.EXPENSE, Kind.MOVEMENT, Kind.REIMBURSEMENT)
                .flatMap { rows.getValue(it) }
                .mapNotNull { row ->
                    json.decodeFromJsonElement(OperationIdRow.serializer(), row).operationId
                }
                .toSet()
        database.withTransaction {
            // Signed out, or in another villa, while the server was answering.
            val saved = dao.savedVilla()?.takeIf { it.villaId == villaId } ?: return@withTransaction
            dao.deleteRowsExcept(Kind.CHANGE.name)
            dao.save(rows.flatMap { (kind, all) -> all.map { CachedRow(kind.name, it.id, it.toString()) } })
            dao.save(saved.copy(readAt = clock.millis()))
            // One accepted while the server was answering may be missing from these rows: it stays.
            dao.queue()
                .filter { it.operationId in sentBefore || (it.operationId in known && !it.isPending) }
                .forEach { dao.dequeue(it.operationId) }
        }
    }

    override suspend fun waiting(userId: String): List<QueuedOperation> =
        dao.queue().filter { it.userId == userId && it.isPending }.map { it.toDomain() }

    override suspend fun enqueue(operation: QueuedOperation) = dao.enqueue(
        QueuedRow(
            operationId = operation.id,
            userId = operation.userId,
            villaId = operation.villaId,
            payload = json.encodeToString(NewOperation.serializer(), operation.operation),
            createdAt = operation.createdAt.toEpochMilli(),
            state = operation.state.name,
            error = operation.error?.name,
            attempts = operation.attempts
        )
    )

    override suspend fun update(operation: QueuedOperation) =
        dao.update(operation.id, operation.state.name, operation.error?.name, operation.attempts)

    override suspend fun remove(operationId: String) = dao.dequeue(operationId)

    private val QueuedRow.isPending get() = state == QueueState.PENDING.name

    private fun QueuedRow.toDomain() = QueuedOperation(
        operation = json.decodeFromString(NewOperation.serializer(), payload),
        villaId = villaId,
        userId = userId,
        createdAt = Instant.ofEpochMilli(createdAt),
        state = QueueState.valueOf(state),
        error = error?.let { name -> AppError.entries.firstOrNull { it.name == name } ?: AppError.UNKNOWN },
        attempts = attempts
    )

    private inline fun <reified T> CachedRow.read(): T = this@RoomVillaStore.json.decodeFromString(json)

    private fun snapshot(rows: List<CachedRow>, readAt: Instant): VillaSnapshot {
        val byKind = rows.groupBy { it.kind }
        fun of(kind: Kind) = byKind[kind.name].orEmpty()
        return VillaSnapshot(
            members =
            of(Kind.MEMBER).map { it.read<MembershipRow>() }.sortedBy { it.joinedAt }.map { it.toDomain() },
            pendingInvitation =
            of(Kind.INVITATION).map { it.read<SentInvitationRow>().toDomain() }
                .firstOrNull { it.expiresAt > clock.instant() },
            categories =
            of(Kind.CATEGORY).map { it.read<CategoryRow>().toDomain() }
                .sortedWith(compareBy({ it.sortOrder }, { it.name })),
            expenses = of(Kind.EXPENSE).map { it.read<ExpenseRow>().toDomain() },
            movements = of(Kind.MOVEMENT).map { it.read<MovementRow>().toDomain() },
            advances = of(Kind.ADVANCE).map { it.read<AdvanceRow>().toDomain() },
            reimbursements = of(Kind.REIMBURSEMENT).map { it.read<ReimbursementRow>().toDomain() },
            changes = of(Kind.CHANGE).mapNotNull { it.read<ChangeRow>().toDomain() },
            stockChanges = of(Kind.CHANGE).mapNotNull { it.read<ChangeRow>().toStockChange() },
            prepChanges = of(Kind.CHANGE).mapNotNull { it.read<ChangeRow>().toPrepChange() },
            prep =
            PrepData(
                sessions = of(Kind.PREP_SESSION).mapNotNull { it.read<PrepSessionRow>().toDomain() },
                tasks = of(Kind.PREP_TASK).mapNotNull { it.read<PrepTaskRow>().toDomain() },
                checklist = of(Kind.PREP_CHECKLIST).map { it.read<PrepChecklistRow>().toDomain() }
            ),
            comments =
            of(Kind.COMMENT).map { it.read<CommentRow>() }
                .groupBy({ it.operationId }, { it.toDomain() })
                .mapValues { (_, comments) -> comments.sortedBy { it.createdAt } },
            receipts =
            of(Kind.RECEIPT).map { it.read<ReceiptRow>() }
                .sortedBy { it.createdAt.toInstant() }
                .mapNotNull { row -> row.operationId?.let { it to row.toDomain() } }
                .groupBy({ it.first }, { it.second }),
            notifications =
            of(Kind.NOTIFICATION).map { it.read<NotificationRow>().toDomain() }
                .sortedByDescending { it.createdAt },
            stock =
            StockData(
                categories =
                of(Kind.STOCK_CATEGORY).map { it.read<StockCategoryRow>().toDomain() }
                    .sortedWith(compareBy({ it.sortOrder }, { it.name })),
                items = of(Kind.STOCK_ITEM).map { it.read<StockItemRow>().toDomain() },
                movements =
                of(Kind.STOCK_MOVEMENT).mapNotNull { it.read<StockMovementRow>().toDomain() }
                    .sortedBy { it.createdAt },
                shopping =
                of(Kind.SHOPPING).mapNotNull { it.read<ShoppingItemRow>().toDomain() }
                    .sortedBy { it.createdAt }
            ),
            readAt = readAt,
            rate = of(Kind.RATE).firstOrNull()?.read<RateRow>()?.toDomain()
        )
    }
}

private fun membershipRow(villa: Villa, me: Member) = MembershipRow(
    userId = me.userId,
    role = me.role.code,
    profiles = NameRow(me.name),
    properties =
    VillaRow(villa.id, villa.name, villa.address, villa.lowCashThreshold, villa.managerCanManageCategories)
)
