package tn.villaflow.app.ui.notifications

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Notification
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.ui.VillaListViewModel

data class NotificationsState(
    val today: LocalDate,
    val notifications: List<Notification> = emptyList(),
    val error: AppError? = null
) {
    val hasUnread: Boolean get() = notifications.any { !it.isRead }
}

@HiltViewModel
class NotificationsViewModel @Inject constructor(
    villa: CurrentVilla,
    private val sync: Synchronizer,
    private val session: SessionStore,
    private val repository: NotificationRepository,
    private val clock: Clock
) : VillaListViewModel(villa, sync) {
    private val mutableState = MutableStateFlow(NotificationsState(LocalDate.now(clock)))
    val state: StateFlow<NotificationsState> = mutableState.asStateFlow()

    init {
        follow { data -> mutableState.update { it.copy(notifications = data.notifications) } }
    }

    fun onShown() = mutableState.update { it.copy(today = LocalDate.now(clock)) }

    /** Opening matters more than marking: without network it stays unread, and nothing is said. */
    fun onOpened(notification: Notification) {
        if (notification.isRead) return
        viewModelScope.launch {
            try {
                repository.markRead(notification.id)
                sync.refresh()
            } catch (_: AppException) {
                return@launch
            }
        }
    }

    fun markAllRead() {
        val villaId = session.villa?.id ?: return
        val latest = state.value.notifications.firstOrNull() ?: return
        viewModelScope.launch {
            val error =
                try {
                    repository.markAllRead(villaId, latest.createdAt)
                    sync.refresh()
                    null
                } catch (e: AppException) {
                    e.error
                }
            mutableState.update { it.copy(error = error) }
        }
    }
}
