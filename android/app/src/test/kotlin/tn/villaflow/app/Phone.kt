package tn.villaflow.app

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.DisplayCurrency
import tn.villaflow.app.domain.OperationSender
import tn.villaflow.app.domain.Outbox
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer

fun clockAt(instant: String): Clock = Clock.fixed(Instant.parse(instant), ZoneId.of("Africa/Tunis"))

/** A signed-in phone, in front of a server that answers what the fakes hold. */
class Phone {
    val auth = FakeAuth(true)
    val villas = FakeVillas()
    val expenses = FakeExpenses()
    val cash = FakeCash()
    val advances = FakeAdvances()
    val stock = FakeStock()
    val receipts = FakeReceipts()
    val store = FakeStore()
    val currencies = FakeCurrencyChoices()
    val connectivity = FakeConnectivity()
    val signals = FakeSignals()

    /** What lives as long as the app does. */
    inner class App(scope: CoroutineScope, clock: Clock) {
        val session = SessionStore(auth, villas, store, scope)
        val villa = CurrentVilla(session, store, scope)
        val currency = DisplayCurrency(session, currencies, scope)
        val outbox =
            Outbox(
                store,
                OperationSender(expenses, cash, advances, stock, receipts),
                receipts,
                connectivity,
                {},
                session,
                clock
            )
        val sync = Synchronizer(store, outbox, connectivity, signals, session, villa)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun TestScope.open(clock: Clock = clockAt("2026-12-16T09:00:00Z")) =
        App(CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)), clock)
}
