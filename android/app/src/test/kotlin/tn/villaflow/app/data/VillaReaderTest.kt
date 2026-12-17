package tn.villaflow.app.data

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException

/** The real client against a server that answers by table. */
class VillaReaderTest {
    private val requests = CopyOnWriteArrayList<HttpRequestData>()

    private val HttpRequestData.table get() = url.encodedPath.substringAfterLast('/')
    private val HttpRequestData.offset get() = url.parameters["offset"]?.toInt() ?: 0

    private fun reader(
        status: (HttpRequestData) -> HttpStatusCode = { HttpStatusCode.OK },
        answer: (HttpRequestData) -> String = { "[]" }
    ) = VillaReader(
        createSupabaseClient("http://localhost", "anon") {
            httpEngine =
                MockEngine { request ->
                    requests += request
                    val json = headersOf(HttpHeaders.ContentType, "application/json")
                    respond(answer(request), status(request), json)
                }
            install(Postgrest)
        }.postgrest
    )

    @Test
    fun `more than a thousand expenses are read page after page`() = runTest {
        val read =
            reader { request ->
                val count =
                    when {
                        request.table != "expenses" -> 0
                        request.offset == 0 -> 1000
                        else -> 1
                    }
                List(count) { """{"id":"${request.offset + it}"}""" }.joinToString(",", "[", "]")
            }.read("v", null)
        assertEquals(1001, read.getValue(Kind.EXPENSE).map { it.id }.toSet().size)
    }

    @Test
    fun `every table is read for this villa, and the history only since the last time`() = runTest {
        reader().read("v", Instant.parse("2026-12-16T09:00:00Z"))
        assertEquals(Kind.entries.map { it.table }.toSet(), requests.map { it.table }.toSet())
        val (rates, villa) = requests.partition { it.table == "exchange_rates" }
        villa.forEach { assertEquals("eq.v", it.url.parameters["property_id"], it.table) }
        // The same for every villa, and only the last one.
        assertEquals(listOf("1"), rates.map { it.url.parameters["limit"] })
        assertEquals(
            listOf("rate_date.desc"),
            rates.map {
                it.url.parameters["order"]?.substringBefore(".nulls")
            }
        )
        val dated = requests.associate { it.table to it.url.parameters["created_at"] }.filterValues {
            it !=
                null
        }
        assertEquals(setOf("activity_logs", "notifications"), dated.keys)
        assertTrue("2026-12-16T09:00:00Z" in dated["activity_logs"].orEmpty())
    }

    @Test
    fun `one table that fails fails the whole reading`() = runTest {
        val broken =
            reader({ if (it.table == "comments") HttpStatusCode.BadGateway else HttpStatusCode.OK })
        val error = assertThrows<AppException> { broken.read("v", null) }.error
        assertEquals(AppError.SERVER_UNAVAILABLE, error)
    }
}
