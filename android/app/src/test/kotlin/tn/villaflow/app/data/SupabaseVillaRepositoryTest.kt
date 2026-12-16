package tn.villaflow.app.data

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Role
import tn.villaflow.app.villa

/** The real client against canned server answers. */
class SupabaseVillaRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun repository(body: String, status: HttpStatusCode = HttpStatusCode.OK, userId: String? = "me") =
        repository(userId) { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }

    private fun repository(
        userId: String? = "me",
        answer:
        suspend MockRequestHandleScope.() -> HttpResponseData
    ): SupabaseVillaRepository {
        val client =
            createSupabaseClient("http://localhost", "anon") {
                httpEngine =
                    MockEngine { request ->
                        requests += request
                        answer()
                    }
                install(Postgrest)
            }
        return SupabaseVillaRepository(client.postgrest) { userId }
    }

    private suspend fun sentBody() = requests.single().body.toByteArray().decodeToString()

    @Test
    fun `reads the threshold from the raw JSON text`() = runTest {
        val repository =
            repository(
                """[{"user_id":"me","role":"owner","profiles":{"full_name":"Sami"},"properties":
                    {"id":"v","name":"Villa","address":null,"low_cash_threshold":123456789.123}}]"""
            )
        val (villa, me) = repository.myVilla()!!
        assertEquals(BigDecimal("123456789.123"), villa.lowCashThreshold)
        assertEquals(Role.OWNER, me.role)
        assertEquals("Sami", me.name)
    }

    @Test
    fun `no membership means no villa`() = runTest { assertNull(repository("[]").myVilla()) }

    @Test
    fun `sends amounts as strings, with the operation id`() = runTest {
        repository("{}").openCashbox("v", BigDecimal("1500.250"), LocalDate.of(2026, 12, 17), "op-1")
        assertEquals(
            """{"p_payload":{"property_id":"v","type":"opening_balance","amount":"1500.250",""" +
                """"transaction_date":"2026-12-17"},"p_client_op_id":"op-1"}""",
            sentBody()
        )
    }

    @Test
    fun `turns server codes into app errors`() = runTest {
        val body = """{"code":"P0001","message":"INVITATION_EXPIRED","details":null,"hint":null}"""
        val thrown =
            assertThrows<AppException> {
                repository(body, HttpStatusCode.BadRequest).acceptInvitation("i")
            }
        assertEquals(AppError.INVITATION_EXPIRED, thrown.error)
    }

    @Test
    fun `a server in trouble is worth another try, not a crash`() = runTest {
        val thrown =
            assertThrows<AppException> {
                repository("<html>", HttpStatusCode.InternalServerError).invite("v", "a@b.tn")
            }
        assertEquals(AppError.SERVER_UNAVAILABLE, thrown.error)
    }

    @Test
    fun `a broken connection is a network error`() = runTest {
        val thrown = assertThrows<AppException> { repository { throw IOException("down") }.myName() }
        assertEquals(AppError.NETWORK, thrown.error)
    }

    @Test
    fun `a missing session is reported before calling the server`() = runTest {
        val thrown = assertThrows<AppException> { repository("[]", userId = null).myName() }
        assertEquals(AppError.NOT_AUTHENTICATED, thrown.error)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `updating a villa one does not own is refused`() = runTest {
        val thrown = assertThrows<AppException> { repository("[]").updateVilla(villa) }
        assertEquals(AppError.OWNER_ONLY, thrown.error)
    }
}
