package tn.villaflow.app.domain

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import tn.villaflow.app.FakeAdvances
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeCash
import tn.villaflow.app.FakeConnectivity
import tn.villaflow.app.FakeExpenses
import tn.villaflow.app.FakeReceipts
import tn.villaflow.app.FakeSignals
import tn.villaflow.app.FakeStock
import tn.villaflow.app.FakeStore
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.newExpense
import tn.villaflow.app.queued
import tn.villaflow.app.snapshot

@OptIn(ExperimentalCoroutinesApi::class)
class SynchronizerTest {
    private val villas = FakeVillas()
    private val expenses = FakeExpenses()
    private val receipts = FakeReceipts()
    private val store = FakeStore()
    private val connectivity = FakeConnectivity()
    private val signals = FakeSignals()
    private lateinit var session: SessionStore

    private fun TestScope.synchronizer(): Synchronizer {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        session = SessionStore(FakeAuth(true), villas, store, scope)
        val outbox =
            Outbox(
                store,
                OperationSender(expenses, FakeCash(), FakeAdvances(), FakeStock(), receipts),
                receipts,
                connectivity,
                {},
                session,
                Clock.fixed(Instant.parse("2026-12-16T09:00:00Z"), ZoneId.of("Africa/Tunis"))
            )
        return Synchronizer(
            store,
            outbox,
            connectivity,
            signals,
            session,
            CurrentVilla(session, store, scope)
        )
    }

    private fun TestScope.started(): Synchronizer = synchronizer().also {
        backgroundScope.launch { it.run() }
        runCurrent()
    }

    private suspend fun Synchronizer.status() = currentState().status

    @Test
    fun `reads the villa when the app opens`() = runTest {
        val sync = started()
        assertEquals(1, store.reads)
        assertEquals(SyncStatus.UP_TO_DATE, sync.status())
    }

    @Test
    fun `sends what waits as soon as the network is back, then reads`() = runTest {
        connectivity.online.value = false
        store.snapshot.value = snapshot()
        store.queue.value = listOf(queued(newExpense("a", "10")))
        val sync = started()
        assertEquals(0, store.reads)
        assertEquals(SyncStatus.OFFLINE, sync.status())
        connectivity.online.value = true
        runCurrent()
        assertEquals(1, expenses.calls.size)
        assertEquals(1, store.reads)
        assertEquals(SyncStatus.UP_TO_DATE, sync.status())
    }

    @Test
    fun `a change made by the other member is read at once`() = runTest {
        started()
        signals.flow.emit(ChangeSignal.DATA)
        runCurrent()
        assertEquals(2, store.reads)
    }

    @Test
    fun `a change during a reading leads to another one`() = runTest {
        store.readingTakes = 1_000
        started()
        signals.flow.emit(ChangeSignal.DATA)
        runCurrent()
        signals.flow.emit(ChangeSignal.DATA)
        advanceTimeBy(5_000)
        assertEquals(2, store.reads, "both changes are covered by one new reading")
    }

    @Test
    fun `a failure is tried again later and later, the network coming back does not wait`() = runTest {
        store.failure = AppError.SERVER_UNAVAILABLE
        store.keepFailing = true
        val sync = started()
        assertEquals(SyncStatus.STALE, sync.status())
        advanceTimeBy(2_001)
        assertEquals(2, store.reads)
        advanceTimeBy(4_000)
        assertEquals(2, store.reads)
        advanceTimeBy(1_001)
        assertEquals(3, store.reads)
        store.keepFailing = false
        store.failure = null
        connectivity.online.value = false
        runCurrent()
        connectivity.online.value = true
        runCurrent()
        assertEquals(4, store.reads)
        assertEquals(SyncStatus.UP_TO_DATE, sync.status())
    }

    @Test
    fun `losing access to the villa is noticed while reading`() = runTest {
        started()
        villas.mine = null
        store.failure = AppError.NOT_A_MEMBER
        signals.flow.emit(ChangeSignal.DATA)
        runCurrent()
        assertEquals(SessionState.NeedsVilla(emptyList()), session.state.value)
    }

    @Test
    fun `losing access to the villa is noticed within a minute, though the server announces nothing`() =
        runTest {
            started()
            villas.mine = null
            advanceTimeBy(60_001)
            assertEquals(SessionState.NeedsVilla(emptyList()), session.state.value)
        }

    @Test
    fun `the membership is not read again without network`() = runTest {
        started()
        connectivity.online.value = false
        val before = villas.calls.size
        advanceTimeBy(180_001)
        assertEquals(before, villas.calls.size)
    }

    @Test
    fun `a change of the villa itself reads the membership again`() = runTest {
        started()
        val before = villas.calls.size
        signals.flow.emit(ChangeSignal.MEMBERSHIP)
        runCurrent()
        assertEquals(before + 1, villas.calls.size)
    }

    @Test
    fun `refused operations come first in what is said, then the missing network`() = runTest {
        store.snapshot.value = snapshot()
        store.queue.value =
            listOf(queued(newExpense("a", "10"), QueueState.REFUSED, error = AppError.INSUFFICIENT_CASH))
        connectivity.online.value = false
        val sync = started()
        assertEquals(SyncStatus.REFUSED, sync.status())
        assertEquals(1, sync.currentState().refused)
        assertFalse(sync.currentState().online, "still said, because changes need the network")
    }
}
