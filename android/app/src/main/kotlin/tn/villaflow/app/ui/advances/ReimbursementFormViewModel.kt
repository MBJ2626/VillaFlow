package tn.villaflow.app.ui.advances

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AdvanceStatus
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.ReimbursementErrors
import tn.villaflow.app.domain.ReimbursementForm
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.oldestFirst
import tn.villaflow.app.domain.totals
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.ReceiptDrafts
import tn.villaflow.app.ui.operations.RefusedEdit
import tn.villaflow.app.ui.operations.SavedForm

/** The advances still due, oldest first, and what the cashbox can pay. */
data class Dues(val advances: List<Advance>, val cashBalance: BigDecimal) {
    val remaining: BigDecimal = advances.totals().remaining
}

data class ReimbursementFormState(
    val form: ReimbursementForm,
    val isNew: Boolean,
    /** Null until known, and when editing: the amounts do not change then. */
    val dues: Dues? = null,
    val loadError: AppError? = null,
    val original: Reimbursement? = null,
    val errors: ReimbursementErrors = ReimbursementErrors(),
    val touched: Boolean = false,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val lacksCash: Boolean get() = dues != null && form.exceedsCash(dues.cashBalance)
}

/**
 * Reimburses advances, edits the date, payment method and note of the one in the route, or corrects one
 * the server refused.
 */
@HiltViewModel
class ReimbursementFormViewModel @Inject constructor(
    private val repository: AdvanceRepository,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val reimbursementId: String? = saved[REIMBURSEMENT_ID]
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
    private val typed =
        SavedForm(saved, ReimbursementForm.serializer()) {
            ReimbursementForm(UUID.randomUUID().toString(), LocalDate.now(clock).toString())
        }
    private val mutableState =
        MutableStateFlow(
            ReimbursementFormState(typed.value, reimbursementId == null, touched = typed.wasRestored)
        )
    val state: StateFlow<ReimbursementFormState> = mutableState.asStateFlow()
    val drafts =
        ReceiptDrafts(files, viewModelScope, refused::receiptIds) { change ->
            edit { copy(receipts = change(receipts)) }
        }
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        mutableState.update { it.copy(loadError = null) }
        loading =
            viewModelScope.launch {
                try {
                    val operation = refused.read() as NewOperation.OfReimbursement?
                    if (operation != null && !state.value.touched) typed.value = operation.form
                    if (reimbursementId != null) loadOriginal(reimbursementId) else loadDues()
                } catch (e: AppException) {
                    mutableState.update { it.copy(loadError = e.error) }
                }
            }
    }

    /**
     * Proposes to pay everything. What was already typed only loses the advances settled meanwhile. The
     * amounts do not follow later changes by themselves: they must not move under the person's fingers.
     */
    private suspend fun loadDues() {
        val data = sync.villa()
        // The server cannot reimburse an advance it does not know yet.
        val open =
            data.advances
                .filter { it.status != AdvanceStatus.SETTLED && it.local == null }
                .oldestFirst()
        val dues = Dues(open, data.cashBalance)
        val form = typed.value
        typed.value =
            if (form.amount.isBlank()) {
                val proposed = form.withAmount(formatAmount(dues.remaining), open)
                val source =
                    if (proposed.exceedsCash(dues.cashBalance)) {
                        FundingSource.OWNER_DIRECT
                    } else {
                        FundingSource.CASHBOX
                    }
                proposed.copy(source = source)
            } else if (form.sharedByHand) {
                form.copy(parts = form.parts.filterKeys { id -> open.any { it.id == id } })
            } else {
                form.sharedAutomatically(open)
            }
        mutableState.update { it.copy(form = typed.value, dues = dues) }
    }

    /** Shows the latest version known, unless the same version is already being edited. */
    private suspend fun loadOriginal(id: String) {
        val original = sync.villa().reimbursement(id) ?: throw AppException(AppError.NOT_FOUND)
        if (original.voidReason != null) throw AppException(AppError.ALREADY_VOIDED)
        val editingSince: Int? = saved[VERSION]
        if (editingSince == original.version && state.value.touched) {
            mutableState.update { it.copy(original = original) }
        } else {
            val receipts = typed.value.receipts
            typed.value =
                ReimbursementForm.of(original.content, typed.value.operationId).copy(receipts = receipts)
            mutableState.update {
                it.copy(form = typed.value, original = original, touched = receipts.isNotEmpty())
            }
        }
        saved[VERSION] = original.version
        if (editingSince != null && editingSince != original.version) reject(AppError.VERSION_CONFLICT)
    }

    fun edit(change: ReimbursementForm.() -> ReimbursementForm) {
        typed.value = typed.value.change()
        mutableState.update { state ->
            state.copy(form = typed.value, errors = state.stillWrong(), touched = true)
        }
    }

    /** A corrected field stops complaining; new errors wait for the next attempt. */
    private fun ReimbursementFormState.stillWrong(): ReimbursementErrors {
        val now = typed.value.errors(dues?.advances ?: return errors)
        return ReimbursementErrors(
            amount = now.amount.takeIf { errors.amount != null },
            parts = now.parts.filterKeys { it in errors.parts },
            total = now.total.takeIf { errors.total != null }
        )
    }

    fun changeAmount(amount: String) = edit { withAmount(amount, dueAdvances()) }

    fun shareAutomatically() = edit { sharedAutomatically(dueAdvances()) }

    private fun dueAdvances() = state.value.dues?.advances.orEmpty()

    fun submit() {
        val villaId = session.villa?.id ?: return
        val (form, isNew, dues, _, original) = state.value
        if (drafts.state.value.importing || (if (isNew) dues == null else original == null)) return
        if (dues != null) {
            val errors = form.errors(dues.advances)
            if (!errors.isEmpty) return mutableState.update { it.copy(errors = errors) }
        }
        send {
            try {
                if (original == null) {
                    val sent = sync.create(NewOperation.OfReimbursement(form))
                    refused.saved(form.receipts)
                    mutableState.update { it.copy(sent = sent) }
                } else {
                    val result = repository.update(original, form.content())
                    queue.add(villaId, OperationRef(OperationType.REIMBURSEMENT, result.id), form.receipts)
                    sync.refresh()
                }
            } catch (e: AppException) {
                when (e.error) {
                    AppError.VERSION_CONFLICT -> {
                        sync.refresh()
                        loadOriginal(original?.id ?: throw e)
                    }
                    AppError.INSUFFICIENT_CASH -> refreshDues()
                    AppError.ADVANCE_INVALID, AppError.ALLOCATION_EXCEEDS_REMAINING -> {
                        refreshDues()
                        throw AppException(AppError.ADVANCE_INVALID)
                    }
                    AppError.SAVED_DIFFERENTLY -> {
                        // The person was told: saving once more is a reimbursement of its own.
                        edit { copy(operationId = UUID.randomUUID().toString()) }
                        refreshDues()
                    }
                    else -> Unit
                }
                throw e
            }
        }
    }

    private suspend fun refreshDues() {
        sync.refresh()
        loadDues()
    }

    /** Leaving without saving. */
    fun discard() = drafts.discard(state.value.form.receipts)

    companion object {
        /** Name of the route argument. */
        const val REIMBURSEMENT_ID = "reimbursementId"
        private const val VERSION = "version"
    }
}
