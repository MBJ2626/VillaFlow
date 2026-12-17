package tn.villaflow.app.domain

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

/** Decides the root screen. */
sealed interface SessionState {
    data object Loading : SessionState

    data object SignedOut : SessionState

    data object NeedsName : SessionState

    data class NeedsVilla(val invitations: List<ReceivedInvitation>) : SessionState

    data class Ready(val villa: Villa, val me: Member) : SessionState

    data class Failed(val error: AppError) : SessionState
}

@Singleton
class SessionStore @Inject constructor(
    auth: AuthRepository,
    private val villas: VillaRepository,
    private val store: VillaStore,
    scope: CoroutineScope
) {
    private val refreshes = MutableStateFlow(0)
    private var lastKnown: SessionState = SessionState.Loading

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<SessionState> =
        combine(auth.signedIn.distinctUntilChanged(), refreshes) { signedIn, _ -> signedIn }
            .transformLatest { signedIn ->
                // The villa already on the phone does not wait for the network, nor for a session that
                // can only be renewed with it.
                if (signedIn != false && !lastKnown.isUsable()) {
                    store.membership()?.let { (villa, me) ->
                        lastKnown = SessionState.Ready(villa, me)
                        emit(lastKnown)
                    }
                }
                val next =
                    when (signedIn) {
                        // Also null for a moment when the app returns to the front: what is on screen,
                        // such as an expense being typed, must survive it.
                        null -> if (lastKnown.isUsable()) lastKnown else SessionState.Loading
                        false -> {
                            store.forget()
                            SessionState.SignedOut
                        }
                        true -> {
                            if (lastKnown is SessionState.SignedOut || lastKnown is SessionState.Failed) {
                                emit(SessionState.Loading)
                            }
                            load()
                        }
                    }
                lastKnown = next
                emit(next)
            }.stateIn(scope, SharingStarted.Eagerly, SessionState.Loading)

    /** The villa on screen, once there is one. */
    val villa: Villa? get() = (state.value as? SessionState.Ready)?.villa

    val me: Member? get() = (state.value as? SessionState.Ready)?.me

    /** Reads the membership again: after an onboarding step, or when the app comes back to front. */
    fun refresh() = refreshes.update { it + 1 }

    private suspend fun load(): SessionState = try {
        if (villas.myName().isBlank()) {
            SessionState.NeedsName
        } else {
            val mine = villas.myVilla()
            if (mine == null) {
                store.forget()
                SessionState.NeedsVilla(villas.receivedInvitations())
            } else {
                val (villa, me) = mine
                store.remember(villa, me)
                SessionState.Ready(villa, me)
            }
        }
    } catch (e: AppException) {
        // A lost connection must not hide what is already on screen.
        if (e.error.isTemporary && lastKnown.isUsable()) lastKnown else SessionState.Failed(e.error)
    }

    private fun SessionState.isUsable() =
        this is SessionState.Ready || this is SessionState.NeedsVilla || this is SessionState.NeedsName
}
