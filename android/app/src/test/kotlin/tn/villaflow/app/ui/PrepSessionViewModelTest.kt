package tn.villaflow.app.ui

import androidx.lifecycle.SavedStateHandle
import java.math.BigDecimal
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
import tn.villaflow.app.domain.ChecklistForm
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.MoveDirection
import tn.villaflow.app.domain.PrepChecklistItem
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.PrepForm
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepState
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemContent
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.manager
import tn.villaflow.app.snapshot
import tn.villaflow.app.ui.preparation.PrepChecklistViewModel
import tn.villaflow.app.ui.preparation.PrepSessionViewModel
import tn.villaflow.app.ui.preparation.Shopped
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

    override suspend fun resolve(task: PrepTask) = record("resolve ${task.id}")

    override suspend fun setNote(task: PrepTask, note: String) = record("note ${task.id}")

    override suspend fun close(session: PrepSession) = record("close ${session.id}")

    override suspend fun reopen(session: PrepSession) = record("reopen ${session.id}")

    override suspend fun addChecklistItem(villaId: String, form: ChecklistForm, operationId: String) =
        record("checklist-add ${form.zone} ${form.title}")

    override suspend fun updateChecklistItem(item: PrepChecklistItem, form: ChecklistForm) =
        record("checklist-update ${item.id}")

    override suspend fun deactivateChecklistItem(item: PrepChecklistItem) = record("checklist-off ${item.id}")

    override suspend fun moveChecklistItem(item: PrepChecklistItem, direction: MoveDirection) =
        record("checklist-move ${item.id} $direction")

    override suspend fun moveChecklistZone(villaId: String, zone: String, direction: MoveDirection) =
        record("checklist-zone $zone $direction")

    override suspend fun renameChecklistZone(villaId: String, zone: String, name: String) =
        record("zone-rename $zone $name")

    override suspend fun deactivateChecklistZone(villaId: String, zone: String) = record("zone-off $zone")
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
    private val soap = StockItem(
        "soap",
        StockItemContent("Savon", "hyg", StockUnit.BOTTLE, BigDecimal.ONE, null, null, null, null),
        isArchived = false,
        version = 1,
        createdAt = Instant.parse("2026-12-01T08:00:00Z")
    )
    private val soapTask = PrepTask(
        "soap-task", "s1", "Salle de bain", 2, 1, "Savon", null, true, TaskState.TODO, null, null, null, 1,
        stockItemId = "soap"
    )
    private val phone = Phone().apply {
        store.holds(snapshot().copy(prep = PrepData(listOf(session), listOf(towels))))
    }

    /** The bathroom's soap task, and the shopping list as it stands. */
    private fun withSoap(vararg lines: ShoppingItem) = phone.store.holds(
        phone.store.onServer.copy(
            prep = PrepData(listOf(session), listOf(towels, soapTask)),
            stock = StockData(items = listOf(soap), shopping = lines.toList())
        )
    )

    private fun listed(state: ShoppingState) = ShoppingItem(
        "line", "soap", null, null, StockUnit.BOTTLE, ShoppingPriority.NORMAL, null, state, 1, "Karim",
        Instant.parse("2026-12-18T08:00:00Z")
    )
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
            phone.stock,
            clock
        ).also { advanceUntilIdle() }
    }

    @Test
    fun `a point dealt with moves to the dealt ones at once, with who and when, also once closed`() =
        runTest {
            val flagged = towels.copy(flag = FlagReason.REPAIR)
            phone.store.holds(
                phone.store.onServer.copy(
                    prep = PrepData(listOf(session.copy(state = PrepState.READY)), listOf(flagged))
                )
            )
            val model = model()
            assertTrue(model.state.value.canResolve)
            model.resolve(model.state.value.tasks.single())
            advanceUntilIdle()
            val points = model.state.value.points
            assertTrue(points.toDeal.isEmpty())
            val dealt = points.dealt.single()
            assertEquals(FlagReason.REPAIR, dealt.resolved)
            assertEquals(manager.userId, dealt.resolvedBy)
            assertEquals(Instant.parse("2026-12-18T09:00:00Z"), dealt.resolvedAt)
            assertEquals(listOf("resolve towels"), repository.calls)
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
    fun `the owner ticks and adds tasks like the manager`() = runTest {
        val state = model(asManager = false).state.value
        assertTrue(state.loaded)
        assertEquals(listOf("towels"), state.tasks.map { it.id })
        assertTrue(state.canTick)
        assertTrue(state.canAdd)
    }

    @Test
    fun `the manager ticks while the preparation is in progress`() = runTest {
        assertTrue(model().state.value.canTick)
    }

    @Test
    fun `adding a product not listed yet puts it on the shopping list, and nothing else`() = runTest {
        withSoap()
        val model = model()
        model.addToShopping(soapTask)
        advanceUntilIdle()
        assertEquals(1, phone.stock.calls.size)
        assertTrue(phone.stock.calls.single().startsWith("shop "))
        assertTrue(phone.stock.calls.single().contains(" soap "))
        assertEquals(Shopped("soap-task", "soap", null, added = true), model.state.value.shopped)
        assertTrue(repository.calls.isEmpty(), "no flag until the manager says so")
    }

    @Test
    fun `a product already listed opens its line instead of a second one`() = runTest {
        withSoap(listed(ShoppingState.BOUGHT))
        val model = model()
        model.addToShopping(soapTask)
        advanceUntilIdle()
        assertTrue(phone.stock.calls.isEmpty())
        assertEquals(Shopped("soap-task", "soap", "line", added = false), model.state.value.shopped)
    }

    @Test
    fun `listed by the other phone a moment ago, the line is opened`() = runTest {
        withSoap()
        val model = model()
        phone.stock.failure = AppError.ALREADY_LISTED
        model.addToShopping(soapTask)
        advanceUntilIdle()
        val shopped = model.state.value.shopped!!
        assertFalse(shopped.added)
        assertEquals(null, model.state.value.error, "not an error: the product is on the list")
    }

    @Test
    fun `the manager may mark the task to see to, because the product is missing`() = runTest {
        withSoap()
        val model = model()
        model.addToShopping(soapTask)
        advanceUntilIdle()
        model.forgetShopped(flagMissing = true)
        advanceUntilIdle()
        assertEquals(listOf("flag soap-task MISSING_PRODUCT"), repository.calls)
        assertEquals(null, model.state.value.shopped)
    }

    @Test
    fun `the owner may mark the task to see to as well`() = runTest {
        withSoap()
        val model = model(asManager = false)
        model.addToShopping(soapTask)
        advanceUntilIdle()
        model.forgetShopped(flagMissing = true)
        advanceUntilIdle()
        assertEquals(1, phone.stock.calls.size)
        assertEquals(listOf("flag soap-task MISSING_PRODUCT"), repository.calls)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcher::class)
class PrepChecklistRoomsTest {
    private val clock = clockAt("2026-12-18T09:00:00Z")
    private fun item(id: String, zone: String) =
        PrepChecklistItem(id, zone, 1, 1, id, null, true, null, true, 1)
    private val phone = Phone().apply {
        store.holds(
            snapshot().copy(
                prep = PrepData(checklist = listOf(item("sink", "Cuisine"), item("bed", "Chambre")))
            )
        )
    }
    private val repository = FakePreparation()

    private fun TestScope.model(): PrepChecklistViewModel {
        phone.villas.mine = villa to manager
        val app = with(phone) { open(clock) }
        return PrepChecklistViewModel(app.villa, app.sync, repository, app.session).also {
            advanceUntilIdle()
        }
    }

    @Test
    fun `a room is added with its first task, renamed or removed as a whole`() = runTest {
        val model = model()
        model.addZone(" Piscine ", "Nettoyer le bassin")
        advanceUntilIdle()
        model.renameZone("Cuisine", "Cuisine d'été")
        advanceUntilIdle()
        model.removeZone("Chambre")
        advanceUntilIdle()
        assertEquals(
            listOf(
                "checklist-add Piscine Nettoyer le bassin",
                "zone-rename Cuisine Cuisine d'été",
                "zone-off Chambre"
            ),
            repository.calls
        )
    }

    @Test
    fun `a new room never takes the name of another, and keeping the name sends nothing`() = runTest {
        val model = model()
        model.addZone("cuisine", "Vider le frigo")
        assertEquals(AppError.ZONE_EXISTS, model.submit.value.error)
        model.forgetError()
        model.renameZone("Cuisine", "Cuisine ")
        model.renameZone("Cuisine", " ")
        assertEquals(AppError.ZONE_REQUIRED, model.submit.value.error)
        advanceUntilIdle()
        assertTrue(repository.calls.isEmpty())
    }
}
