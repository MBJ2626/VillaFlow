package tn.villaflow.app.ui.home

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.ui.SubmitViewModel

data class OverviewState(
    val overview: VillaOverview? = null,
    /** Operations the server has not accepted: signing out would keep them from leaving. */
    val unsent: Int = 0,
    val error: AppError? = null
)

/** Members and setup steps of the current villa, for the settings. */
@HiltViewModel
class VillaViewModel @Inject constructor(
    private val villas: VillaRepository,
    private val auth: AuthRepository,
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    private val session: SessionStore
) : SubmitViewModel() {
    private val mutableOverview = MutableStateFlow(OverviewState())
    val overview: StateFlow<OverviewState> = mutableOverview.asStateFlow()

    init {
        viewModelScope.launch {
            combine(villa.data, sync.state) { data, sync ->
                OverviewState(data?.overview, data?.queue.orEmpty().size, sync.error.takeIf { data == null })
            }.collect { mutableOverview.value = it }
        }
    }

    fun load() = sync.wake()

    fun removeManager(userId: String) {
        val villaId = session.villa?.id ?: return
        send {
            villas.removeManager(villaId, userId)
            sync.refresh()
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
