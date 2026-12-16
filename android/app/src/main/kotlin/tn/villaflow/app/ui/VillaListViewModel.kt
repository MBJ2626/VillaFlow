package tn.villaflow.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData

/** [loaded] is false until this phone has read the villa once: only then can an [error] hide the rest. */
data class Reading(val loaded: Boolean = false, val refreshing: Boolean = false, val error: AppError? = null)

/** A screen that shows the villa kept on the phone. It follows every change by itself. */
abstract class VillaListViewModel(private val villa: CurrentVilla, private val sync: Synchronizer) :
    ViewModel() {
    private val mutableReading = MutableStateFlow(Reading(loaded = villa.data.value != null))
    val reading: StateFlow<Reading> = mutableReading.asStateFlow()

    init {
        viewModelScope.launch {
            combine(villa.data, sync.state) { data, sync -> (data != null) to sync.error }
                .collect { (loaded, error) ->
                    mutableReading.update { it.copy(loaded = loaded, error = error.takeUnless { loaded }) }
                }
        }
    }

    protected fun follow(show: (VillaData) -> Unit) {
        viewModelScope.launch { villa.data.filterNotNull().collect { show(it) } }
    }

    /** Asked by hand: the app already does it when something changes. */
    fun refresh() {
        viewModelScope.launch {
            mutableReading.update { it.copy(refreshing = true) }
            sync.synchronize()
            mutableReading.update { it.copy(refreshing = false) }
        }
    }
}
