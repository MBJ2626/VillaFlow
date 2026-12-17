package tn.villaflow.app.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.PushTokens
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionStore

data class NotificationSettingsState(
    val types: List<NotificationType>,
    /** False in a build without Firebase: nothing arrives while the app is closed. */
    val reachesPhone: Boolean,
    /** Null until the server has answered. */
    val disabled: Set<NotificationType>? = null,
    /** Being sent. */
    val saving: Set<NotificationType> = emptySet(),
    val error: AppError? = null
)

@HiltViewModel
class NotificationSettingsViewModel @Inject constructor(
    private val repository: NotificationRepository,
    private val session: SessionStore,
    tokens: PushTokens
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(
            NotificationSettingsState(
                // Only the owner is told about new advances.
                NotificationType.entries.filter {
                    it != NotificationType.ADVANCE_CREATED || session.me?.role == Role.OWNER
                },
                tokens.isAvailable
            )
        )
    val state: StateFlow<NotificationSettingsState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val villaId = session.villa?.id ?: return
        mutableState.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                val disabled = repository.disabledTypes(villaId)
                mutableState.update { it.copy(disabled = disabled) }
            } catch (e: AppException) {
                mutableState.update { it.copy(error = e.error) }
            }
        }
    }

    /** The switch moves at once, and comes back if the server did not accept. */
    fun setEnabled(type: NotificationType, enabled: Boolean) {
        val villaId = session.villa?.id ?: return
        val me = session.me ?: return
        if (type in state.value.saving) return
        mutableState.update { it.with(type, enabled).copy(saving = it.saving + type, error = null) }
        viewModelScope.launch {
            try {
                repository.setEnabled(villaId, me.userId, type, enabled)
            } catch (e: AppException) {
                mutableState.update { it.with(type, !enabled).copy(error = e.error) }
            }
            mutableState.update { it.copy(saving = it.saving - type) }
        }
    }

    private fun NotificationSettingsState.with(type: NotificationType, enabled: Boolean) =
        copy(disabled = disabled.orEmpty().let { if (enabled) it - type else it + type })
}
