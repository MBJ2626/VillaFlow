package tn.villaflow.app.domain

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.FakeAdvances
import tn.villaflow.app.FakeAuth
import tn.villaflow.app.FakeCash
import tn.villaflow.app.FakeConnectivity
import tn.villaflow.app.FakeExpenses
import tn.villaflow.app.FakeReceipts
import tn.villaflow.app.FakeStock
import tn.villaflow.app.FakeStore
import tn.villaflow.app.FakeVillas
import tn.villaflow.app.manager
import tn.villaflow.app.newExpense
import tn.villaflow.app.newMovement
import tn.villaflow.app.queued

@OptIn(ExperimentalCoroutinesApi::class)
class OutboxTest {
    private val expenses = FakeExpenses()
    private val cash = FakeCash()
    private val stock = FakeStock()
    private val receipts = FakeReceipts()
    private val store = FakeStore()
    private val connectivity = FakeConnectivity()
    private val clock = Clock.fixed(Instant.parse("2026-12-16T09:00:00Z"), ZoneId.of("Africa/Tunis"))
    private var scheduled = 0

    private fun TestScope.outbox() = Outbox(
        store,
        OperationSender(expenses, cash, FakeAdvances(), stock, receipts),
        receipts,
        connectivity,
        { scheduled++ },
        SessionStore(
            FakeAuth(true),
            FakeVillas(),
            store,
            CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        ),
        clock
    )

    private fun states() = store.queue.value.map { it.id to it.state }

    private val photo = DraftReceipt("photo", "recu.jpg", "image/jpeg")

    @Test
    fun `online, an operation is sent at once and shown as sent`() = runTest {
        assertTrue(outbox().create(newExpense("a", "10", receipts = listOf(photo))))
        assertEquals(listOf("a" to QueueState.SYNCED), states())
        assertEquals(listOf("EXPENSE new photo"), receipts.queued)
        assertEquals(0, scheduled)
    }

    @Test
    fun `offline, it waits with its receipts and nothing is called`() = runTest {
        connectivity.online.value = false
        assertFalse(outbox().create(newExpense("a", "10", receipts = listOf(photo))))
        assertEquals(listOf("a" to QueueState.PENDING), states())
        assertEquals(listOf("photo"), receipts.kept)
        assertTrue(expenses.calls.isEmpty())
        assertEquals(1, scheduled)
    }

    @Test
    fun `a network that fails, a server down or an expired session make it wait`() = runTest {
        listOf(AppError.NETWORK, AppError.SERVER_UNAVAILABLE, AppError.NOT_AUTHENTICATED).forEach { error ->
            store.queue.value = emptyList()
            expenses.failure = error
            assertFalse(outbox().create(newExpense("a", "10")))
            assertEquals(listOf("a" to QueueState.PENDING), states())
        }
    }

    @Test
    fun `online, a refusal goes back to the form and leaves nothing behind`() = runTest {
        expenses.failure = AppError.INSUFFICIENT_CASH
        val refusal = assertThrows<AppException> { outbox().create(newExpense("a", "10")) }
        assertEquals(AppError.INSUFFICIENT_CASH, refusal.error)
        assertTrue(states().isEmpty())
    }

    private val paper = PurchaseLine("paper", "Papier toilette", StockUnit.ROLL, "12")

    @Test
    fun `a purchase with products is one call that pays once and brings them in`() = runTest {
        val purchase = newExpense("p", "84,500", receipts = listOf(photo)).let {
            it.copy(form = it.form.copy(stock = listOf(paper)))
        }
        assertTrue(outbox().create(purchase))
        assertTrue(expenses.calls.isEmpty())
        assertEquals(listOf("purchase p 84.500 paper=12"), stock.calls)
        assertEquals(listOf("EXPENSE bought1 photo"), receipts.queued)
    }

    @Test
    fun `products bought with an earlier expense wait offline like the rest`() = runTest {
        connectivity.online.value = false
        val reception = NewOperation.OfStockReception(
            StockReceptionForm("r", "expense-1", "Courses", "2026-12-16", listOf(paper))
        )
        assertFalse(outbox().create(reception))
        assertEquals(listOf("r" to QueueState.PENDING), states())
        connectivity.online.value = true
        assertEquals(null, outbox().send())
        assertEquals(listOf("receive expense-1 paper=12"), stock.calls)
    }

    private fun stockExit(id: String) = NewOperation.OfStockMovement(
        StockMovementForm(
            operationId = id,
            itemId = "paper",
            itemName = "Papier toilette",
            unit = StockUnit.ROLL,
            kind = StockMovementKind.OUT,
            quantity = "4",
            date = "2026-12-16"
        )
    )

    @Test
    fun `a stock movement entered offline waits, then a refusal sets it aside to correct`() = runTest {
        connectivity.online.value = false
        assertFalse(outbox().create(stockExit("s")))
        assertEquals(listOf("s" to QueueState.PENDING), states())
        assertTrue(stock.calls.isEmpty())

        connectivity.online.value = true
        stock.failure = AppError.STOCK_INSUFFICIENT
        assertEquals(null, outbox().send())
        assertEquals(listOf("s" to QueueState.REFUSED), states())
        assertEquals(AppError.STOCK_INSUFFICIENT, store.queue.value.single().error)
        assertTrue(receipts.queued.isEmpty())
    }

    @Test
    fun `what waits leaves first, in the order it was entered`() = runTest {
        store.queue.value = listOf(queued(newMovement("topUp", "50")), queued(newExpense("b", "20")))
        assertTrue(outbox().create(newExpense("c", "10")))
        assertEquals(1, cash.created.size)
        assertEquals(listOf("b", "c"), expenses.calls.map { it.substringAfterLast(' ') })
        assertEquals(listOf(QueueState.SYNCED), store.queue.value.map { it.state }.distinct())
    }

    @Test
    fun `a cut stops the sending, what follows keeps its place`() = runTest {
        store.queue.value = listOf(queued(newExpense("a", "10")), queued(newExpense("b", "20")))
        expenses.failure = AppError.NETWORK
        assertEquals(AppError.NETWORK, outbox().send())
        assertEquals(1, expenses.calls.size)
        assertEquals(listOf("a" to QueueState.PENDING, "b" to QueueState.PENDING), states())
    }

    @Test
    fun `a refused operation is set aside with its reason, the next one leaves`() = runTest {
        store.queue.value = listOf(queued(newExpense("a", "10")), queued(newExpense("b", "20")))
        expenses.failure = AppError.INSUFFICIENT_CASH
        assertNull(outbox().send())
        assertEquals(listOf("a" to QueueState.REFUSED, "b" to QueueState.SYNCED), states())
        assertEquals(AppError.INSUFFICIENT_CASH, store.queue.value.first().error)
    }

    @Test
    fun `an answer that cannot be understood is only a refusal after several tries`() = runTest {
        store.queue.value = listOf(queued(newExpense("a", "10")))
        val outbox = outbox()
        repeat(4) {
            expenses.failure = AppError.UNKNOWN
            assertEquals(AppError.UNKNOWN, outbox.send())
            assertEquals(QueueState.PENDING, store.queue.value.single().state)
        }
        expenses.failure = AppError.UNKNOWN
        assertNull(outbox.send())
        assertEquals(QueueState.REFUSED, store.queue.value.single().state)
    }

    @Test
    fun `an answer lost after saving leads to one operation only`() = runTest {
        cash.loseAnswer = true
        val outbox = outbox()
        assertFalse(outbox.create(newMovement("a", "50")))
        assertNull(outbox.send())
        assertEquals(listOf("a"), cash.created.keys.toList())
        assertEquals(listOf("a" to QueueState.SYNCED), states())
    }

    @Test
    fun `another account on the same phone never sends what I entered`() = runTest {
        store.queue.value = listOf(queued(newExpense("a", "10"), user = manager))
        assertNull(outbox().send())
        assertTrue(expenses.calls.isEmpty())
        assertEquals(listOf("a" to QueueState.PENDING), states())
    }

    @Test
    fun `a refused operation can be tried again, or deleted with its receipts`() = runTest {
        val refused =
            queued(
                newExpense("a", "10", receipts = listOf(photo)),
                QueueState.REFUSED,
                error = AppError.UNKNOWN
            )
                .copy(attempts = 5)
        store.queue.value = listOf(refused)
        val outbox = outbox()
        outbox.retry(refused)
        assertEquals(
            refused.copy(state = QueueState.PENDING, error = null, attempts = 0),
            store.queue.value.single()
        )
        outbox.delete(refused)
        assertTrue(states().isEmpty())
        assertEquals(listOf("photo"), receipts.discarded)
    }

    @Test
    fun `a corrected operation takes the place of the refused one`() = runTest {
        store.queue.value = listOf(queued(newExpense("a", "10"), QueueState.REFUSED))
        assertTrue(outbox().create(newExpense("a", "8")))
        assertEquals(listOf("a" to QueueState.SYNCED), states())
    }
}
