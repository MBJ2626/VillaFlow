package tn.villaflow.app.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.FakeNotifications
import tn.villaflow.app.Phone
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.PushTokens
import tn.villaflow.app.manager
import tn.villaflow.app.notification
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.notifications.NotificationSettingsViewModel
import tn.villaflow.app.ui.notifications.NotificationsViewModel
import tn.villaflow.app.villa

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class NotificationViewModelsTest {
    private val phone = Phone()
    private val repository = FakeNotifications(phone.store)
    private val noPush =
        object : PushTokens {
            override val isAvailable = false

            override suspend fun current() = error("No Firebase")

            override suspend fun forget() = Unit
        }

    @Test
    fun `opening one marks it read, once`() = runTest {
        phone.store.holds(snapshot(notifications = listOf(notification("a"), notification("b"))))
        val app = with(phone) { open() }
        val model =
            NotificationsViewModel(
                app.villa,
                app.sync,
                app.session,
                repository,
                clockAt("2026-12-16T09:00:00Z")
            )
        advanceUntilIdle()
        model.onOpened(model.state.value.notifications.first())
        advanceUntilIdle()
        assertEquals(listOf(true, false), model.state.value.notifications.map { it.isRead })
        model.onOpened(model.state.value.notifications.first())
        advanceUntilIdle()
        assertEquals(listOf("read a"), repository.calls)
    }

    @Test
    fun `marking all stops at the latest on screen, and says when it fails`() = runTest {
        phone.store.holds(
            snapshot(
                notifications =
                listOf(notification("b", at = "2026-12-16T08:30:00Z"), notification("a"))
            )
        )
        val app = with(phone) { open() }
        val model =
            NotificationsViewModel(
                app.villa,
                app.sync,
                app.session,
                repository,
                clockAt("2026-12-16T09:00:00Z")
            )
        advanceUntilIdle()
        repository.failure = AppError.NETWORK
        model.markAllRead()
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, model.state.value.error)
        assertTrue(model.state.value.hasUnread)
        model.markAllRead()
        advanceUntilIdle()
        assertNull(model.state.value.error)
        assertFalse(model.state.value.hasUnread)
        assertEquals("read all 2026-12-16T08:30:00Z", repository.calls.last())
    }

    @Test
    fun `a switch that the server refuses comes back`() = runTest {
        repository.disabled += NotificationType.COMMENT_ADDED
        val app = with(phone) { open() }
        val model = NotificationSettingsViewModel(repository, app.session, noPush)
        assertNull(model.state.value.disabled)
        advanceUntilIdle()
        assertEquals(setOf(NotificationType.COMMENT_ADDED), model.state.value.disabled)
        repository.failure = AppError.NETWORK
        model.setEnabled(NotificationType.COMMENT_ADDED, true)
        assertEquals(emptySet<NotificationType>(), model.state.value.disabled)
        advanceUntilIdle()
        assertEquals(setOf(NotificationType.COMMENT_ADDED), model.state.value.disabled)
        assertEquals(AppError.NETWORK, model.state.value.error)
        model.setEnabled(NotificationType.CASH_LOW, false)
        advanceUntilIdle()
        assertEquals("CASH_LOW false owner", repository.calls.last())
        assertNull(model.state.value.error)
    }

    @Test
    fun `the manager is not offered what only the owner receives`() = runTest {
        phone.villas.mine = villa to manager
        val app = with(phone) { open() }
        val model = NotificationSettingsViewModel(repository, app.session, noPush)
        assertFalse(NotificationType.ADVANCE_CREATED in model.state.value.types)
        assertEquals(NotificationType.entries.size - 1, model.state.value.types.size)
    }
}
