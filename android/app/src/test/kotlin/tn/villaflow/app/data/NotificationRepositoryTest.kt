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
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.clockAt
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType

/** The real client against a canned answer. */
class NotificationRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun postgrest(answer: String) = createSupabaseClient("http://localhost", "anon") {
        httpEngine =
            MockEngine { request ->
                requests += request
                respond(
                    answer,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        install(Postgrest)
    }.postgrest

    private fun notifications(answer: String = "[]") =
        SupabaseNotificationRepository(postgrest(answer), clockAt("2026-12-16T09:00:00Z"))

    private suspend fun sent() = requests.last().body.toByteArray().decodeToString()

    private fun asked(name: String) = requests.last().url.parameters[name]

    @Test
    fun `reading marks only what is unread and already received`() = runTest {
        notifications().markRead("n")
        assertEquals("""{"read_at":"2026-12-16T09:00:00Z"}""", sent())
        assertEquals("eq.n" to "is.null", asked("id") to asked("read_at"))
        notifications().markAllRead("v", Instant.parse("2026-12-16T08:00:00.123456Z"))
        assertEquals("eq.v", asked("property_id"))
        assertEquals("is.null" to "lte.2026-12-16T08:00:00.123456Z", asked("read_at") to asked("created_at"))
    }

    @Test
    fun `preferences are what was turned off`() = runTest {
        val disabled = notifications("""[{"type":"cash_low"},{"type":"of_a_later_version"}]""")
        assertEquals(setOf(NotificationType.CASH_LOW), disabled.disabledTypes("v"))
        assertEquals("eq.false", asked("enabled"))
        notifications().setEnabled("v", "u", NotificationType.COMMENT_ADDED, false)
        assertEquals("""[{"user_id":"u","property_id":"v","type":"comment_added","enabled":false}]""", sent())
        assertEquals("user_id,property_id,type", asked("on_conflict"))
    }

    @Test
    fun `a comment that is too old says so`() = runTest {
        SupabaseCommentRepository(postgrest("""[{"id":"c"}]""")).editComment("c", "Merci")
        assertEquals("""{"body":"Merci"}""", sent())
        val late = SupabaseCommentRepository(postgrest("[]"))
        val error = assertThrows<AppException> { late.editComment("c", "Merci") }.error
        assertEquals(AppError.COMMENT_LOCKED, error)
    }

    @Test
    fun `rows kept by an older version still open`() {
        val json = Json { ignoreUnknownKeys = true }
        val old =
            """{"id":"c","body":"Merci","entity_id":"e","created_at":"2026-12-16T09:00:00+00:00",
                "profiles":{"full_name":"Sami"}}"""
        assertEquals("", json.decodeFromString<CommentRow>(old).toDomain().authorId)
        val low =
            """{"id":"n","type":"cash_low","title":"t","body":"b","entity_type":null,"entity_id":null,
                "read_at":null,"created_at":"2026-12-16T09:00:00+00:00"}"""
        assertNull(json.decodeFromString<NotificationRow>(low).toDomain().operation)
        val stock =
            """{"id":"n","type":"stock_low","title":"t","body":"b","entity_type":"stock_item","entity_id":"paper",
                "read_at":null,"created_at":"2026-12-16T09:00:00+00:00"}"""
        val product = json.decodeFromString<NotificationRow>(stock).toDomain()
        assertNull(product.operation, "a product is not an operation")
        assertEquals("paper", product.productId)
        assertEquals(
            OperationRef(OperationType.CASHBOX_TRANSACTION, "m"),
            operationRef("cashbox_transaction", "m")
        )
    }
}
