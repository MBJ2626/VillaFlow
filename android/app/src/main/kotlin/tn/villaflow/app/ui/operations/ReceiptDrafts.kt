package tn.villaflow.app.ui.operations

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.ReceiptFiles

data class DraftsState(val importing: Boolean = false, val error: AppError? = null)

/** The receipts of a form being typed. The list itself lives in the form: [change] edits it there. */
class ReceiptDrafts(
    private val files: ReceiptFiles,
    private val scope: CoroutineScope,
    /** Receipts of a refused operation being corrected: it still needs them if nothing is saved. */
    private val owned: () -> Set<String> = { emptySet() },
    private val change: ((List<DraftReceipt>) -> List<DraftReceipt>) -> Unit
) {
    private val mutableState = MutableStateFlow(DraftsState())
    val state: StateFlow<DraftsState> = mutableState.asStateFlow()

    fun add(uris: List<String>) {
        if (uris.isEmpty()) return
        mutableState.value = DraftsState(importing = true)
        scope.launch {
            uris.forEach { uri ->
                try {
                    val receipt = files.import(uri)
                    change { it + receipt }
                } catch (e: AppException) {
                    mutableState.update { it.copy(error = e.error) }
                }
            }
            mutableState.update { it.copy(importing = false) }
        }
    }

    fun newPhoto() = files.newPhoto()

    fun noCamera() = mutableState.update { it.copy(error = AppError.NO_CAMERA) }

    fun remove(receipt: DraftReceipt) {
        if (receipt.id !in owned()) files.discard(receipt)
        change { it - receipt }
    }

    fun fileOf(receipt: DraftReceipt) = files.draft(receipt)

    /** Leaving without saving. */
    fun discard(receipts: List<DraftReceipt>) =
        receipts.filterNot { it.id in owned() }.forEach(files::discard)
}
