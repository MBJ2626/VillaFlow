package tn.villaflow.app.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.Phone
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.QueueState
import tn.villaflow.app.domain.SyncStatus
import tn.villaflow.app.newExpense
import tn.villaflow.app.owner
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.sync.SyncViewModel

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class SyncViewModelTest {
    private val phone = Phone().apply { store.holds(snapshot()) }
    private val refused =
        queued(newExpense("op", "500"), QueueState.REFUSED, error = AppError.INSUFFICIENT_CASH)

    private fun TestScope.model(): Pair<SyncViewModel, Phone.App> {
        val app = with(phone) { open() }
        return SyncViewModel(app.villa, app.sync).also { advanceUntilIdle() } to app
    }

    @Test
    fun `an expense refused for lack of cash can become an advance in one tap`() = runTest {
        phone.store.queue.value = listOf(refused)
        val (model, app) = model()
        assertEquals(SyncStatus.REFUSED, model.state.value.sync.status)
        assertTrue(model.state.value.canSwitchToManager(refused))
        model.switchToManager(refused)
        advanceUntilIdle()
        assertEquals(listOf("create op 500.000 MANAGER_PERSONAL op"), phone.expenses.calls)
        app.sync.synchronize()
        assertTrue(phone.store.queue.value.isEmpty())
    }

    @Test
    fun `the switch is only offered when it can help`() = runTest {
        phone.store.holds(snapshot(members = listOf(owner)))
        phone.store.queue.value = listOf(refused)
        val (model) = model()
        assertFalse(model.state.value.canSwitchToManager(refused), "no manager")
        val state = model.state.value.copy(hasManager = true)
        assertFalse(state.canSwitchToManager(refused.copy(error = AppError.CATEGORY_INVALID)))
        val personal = newExpense("op", "5", source = FundingSource.MANAGER_PERSONAL)
        assertFalse(state.canSwitchToManager(refused.copy(operation = personal)))
    }

    @Test
    fun `a deleted operation leaves the phone and never reaches the server`() = runTest {
        phone.store.queue.value = listOf(refused)
        val (model, app) = model()
        model.delete(refused)
        advanceUntilIdle()
        app.sync.synchronize()
        assertTrue(model.state.value.refused.isEmpty())
        assertTrue(phone.expenses.calls.isEmpty())
    }
}
