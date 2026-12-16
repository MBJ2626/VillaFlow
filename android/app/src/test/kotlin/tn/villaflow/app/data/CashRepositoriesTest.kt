package tn.villaflow.app.data

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.domain.AdvanceStatus
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.MovementContent
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.ReimbursementContent
import tn.villaflow.app.domain.ReimbursementPart
import tn.villaflow.app.domain.saveNew

/** The real client against canned server answers, given in order; the last one repeats. */
class CashRepositoriesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val requests = mutableListOf<HttpRequestData>()

    private fun postgrest(vararg answers: String, status: HttpStatusCode = HttpStatusCode.OK): Postgrest =
        createSupabaseClient("http://localhost", "anon") {
            httpEngine =
                MockEngine { request ->
                    requests += request
                    val body = answers[minOf(requests.size, answers.size) - 1]
                    respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            install(Postgrest)
        }.postgrest

    private suspend fun body(request: Int) = requests[request].body.toByteArray().decodeToString()

    private fun movement(type: String = "top_up", amount: String = "100.000", more: String = "") =
        """{"id":"m","type":"$type","direction":"in","amount":$amount,"transaction_date":"2026-12-16",
            "note":null,"version":1,"created_at":"2026-12-16T09:00:00+00:00"$more}"""

    private val topUp =
        MovementContent(
            MovementType.TOP_UP,
            Direction.IN,
            BigDecimal("100.000"),
            LocalDate.of(2026, 12, 16),
            null
        )

    private val reimbursement =
        """{"id":"r","amount":240,"payment_source":"owner_direct","payment_date":"2026-12-16",
            "payment_method":"transfer","note":null,"void_reason":null,"version":1,
            "created_at":"2026-12-16T09:00:00+00:00","author":{"full_name":"Sami"},
            "reimbursement_allocations":[{"allocated_amount":240,"personal_advances":
            {"id":"a","expense_id":"e","expenses":{"title":"Pompe"}}}]}"""

    private val transfer =
        ReimbursementContent(
            BigDecimal("240.000"),
            FundingSource.OWNER_DIRECT,
            LocalDate.of(2026, 12, 16),
            PaymentMethod.TRANSFER,
            null
        )

    @Test
    fun `a generated movement points to its expense`() = runTest {
        val row =
            movement(
                "adjustment",
                "85.5",
                ""","expense_id":"e","reverses_id":"x","author":{"full_name":"Karim"},""" +
                    """"expenses":{"title":"Chlore"}"""
            )
        val read = json.decodeFromString<MovementRow>(row).toDomain()
        assertEquals(BigDecimal("85.500"), read.content.amount)
        assertEquals(OperationRef(OperationType.EXPENSE, "e"), read.origin)
        assertEquals("Chlore", read.originTitle)
        assertEquals("Karim", read.authorName)
        assertTrue(read.isReversal)
    }

    @Test
    fun `a movement is created with its amount as text`() = runTest {
        SupabaseCashRepository(postgrest(movement())).saveNew("v", topUp, "op")
        assertEquals(
            """{"p_payload":{"property_id":"v","type":"top_up","direction":"in","amount":"100.000",""" +
                """"transaction_date":"2026-12-16","note":null},"p_client_op_id":"op"}""",
            body(0)
        )
        assertEquals(1, requests.size)
    }

    @Test
    fun `another amount than the one already saved is never sent again`() = runTest {
        val repository = SupabaseCashRepository(postgrest(movement(amount = "80")))
        val error = assertThrows<AppException> { repository.saveNew("v", topUp, "op") }.error
        assertEquals(AppError.SAVED_DIFFERENTLY, error)
        assertEquals(1, requests.size)
    }

    @Test
    fun `the server's refusals keep their meaning`() = runTest {
        mapOf(
            "INSUFFICIENT_CASH" to AppError.INSUFFICIENT_CASH,
            "ADVANCE_INVALID" to AppError.ADVANCE_INVALID,
            "ALLOCATION_EXCEEDS_REMAINING" to AppError.ALLOCATION_EXCEEDS_REMAINING,
            "ALLOCATIONS_MISMATCH" to AppError.ALLOCATIONS_MISMATCH
        ).forEach { (code, expected) ->
            val refused = """{"code":"P0001","message":"$code","details":null,"hint":null}"""
            val repository =
                SupabaseCashRepository(postgrest(refused, status = HttpStatusCode.BadRequest))
            assertEquals(expected, assertThrows<AppException> { repository.void("m", "x") }.error)
        }
    }

    @Test
    fun `only active allocations count in what is reimbursed`() = runTest {
        val row =
            """{"id":"a","expense_id":"e","amount":310,"created_at":"2026-12-05T09:00:00+00:00",
                "manager":{"full_name":"Karim"},"expenses":{"title":"Portail","expense_date":"2026-12-05"},
                "reimbursement_allocations":[{"allocated_amount":120.001,"is_active":true},
                {"allocated_amount":50,"is_active":false}]}"""
        val advance = json.decodeFromString<AdvanceRow>(row).toDomain()
        assertEquals(BigDecimal("189.999"), advance.remaining)
        assertEquals(AdvanceStatus.PARTIAL, advance.status)
        assertEquals(LocalDate.of(2026, 12, 5), advance.date)
    }

    @Test
    fun `a reimbursement is sent with its parts, then read with them`() = runTest {
        val repository = SupabaseAdvanceRepository(postgrest("""{"id":"r"}""", "[$reimbursement]"))
        val saved = repository.saveNew("v", transfer, mapOf("a" to BigDecimal("240.000")), "op")
        assertEquals(
            """{"p_payload":{"property_id":"v","amount":"240.000","payment_source":"owner_direct",""" +
                """"payment_date":"2026-12-16","payment_method":"transfer","note":null},""" +
                """"p_allocations":[{"advance_id":"a","amount":"240.000"}],"p_client_op_id":"op"}""",
            body(0)
        )
        assertEquals(listOf(ReimbursementPart("a", "e", "Pompe", BigDecimal("240.000"))), saved.parts)
        assertEquals(2, requests.size)
    }

    @Test
    fun `another sharing than the one already saved is never sent again`() = runTest {
        val repository = SupabaseAdvanceRepository(postgrest("""{"id":"r"}""", "[$reimbursement]"))
        val parts = mapOf("b" to BigDecimal("240.000"))
        val error = assertThrows<AppException> { repository.saveNew("v", transfer, parts, "op") }.error
        assertEquals(AppError.SAVED_DIFFERENTLY, error)
    }
}
