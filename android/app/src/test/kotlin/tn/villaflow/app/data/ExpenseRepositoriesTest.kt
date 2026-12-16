package tn.villaflow.app.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.github.jan.supabase.storage.storage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.saveNew

/** The real client against canned server answers, given in order; the last one repeats. */
class ExpenseRepositoriesTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(vararg answers: Pair<HttpStatusCode, String>): SupabaseClient =
        createSupabaseClient("http://localhost", "anon") {
            httpEngine =
                MockEngine { request ->
                    requests += request
                    val (status, body) = answers[minOf(requests.size, answers.size) - 1]
                    respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            install(Postgrest)
            install(Storage) { resumable { cache = MemoryResumableCache() } }
        }

    private fun expenses(vararg answers: String) =
        SupabaseExpenseRepository(client(*answers.map { HttpStatusCode.OK to it }.toTypedArray()).postgrest)

    private suspend fun body(request: Int) = requests[request].body.toByteArray().decodeToString()

    private val content =
        ExpenseContent(
            title = "Chlore",
            categoryId = "c",
            amount = BigDecimal("85.000"),
            date = LocalDate.of(2026, 12, 16),
            source = FundingSource.CASHBOX,
            supplier = null,
            paymentMethod = PaymentMethod.CASH,
            description = null
        )

    private fun row(id: String = "e", amount: String = "85.000", more: String = "") =
        """{"id":"$id","property_id":"v","category_id":"c","title":"Chlore","description":null,"amount":$amount,
            "expense_date":"2026-12-16","funding_source":"cashbox",""" +
            """"supplier":null,"payment_method":"cash",
            "status":"active","version":1,"created_by":"u","created_at":"2026-12-16T09:00:00.12+00:00",
            "void_reason":null,"voided_at":null$more}"""

    @Test
    fun `reads an expense with its names, receipts and cancellation`() = runTest {
        val voided =
            row(
                amount = "123456789.123",
                more = ""","author":{"full_name":"Karim"},"attachments":[{"id":"a"},{"id":"b"}]"""
            ).replace(""""void_reason":null,"voided_at":null""", VOIDED)
        val expense = expenses("[$voided]").expense("e")
        assertEquals(BigDecimal("123456789.123"), expense.content.amount)
        assertEquals("Karim", expense.authorName)
        assertEquals(2, expense.receiptCount)
        assertEquals("Doublon", expense.voiding?.reason)
        assertEquals("Sami", expense.voiding?.byName)
    }

    @Test
    fun `a hidden or missing expense is reported as such`() = runTest {
        assertEquals(AppError.NOT_FOUND, assertThrows<AppException> { expenses("[]").expense("e") }.error)
    }

    @Test
    fun `a month is asked by its first and last day`() = runTest {
        expenses("[]").expenses("v", YearMonth.of(2028, 2))
        val dates = requests.single().url.parameters.getAll("expense_date")
        assertEquals(listOf("gte.2028-02-01", "lte.2028-02-29"), dates)
    }

    @Test
    fun `more than a thousand expenses are read page after page`() = runTest {
        val full = List(1000) { row(id = "$it") }.joinToString(",", "[", "]")
        val all = expenses(full, "[${row(id = "last")}]").expenses("v", null)
        assertEquals(1001, all.size)
        assertEquals("1000", requests[1].url.parameters["offset"])
    }

    @Test
    fun `creation sends the amount as text and the operation id`() = runTest {
        val saved = expenses(row()).saveNew("v", content, "op")
        assertEquals(SavedExpense("e", content, 1), saved)
        assertEquals(
            """{"p_payload":{"title":"Chlore","category_id":"c","amount":"85.000",""" +
                """"expense_date":"2026-12-16","funding_source":"cashbox",""" +
                """"supplier":null,"payment_method":"cash","description":null,""" +
                """"property_id":"v"},"p_client_op_id":"op"}""",
            body(0)
        )
        assertEquals(1, requests.size)
    }

    @Test
    fun `a form changed after a lost answer corrects the expense already there`() = runTest {
        val repository = expenses(row(amount = "80.000"), row())
        repository.saveNew("v", content, "op")
        assertTrue(requests[1].url.encodedPath.endsWith("update_expense"))
        assertEquals("""{"p_id":"e","p_changes":{"amount":"85.000"},"p_expected_version":1}""", body(1))
    }

    @Test
    fun `saving without any change does not call the server`() = runTest {
        expenses("[]").update(SavedExpense("e", content, 3), content)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `history keeps readable fields only, amounts untouched`() = runTest {
        val update =
            """{"action":"update","old_values":{"amount":120.500,"supplier":null},
                "new_values":{"amount":150.000,"supplier":"Azur"},"reason":null,
                "created_at":"2026-12-16T09:00:00+00:00","profiles":{"full_name":"Karim"}}"""
        val void =
            """{"action":"void","old_values":{"status":"active"},"new_values":{"status":"voided"},
                "reason":"Doublon","created_at":"2026-12-16T10:00:00+00:00","profiles":{"full_name":"Sami"}}"""
        val (cancelled, changed) =
            SupabaseOperationRepository(client(HttpStatusCode.OK to "[$void,$update]").postgrest)
                .history(OperationRef(OperationType.EXPENSE, "e"))
        assertEquals(ChangeAction.VOID, cancelled.action)
        assertEquals("Doublon", cancelled.reason)
        assertEquals(emptyList<FieldChange>(), cancelled.fields)
        assertEquals(
            listOf(
                FieldChange(OperationField.AMOUNT, "120.500", "150.000"),
                FieldChange(OperationField.SUPPLIER, null, "Azur")
            ),
            changed.fields
        )
    }

    @Test
    fun `a repeated upload keeps the file already there and adds its row once`() = runTest {
        val client =
            client(
                HttpStatusCode.BadRequest to
                    """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}""",
                HttpStatusCode.Created to ""
            )
        SupabaseReceiptStorage(client.storage, client.postgrest)
            .upload(
                "v",
                OperationRef(OperationType.CASHBOX_TRANSACTION, "m"),
                DraftReceipt("r", "recu.jpg", "image/jpeg"),
                byteArrayOf(1, 2)
            )
        assertTrue(requests[0].url.encodedPath.endsWith("/attachments/v/r.jpg"))
        assertTrue("resolution=ignore-duplicates" in requests[1].headers.getAll("Prefer").toString())
        assertTrue(""""storage_path":"v/r.jpg"""" in body(1))
        assertTrue(""""cashbox_transaction_id":"m"""" in body(1))
    }

    @Test
    fun `a manager without the right to categories gets a clear error`() = runTest {
        val category = Category("c", "Sécurité", null, 12, true)
        val refused =
            HttpStatusCode.Forbidden to
                """{"code":"42501","message":"new row violates row-level security policy"}"""
        val add =
            assertThrows<AppException> {
                SupabaseCategoryRepository(client(refused).postgrest).add("v", category)
            }
        val update =
            assertThrows<AppException> {
                SupabaseCategoryRepository(client(HttpStatusCode.OK to "[]").postgrest).update(category)
            }
        assertEquals(
            listOf(AppError.CATEGORIES_READ_ONLY, AppError.CATEGORIES_READ_ONLY),
            listOf(add.error, update.error)
        )
    }

    private companion object {
        const val VOIDED =
            """"void_reason":"Doublon","voided_at":"2026-12-16T10:00:00+00:00","voider":{"full_name":"Sami"}"""
    }
}
