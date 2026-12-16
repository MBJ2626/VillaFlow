package tn.villaflow.app.ui.categories

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.ui.SubmitViewModel

data class CategoriesState(val categories: List<Category>? = null, val error: AppError? = null)

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val categories: CategoryRepository,
    private val villas: VillaRepository,
    private val session: SessionStore
) : SubmitViewModel() {
    private val mutableState = MutableStateFlow(CategoriesState())
    val state: StateFlow<CategoriesState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                read()
            } catch (e: AppException) {
                mutableState.update { it.copy(error = e.error) }
            }
        }
    }

    private suspend fun read() {
        val villaId = session.villa?.id ?: return
        mutableState.value = CategoriesState(categories.categories(villaId))
    }

    /** [onSaved] closes the dialog. */
    fun save(category: Category?, name: String, icon: String, onSaved: () -> Unit) {
        val villaId = session.villa?.id ?: return
        if (name.isBlank()) return reject(AppError.NAME_REQUIRED)
        change {
            if (category == null) {
                val last = state.value.categories.orEmpty().maxOfOrNull { it.sortOrder } ?: 0
                categories.add(
                    villaId,
                    Category(UUID.randomUUID().toString(), name.trim(), icon, last + 1, true)
                )
            } else {
                categories.update(category.copy(name = name.trim(), icon = icon))
            }
            onSaved()
        }
    }

    fun setActive(category: Category, active: Boolean) =
        change { categories.update(category.copy(isActive = active)) }

    /** One step up (-1) or down (+1) among the active categories, the only ones shown in order. */
    fun move(category: Category, step: Int) {
        val all = state.value.categories ?: return
        val active = all.filter { it.isActive }.toMutableList()
        val from = active.indexOfFirst { it.id == category.id }
        val to = from + step
        if (from < 0 || to !in active.indices) return
        active.add(to, active.removeAt(from))
        change {
            (active + all.filterNot { it.isActive }).forEachIndexed { index, moved ->
                if (moved.sortOrder != index + 1) categories.update(moved.copy(sortOrder = index + 1))
            }
        }
    }

    fun letManagerChange(allowed: Boolean) = send {
        villas.updateVilla((session.villa ?: return@send).copy(managerCanManageCategories = allowed))
        session.refresh()
    }

    fun forgetError() = reset()

    /** Reads the list again even after a failure: part of the change may have reached the server. */
    private fun change(block: suspend () -> Unit) = send {
        try {
            block()
        } catch (e: AppException) {
            if (e.error != AppError.NETWORK) read()
            throw e
        }
        read()
    }
}
