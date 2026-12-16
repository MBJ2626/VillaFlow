package tn.villaflow.app.ui.cash

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.operations.OperationDetailViewModel

@HiltViewModel
class MovementDetailViewModel @Inject constructor(
    private val cash: CashRepository,
    operations: OperationRepository,
    files: ReceiptFiles,
    queue: ReceiptQueue,
    session: SessionStore,
    saved: SavedStateHandle
) : OperationDetailViewModel<CashMovement>(
    OperationRef(OperationType.CASHBOX_TRANSACTION, checkNotNull(saved[CashFormViewModel.MOVEMENT_ID])),
    operations,
    files,
    queue,
    session
) {
    private val movementId: String = checkNotNull(saved[CashFormViewModel.MOVEMENT_ID])

    override suspend fun read(villaId: String) = cash.movement(movementId)

    override suspend fun cancel(reason: String) = cash.void(movementId, reason)
}
