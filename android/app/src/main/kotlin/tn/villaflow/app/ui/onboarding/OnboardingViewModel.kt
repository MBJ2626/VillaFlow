package tn.villaflow.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.ui.SubmitViewModel

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val villas: VillaRepository,
    private val auth: AuthRepository,
    private val session: SessionStore,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    fun saveName(name: String) {
        if (name.isBlank()) return reject(AppError.NAME_REQUIRED)
        send {
            villas.saveMyName(name.trim())
            session.refresh()
        }
    }

    fun createVilla(name: String, address: String) {
        if (name.isBlank()) return reject(AppError.NAME_REQUIRED)
        // One id for this screen: sending again after a lost answer cannot create a second villa.
        val operationId = saved[OPERATION] ?: UUID.randomUUID().toString().also { saved[OPERATION] = it }
        send {
            villas.createVilla(name.trim(), address.trim().ifEmpty { null }, operationId)
            session.refresh()
        }
    }

    fun accept(invitationId: String) = send {
        try {
            villas.acceptInvitation(invitationId)
        } catch (e: AppException) {
            // Replaced or expired meanwhile: show what is still valid next to the message.
            if (e.error != AppError.NETWORK) session.refresh()
            throw e
        }
        session.refresh()
    }

    fun checkInvitations() = session.refresh()

    /** This model outlives the account: the next person must not inherit its operation or its error. */
    fun signOut() {
        saved.remove<String>(OPERATION)
        reset()
        viewModelScope.launch { auth.signOut() }
    }

    private companion object {
        const val OPERATION = "createVilla"
    }
}
