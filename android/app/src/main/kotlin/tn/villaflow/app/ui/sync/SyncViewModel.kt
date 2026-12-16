package tn.villaflow.app.ui.sync

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.QueuedOperation
import tn.villaflow.app.domain.SyncState
import tn.villaflow.app.domain.SyncStatus
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.SubmitViewModel

data class SyncScreenState(
    val sync: SyncState = SyncState(SyncStatus.UPDATING),
    val refused: List<QueuedOperation> = emptyList(),
    val waiting: List<QueuedOperation> = emptyList(),
    val hasManager: Boolean = false
) {
    /** What gets an expense through when the cashbox is short: the manager paid it. */
    fun canSwitchToManager(queued: QueuedOperation): Boolean = hasManager &&
        queued.error == AppError.INSUFFICIENT_CASH &&
        (queued.operation as? NewOperation.OfExpense)?.form?.source == FundingSource.CASHBOX
}

/** The state of the synchronization, for the indicators of every tab and for its own screen. */
@HiltViewModel
class SyncViewModel @Inject constructor(villa: CurrentVilla, private val sync: Synchronizer) :
    SubmitViewModel() {
    private val mutableState = MutableStateFlow(SyncScreenState())
    val state: StateFlow<SyncScreenState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(villa.data, sync.state, ::stateOf).collect { mutableState.value = it }
        }
    }

    private fun stateOf(data: VillaData?, sync: SyncState) = SyncScreenState(
        sync,
        data?.refused.orEmpty(),
        data?.waiting.orEmpty(),
        data?.overview?.manager != null
    )

    fun refresh() = sync.wake()

    fun retry(queued: QueuedOperation) = send { sync.retry(queued) }

    fun delete(queued: QueuedOperation) = send { sync.delete(queued) }

    fun switchToManager(queued: QueuedOperation) = send {
        val form = (queued.operation as? NewOperation.OfExpense)?.form ?: throw AppException(AppError.UNKNOWN)
        sync.create(NewOperation.OfExpense(form.copy(source = FundingSource.MANAGER_PERSONAL)))
    }
}
