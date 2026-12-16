package tn.villaflow.app.ui.advances

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.operations.OperationDetailViewModel

@HiltViewModel
class ReimbursementDetailViewModel @Inject constructor(
    private val repository: AdvanceRepository,
    operations: OperationRepository,
    files: ReceiptFiles,
    queue: ReceiptQueue,
    session: SessionStore,
    saved: SavedStateHandle
) : OperationDetailViewModel<Reimbursement>(
    OperationRef(
        OperationType.REIMBURSEMENT,
        checkNotNull(saved[ReimbursementFormViewModel.REIMBURSEMENT_ID])
    ),
    operations,
    files,
    queue,
    session
) {
    private val reimbursementId: String = checkNotNull(saved[ReimbursementFormViewModel.REIMBURSEMENT_ID])

    override suspend fun read(villaId: String) = repository.reimbursement(reimbursementId)

    override suspend fun cancel(reason: String) = repository.void(reimbursementId, reason)
}
