package tn.villaflow.app.ui.cash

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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CashForm
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.ReceiptDrafts
import tn.villaflow.app.ui.operations.RefusedEdit
import tn.villaflow.app.ui.operations.SavedForm

data class CashFormState(
    val form: CashForm,
    val isNew: Boolean,
    /** Null until it is known, and when editing: the balance does not change then. */
    val balance: BigDecimal? = null,
    val loadError: AppError? = null,
    val original: CashMovement? = null,
    val fieldErrors: Map<OperationField, AppError> = emptyMap(),
    val touched: Boolean = false,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val balanceAfter: BigDecimal? get() = balance?.let(form::balanceAfter)
    val lacksCash: Boolean get() = (balanceAfter?.signum() ?: 0) < 0
}

/**
 * Adds a movement, edits the date and note of the one whose id is in the route, or corrects one the server
 * refused.
 */
@HiltViewModel
class CashFormViewModel @Inject constructor(
    private val cash: CashRepository,
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val movementId: String? = saved[MOVEMENT_ID]
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
    private val typed =
        SavedForm(saved, CashForm.serializer()) {
            CashForm(
                operationId = UUID.randomUUID().toString(),
                date = LocalDate.now(clock).toString(),
                type = saved.get<String>(TYPE)?.let(MovementType::valueOf) ?: MovementType.TOP_UP
            )
        }
    private val mutableState =
        MutableStateFlow(CashFormState(typed.value, movementId == null, touched = typed.wasRestored))
    val state: StateFlow<CashFormState> = mutableState.asStateFlow()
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
                    val operation = refused.read() as NewOperation.OfMovement?
                    if (operation != null && !state.value.touched) {
                        typed.value = operation.form
                        mutableState.update { it.copy(form = operation.form) }
                    }
                    if (movementId != null) loadOriginal(movementId) else sync.villa()
                } catch (e: AppException) {
                    mutableState.update { it.copy(loadError = e.error) }
                }
                if (movementId == null) villa.data.filterNotNull().collect(::showBalance)
            }
    }

    private fun showBalance(data: VillaData) = mutableState.update { it.copy(balance = data.cashBalance) }

    /** Shows the latest version known, unless the same version is already being edited. */
    private suspend fun loadOriginal(id: String) {
        val original = sync.villa().movement(id) ?: throw AppException(AppError.NOT_FOUND)
        if (original.isVoided) throw AppException(AppError.ALREADY_VOIDED)
        val editingSince: Int? = saved[VERSION]
        if (editingSince == original.version && state.value.touched) {
            mutableState.update { it.copy(original = original) }
        } else {
            val receipts = typed.value.receipts
            typed.value =
                CashForm.of(original.content, typed.value.operationId).copy(receipts = receipts)
            mutableState.update {
                it.copy(
                    form = typed.value,
                    original = original,
                    fieldErrors = emptyMap(),
                    touched = receipts.isNotEmpty()
                )
            }
        }
        saved[VERSION] = original.version
        if (editingSince != null && editingSince != original.version) reject(AppError.VERSION_CONFLICT)
    }

    fun edit(change: CashForm.() -> CashForm) {
        typed.value = typed.value.change()
        // A corrected field stops complaining; new errors wait for the next attempt.
        mutableState.update { state ->
            val remaining = state.fieldErrors.filterKeys { it in typed.value.errors() }
            state.copy(form = typed.value, fieldErrors = remaining, touched = true)
        }
    }

    fun submit() {
        val villaId = session.villa?.id ?: return
        val (form, isNew, _, _, original) = state.value
        if (drafts.state.value.importing || (!isNew && original == null)) return
        val content =
            form.content() ?: return mutableState.update { it.copy(fieldErrors = form.errors()) }
        send {
            try {
                if (original == null) {
                    val sent = sync.create(NewOperation.OfMovement(form))
                    refused.saved(form.receipts)
                    mutableState.update { it.copy(sent = sent) }
                } else {
                    val result = cash.update(original, content)
                    val reference = OperationRef(OperationType.CASHBOX_TRANSACTION, result.id)
                    queue.add(villaId, reference, form.receipts)
                    sync.refresh()
                }
            } catch (e: AppException) {
                when (e.error) {
                    AppError.VERSION_CONFLICT -> {
                        sync.refresh()
                        loadOriginal(original?.id ?: throw e)
                    }
                    AppError.INSUFFICIENT_CASH -> refreshBalance()
                    AppError.SAVED_DIFFERENTLY -> {
                        // The person was told: saving once more is a movement of its own.
                        edit { copy(operationId = UUID.randomUUID().toString()) }
                        refreshBalance()
                    }
                    else -> Unit
                }
                throw e
            }
        }
    }

    private suspend fun refreshBalance() {
        sync.refresh()
        villa.now()?.let(::showBalance)
    }

    /** Leaving without saving. */
    fun discard() = drafts.discard(state.value.form.receipts)

    companion object {
        /** Names of the route arguments. */
        const val MOVEMENT_ID = "movementId"
        const val TYPE = "type"
        private const val VERSION = "version"
    }
}
