package tn.villaflow.app.ui.cash

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.operations.OperationDetailViewModel

@HiltViewModel
class MovementDetailViewModel @Inject constructor(
    private val cash: CashRepository,
    villa: CurrentVilla,
    comments: CommentRepository,
    files: ReceiptFiles,
    queue: ReceiptQueue,
    sync: Synchronizer,
    session: SessionStore,
    clock: Clock,
    saved: SavedStateHandle
) : OperationDetailViewModel<CashMovement>(
    checkNotNull(saved[CashFormViewModel.MOVEMENT_ID]),
    OperationType.CASHBOX_TRANSACTION,
    villa,
    comments,
    files,
    queue,
    sync,
    session,
    clock
) {
    override fun detailsIn(data: VillaData, id: String) =
        data.movement(id)?.let { data.details(it.id, it, it.local) }

    override suspend fun cancel(id: String, reason: String) = cash.void(id, reason)
}
