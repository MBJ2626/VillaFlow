package tn.villaflow.app.ui.preparation

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.ChecklistForm
import tn.villaflow.app.domain.ChecklistZone
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.MoveDirection
import tn.villaflow.app.domain.PrepChecklistItem
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.activeZones
import tn.villaflow.app.ui.SubmitViewModel

data class ChecklistScreenState(
    val loaded: Boolean = false,
    val zones: List<ChecklistZone> = emptyList(),
    val stock: StockData = StockData()
) {
    /** The products a task may point to: those of the villa still in use, by name. */
    val products: List<StockItem> get() = stock.items.filterNot {
        it.isArchived
    }.sortedBy { it.name.lowercase() }
}

/** The villa's checklist, edited by both members. Online only: each change goes to the server at once. */
@HiltViewModel
class PrepChecklistViewModel @Inject constructor(
    villa: CurrentVilla,
    private val sync: Synchronizer,
    private val repository: PreparationRepository,
    private val session: SessionStore
) : SubmitViewModel() {
    private val mutableState = MutableStateFlow(ChecklistScreenState())
    val state: StateFlow<ChecklistScreenState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            villa.data.filterNotNull().collect { data ->
                mutableState.value = ChecklistScreenState(true, data.prep.checklist.activeZones(), data.stock)
            }
        }
    }

    /** Adds a task when [item] is null, changes it otherwise. */
    fun save(item: PrepChecklistItem?, form: ChecklistForm) {
        form.error()?.let { return reject(it) }
        val villaId = session.villa?.id ?: return reject(AppError.NOT_A_MEMBER)
        val operationId = UUID.randomUUID().toString()
        write {
            if (item == null) {
                repository.addChecklistItem(villaId, form, operationId)
            } else {
                repository.updateChecklistItem(item, form)
            }
        }
    }

    fun deactivate(item: PrepChecklistItem) = write { repository.deactivateChecklistItem(item) }

    fun move(item: PrepChecklistItem, direction: MoveDirection) =
        write { repository.moveChecklistItem(item, direction) }

    fun moveZone(zone: String, direction: MoveDirection) {
        val villaId = session.villa?.id ?: return reject(AppError.NOT_A_MEMBER)
        write { repository.moveChecklistZone(villaId, zone, direction) }
    }

    /** A new room is its first task: the server has no room without one. */
    fun addZone(name: String, firstTask: String) {
        if (state.value.zones.any { it.name.equals(name.trim(), ignoreCase = true) }) {
            return reject(AppError.ZONE_EXISTS)
        }
        save(null, ChecklistForm(zone = name.trim(), title = firstTask))
    }

    fun renameZone(zone: String, name: String) {
        val villaId = session.villa?.id ?: return reject(AppError.NOT_A_MEMBER)
        if (name.isBlank()) return reject(AppError.ZONE_REQUIRED)
        if (name.trim() == zone) return
        write { repository.renameChecklistZone(villaId, zone, name) }
    }

    fun removeZone(zone: String) {
        val villaId = session.villa?.id ?: return reject(AppError.NOT_A_MEMBER)
        write { repository.deactivateChecklistZone(villaId, zone) }
    }

    fun forgetError() = reset()

    /** The next reading brings the server's version, and with it the new versions of the items. */
    private fun write(block: suspend () -> Unit) = send {
        try {
            block()
        } finally {
            sync.refresh()
        }
    }
}
