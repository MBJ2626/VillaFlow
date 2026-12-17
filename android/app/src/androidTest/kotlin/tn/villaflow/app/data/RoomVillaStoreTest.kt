package tn.villaflow.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.data.local.LocalDatabase
import tn.villaflow.app.data.local.RoomVillaStore
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.QueueState
import tn.villaflow.app.domain.QueuedOperation
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.Villa

/** The real database, in memory, in front of canned server answers. */
@RunWith(AndroidJUnit4::class)
class RoomVillaStoreTest {
    private val villa = Villa("v", "Villa", null, BigDecimal("200.000"))
    private val me = Member("me", "Karim", Role.MANAGER)
    private val members =
        """[{"id":"m","user_id":"me","role":"manager","joined_at":"2026-12-01T09:00:00+00:00",
            "profiles":{"full_name":"Karim"}}]"""
    private val answers = mutableMapOf("property_members" to members)
    private var status = HttpStatusCode.OK

    private val database =
        Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            LocalDatabase::class.java
        ).build()

    private val client =
        createSupabaseClient("http://localhost", "anon") {
            httpEngine =
                MockEngine { request ->
                    val body = answers[request.url.encodedPath.substringAfterLast('/')] ?: "[]"
                    respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            install(Postgrest)
        }
    private val store = RoomVillaStore(database, VillaReader(client.postgrest), Clock.systemUTC())

    @After
    fun close() = database.close()

    private fun expenseRow(operationId: String) =
        """[{"id":"e","category_id":"c","title":"Chlore","amount":85.500,"expense_date":"2026-12-16",
            "funding_source":"cashbox","version":1,"created_by":"me",
            "created_at":"2026-12-16T09:00:00+00:00","client_op_id":"$operationId",
            "author":{"full_name":"Karim"}}]"""

    private fun queued(id: String, state: QueueState = QueueState.PENDING, user: String = "me") =
        QueuedOperation(
            NewOperation.OfExpense(
                ExpenseForm(id, "2026-12-16", "85,5", "Chlore", "c")
            ),
            "v",
            user,
            Instant.parse("2026-12-16T09:00:00Z"),
            state
        )

    private suspend fun data() = store.data("v", "me").first()

    @Test
    fun nothingIsShownBeforeTheFirstReading() = runBlocking {
        store.remember(villa, me)
        assertEquals(villa to me, store.membership())
        assertNull(data())
        store.read("v")
        assertEquals(emptyList<Any>(), data()?.expenses)
    }

    @Test
    fun anOperationIsNeverShownTwiceNorLost() = runBlocking {
        store.remember(villa, me)
        store.read("v")
        store.enqueue(queued("a"))
        store.enqueue(queued("b"))
        assertEquals(2, data()?.expenses?.size)
        // The server holds the first one, but its answer was lost: it is still to be sent.
        answers["expenses"] = expenseRow("a")
        store.read("v")
        assertEquals(2, data()?.expenses?.size)
        assertEquals(listOf("a", "b"), store.waiting("me").map { it.id })
        // Sent again and answered this time.
        store.update(queued("a", QueueState.SYNCED))
        store.read("v")
        assertEquals(2, data()?.expenses?.size)
        assertEquals(listOf("b"), store.waiting("me").map { it.id })
        assertEquals(BigDecimal("85.500"), data()?.expense("e")?.content?.amount)
    }

    @Test
    fun aFrozenRateWinsOverTheLastOne() = runBlocking {
        store.remember(villa, me)
        answers["expenses"] = expenseRow("a")
        answers["exchange_rates"] = """[{"id":"2026-12-15","rate_date":"2026-12-15","rate":3.420000}]"""
        store.read("v")
        // Kept by an earlier version of the app, or not converted yet.
        assertEquals(BigDecimal("25.00"), data()?.expense("e")?.money?.euros)
        answers["expenses"] = expenseRow("a").replace("\"version\":1", "\"version\":1,\"eur_rate\":3.000000")
        store.read("v")
        assertEquals(BigDecimal("28.50"), data()?.expense("e")?.money?.euros)
        assertEquals(LocalDate.of(2026, 12, 15), data()?.rate?.date)
    }

    @Test
    fun aFailedReadingChangesNothing() = runBlocking {
        store.remember(villa, me)
        answers["expenses"] = expenseRow("a")
        store.read("v")
        answers.clear()
        status = HttpStatusCode.BadGateway
        assertTrue(runCatching { store.read("v") }.exceptionOrNull() is AppException)
        assertEquals(1, data()?.expenses?.size)
    }

    @Test
    fun signingOutKeepsWhatIsNotSent() = runBlocking {
        store.remember(villa, me)
        store.read("v")
        store.enqueue(queued("mine"))
        store.enqueue(queued("theirs", user = "other"))
        store.forget()
        assertNull(store.membership())
        assertNull(data())
        assertEquals(listOf("mine"), store.waiting("me").map { it.id })
        store.remember(villa, me)
        store.read("v")
        assertEquals(listOf("mine"), data()?.queue?.map { it.id })
    }
}
