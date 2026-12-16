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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CashForm
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.saveNew
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.ReceiptDrafts
import tn.villaflow.app.ui.operations.SavedForm

data class CashFormState(
    val form: CashForm,
    val isNew: Boolean,
    /** Null until it is known, and when editing: the balance does not change then. */
    val balance: BigDecimal? = null,
    val loadError: AppError? = null,
    val original: CashMovement? = null,
    val fieldErrors: Map<OperationField, AppError> = emptyMap(),
    val touched: Boolean = false
) {
    val balanceAfter: BigDecimal? get() = balance?.let(form::balanceAfter)
    val lacksCash: Boolean get() = (balanceAfter?.signum() ?: 0) < 0
}

/** Adds a movement, or edits the date and note of the one whose id is in the route. */
@HiltViewModel
class CashFormViewModel @Inject constructor(
    private val cash: CashRepository,
    private val expenses: ExpenseRepository,
    files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val movementId: String? = saved[MOVEMENT_ID]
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
    val drafts = ReceiptDrafts(files, viewModelScope) { change -> edit { copy(receipts = change(receipts)) } }
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        val villaId = session.villa?.id ?: return
        loading?.cancel()
        mutableState.update { it.copy(loadError = null) }
        loading =
            viewModelScope.launch {
                try {
                    if (movementId != null) loadOriginal(movementId) else loadBalance(villaId)
                } catch (e: AppException) {
                    mutableState.update { it.copy(loadError = e.error) }
                }
            }
    }

    private suspend fun loadBalance(villaId: String) {
        val balance = expenses.cashBalance(villaId)
        mutableState.update { it.copy(balance = balance) }
    }

    /** Shows the server's version, unless the same version is already being edited. */
    private suspend fun loadOriginal(id: String) {
        val original = cash.movement(id)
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
                val result =
                    if (original != null) {
                        cash.update(original, content)
                    } else {
                        cash.saveNew(villaId, content, form.operationId)
                    }
                queue.add(villaId, OperationRef(OperationType.CASHBOX_TRANSACTION, result.id), form.receipts)
            } catch (e: AppException) {
                when (e.error) {
                    AppError.VERSION_CONFLICT -> loadOriginal(original?.id ?: throw e)
                    AppError.INSUFFICIENT_CASH -> refreshBalance(villaId)
                    AppError.SAVED_DIFFERENTLY -> {
                        // The person was told: saving once more is a movement of its own.
                        edit { copy(operationId = UUID.randomUUID().toString()) }
                        refreshBalance(villaId)
                    }
                    else -> Unit
                }
                throw e
            }
        }
    }

    /** The refusal matters more than a balance that cannot be read again. */
    private suspend fun refreshBalance(villaId: String) = try {
        loadBalance(villaId)
    } catch (_: AppException) {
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
