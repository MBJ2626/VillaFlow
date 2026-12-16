package tn.villaflow.app.ui.home

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.ui.SubmitViewModel

data class OverviewState(val overview: VillaOverview? = null, val error: AppError? = null)

/** Members and setup steps of the current villa, for the home and settings screens. */
@HiltViewModel
class VillaViewModel @Inject constructor(
    private val villas: VillaRepository,
    private val auth: AuthRepository,
    private val session: SessionStore
) : SubmitViewModel() {
    private val mutableOverview = MutableStateFlow(OverviewState())
    val overview: StateFlow<OverviewState> = mutableOverview.asStateFlow()
    private var loading: Job? = null

    fun load() {
        val villaId = villaId() ?: return
        loading?.cancel()
        loading =
            viewModelScope.launch {
                mutableOverview.value =
                    try {
                        OverviewState(villas.overview(villaId))
                    } catch (e: AppException) {
                        mutableOverview.value.copy(error = e.error)
                    }
            }
    }

    fun removeManager(userId: String) {
        val villaId = villaId() ?: return
        send {
            villas.removeManager(villaId, userId)
            load()
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    private fun villaId() = (session.state.value as? SessionState.Ready)?.villa?.id
}
