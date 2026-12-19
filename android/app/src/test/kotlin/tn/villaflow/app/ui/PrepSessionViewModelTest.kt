package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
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
import tn.villaflow.app.Recorder
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.PrepForm
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepState
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.manager
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.preparation.PrepSessionViewModel
import tn.villaflow.app.villa

/** Answers when the test says so, to see the screen while a change is on its way. */
private class FakePreparation :
    Recorder(),
    PreparationRepository {
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun start(villaId: String, form: PrepForm, operationId: String) =
        throw AppException(AppError.UNKNOWN)

    override suspend fun update(session: PrepSession, form: PrepForm) = record("update ${session.id}")

    override suspend fun addTask(
        sessionId: String,
        zone: String,
        title: String,
        isRequired: Boolean,
        operationId: String
    ) = record("add $zone $title")

    override suspend fun setState(task: PrepTask, state: TaskState, naReason: String?) {
        gate?.await()
        record("state ${task.id} $state")
    }

    override suspend fun flag(task: PrepTask, reason: FlagReason?) = record("flag ${task.id} $reason")

    override suspend fun setNote(task: PrepTask, note: String) = record("note ${task.id}")

    override suspend fun close(session: PrepSession) = record("close ${session.id}")

    override suspend fun reopen(session: PrepSession) = record("reopen ${session.id}")
}

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class PrepSessionViewModelTest {
    private val clock = clockAt("2026-12-18T09:00:00Z")
    private val session = PrepSession(
        "s1",
        "Arrivée",
        LocalDate.of(2026, 12, 22),
        null,
        null,
        PrepState.IN_PROGRESS,
        null,
        1,
        Instant.parse("2026-12-18T08:00:00Z")
    )
    private val towels = PrepTask(
        "towels", "s1", "Chambre", 1, 1, "Serviettes", null, true, TaskState.TODO, null, null, null, 1
    )
    private val phone = Phone().apply {
        store.holds(snapshot().copy(prep = PrepData(listOf(session), listOf(towels))))
    }
    private val repository = FakePreparation()

    private fun TestScope.model(asManager: Boolean = true): PrepSessionViewModel {
        if (asManager) phone.villas.mine = villa to manager
        val app = with(phone) { open(clock) }
        return PrepSessionViewModel(
            SavedStateHandle(mapOf("sessionId" to "s1")),
            app.villa,
            app.sync,
            repository,
            app.session,
            clock
        ).also { advanceUntilIdle() }
    }

    @Test
    fun `a tick shows at once and is marked as being sent until the server answers`() = runTest {
        val model = model()
        repository.gate = CompletableDeferred()
        model.toggle(towels)
        advanceUntilIdle()
        assertEquals(TaskState.DONE, model.state.value.tasks.single().state)
        assertEquals(setOf("towels"), model.state.value.sending)

        repository.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("state towels DONE"), repository.calls)
        assertTrue(model.state.value.sending.isEmpty())
    }

    @Test
    fun `a refused tick goes back and says why`() = runTest {
        val model = model()
        repository.failure = AppError.VERSION_CONFLICT
        model.toggle(towels)
        advanceUntilIdle()
        val state = model.state.value
        assertEquals(TaskState.TODO, state.tasks.single().state)
        assertTrue(state.sending.isEmpty())
        assertEquals(AppError.VERSION_CONFLICT, state.error)
    }

    @Test
    fun `the progress counts the tick being sent`() = runTest {
        val model = model()
        repository.gate = CompletableDeferred()
        model.toggle(towels)
        advanceUntilIdle()
        assertTrue(model.state.value.progress.isComplete)
        repository.gate!!.complete(Unit)
    }

    @Test
    fun `the owner sees the tasks without ticking them`() = runTest {
        val state = model(asManager = false).state.value
        assertTrue(state.loaded)
        assertEquals(listOf("towels"), state.tasks.map { it.id })
        assertFalse(state.canTick)
        assertTrue(state.canAdd)
    }

    @Test
    fun `the manager ticks while the preparation is in progress`() = runTest {
        assertTrue(model().state.value.canTick)
    }
}
