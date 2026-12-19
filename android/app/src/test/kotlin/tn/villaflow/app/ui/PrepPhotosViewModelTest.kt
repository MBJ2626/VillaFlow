package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import tn.villaflow.app.Phone
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepState
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.manager
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.preparation.PrepPhotosViewModel
import tn.villaflow.app.villa

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class PrepPhotosViewModelTest {
    private val session = PrepSession(
        "s1", "Arrivée", LocalDate.of(2026, 12, 22), null, null, PrepState.IN_PROGRESS, null, 1,
        Instant.parse("2026-12-18T08:00:00Z")
    )
    private val towels = PrepTask(
        "towels", "s1", "Chambre", 1, 1, "Serviettes", null, true, TaskState.TODO, null, null, null, 1
    )
    private val photo = Receipt("p1", "p1.jpg", "image/jpeg", "villa/p1.jpg")
    private val phone = Phone().apply {
        store.holds(
            snapshot().copy(
                prep = PrepData(listOf(session), listOf(towels)),
                receipts = mapOf("towels" to listOf(photo), "expense-1" to listOf(photo.copy(id = "r1")))
            )
        )
    }

    private fun TestScope.model(
        asManager: Boolean = true,
        handle: SavedStateHandle = SavedStateHandle()
    ): PrepPhotosViewModel {
        if (asManager) phone.villas.mine = villa to manager
        val app = with(phone) { open() }
        return PrepPhotosViewModel(handle, app.villa, phone.receipts, phone.receipts, app.sync, app.session)
            .also { advanceUntilIdle() }
    }

    @Test
    fun `both members see the photos of the tasks, and only those`() = runTest {
        val model = model(asManager = false)
        assertEquals(mapOf("towels" to listOf(photo)), model.state.value.saved)
    }

    @Test
    fun `the manager sends one or more photos of a task, in the background`() = runTest {
        val model = model()
        model.start("towels")
        model.drafts.add(listOf("a", "b"))
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), model.state.value.drafts.map { it.id })
        model.send()
        advanceUntilIdle()
        assertEquals(listOf("TASK towels a", "TASK towels b"), phone.receipts.queued)
        assertNull(model.state.value.taskId)
        assertTrue(phone.receipts.discarded.isEmpty(), "the files wait for their upload")
    }

    @Test
    fun `nothing chosen, nothing sent, since a photo is never required`() = runTest {
        val model = model()
        model.start("towels")
        model.send()
        assertTrue(phone.receipts.queued.isEmpty())
    }

    @Test
    fun `leaving without sending forgets the chosen photos`() = runTest {
        val model = model()
        model.start("towels")
        model.drafts.add(listOf("a"))
        advanceUntilIdle()
        model.cancel()
        advanceUntilIdle()
        assertEquals(listOf("a"), phone.receipts.discarded)
        assertTrue(model.state.value.drafts.isEmpty())
        assertTrue(phone.receipts.queued.isEmpty())
    }

    @Test
    fun `the owner adds photos too`() = runTest {
        val model = model(asManager = false)
        model.start("towels")
        model.drafts.add(listOf("a"))
        advanceUntilIdle()
        model.send()
        advanceUntilIdle()
        assertEquals(listOf("TASK towels a"), phone.receipts.queued)
    }

    @Test
    fun `the chosen photos survive Android closing the app behind the camera`() = runTest {
        val handle = SavedStateHandle()
        val first = model(handle = handle)
        first.start("towels")
        first.drafts.add(listOf("a"))
        advanceUntilIdle()
        val again = model(handle = handle)
        assertEquals("towels", again.state.value.taskId)
        assertEquals(listOf("a"), again.state.value.drafts.map { it.id })
    }
}
