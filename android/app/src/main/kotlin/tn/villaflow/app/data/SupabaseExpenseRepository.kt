package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.RecentExpense
import tn.villaflow.app.domain.SavedExpense

class SupabaseExpenseRepository(private val postgrest: Postgrest) : ExpenseRepository {
    override suspend fun expenses(villaId: String, month: YearMonth?): List<Expense> = serverCall {
        readAll { rows ->
            postgrest
                .from("expenses")
                .select(Columns.raw(ExpenseRow.COLUMNS)) {
                    filter {
                        eq("property_id", villaId)
                        if (month != null) {
                            gte("expense_date", month.atDay(1).toString())
                            lte("expense_date", month.atEndOfMonth().toString())
                        }
                    }
                    order("expense_date", Order.DESCENDING)
                    order("created_at", Order.DESCENDING)
                    order("id", Order.DESCENDING)
                    range(rows)
                }.decodeList<ExpenseRow>()
        }.map { it.toDomain() }
    }

    override suspend fun expense(id: String): Expense = serverCall {
        postgrest
            .from("expenses")
            .select(Columns.raw(ExpenseRow.COLUMNS)) { filter { eq("id", id) } }
            .decodeList<ExpenseRow>()
            .firstOrNull()
            ?.toDomain() ?: throw AppException(AppError.NOT_FOUND)
    }

    override suspend fun recent(villaId: String): List<RecentExpense> = serverCall {
        postgrest
            .from("expenses")
            .select(Columns.list("title", "supplier", "category_id", "created_by")) {
                filter {
                    eq("property_id", villaId)
                    eq("status", "active")
                }
                order("created_at", Order.DESCENDING)
                limit(RECENT)
            }.decodeList<RecentRow>()
            .map { it.toDomain() }
    }

    override suspend fun cashBalance(villaId: String): BigDecimal = serverCall {
        postgrest
            .from("v_cashbox_balance")
            .select(Columns.list("balance")) { filter { eq("property_id", villaId) } }
            .decodeSingle<BalanceRow>()
            .balance
    }

    override suspend fun create(villaId: String, content: ExpenseContent, operationId: String): SavedExpense =
        write("create_expense") {
            put("p_payload", JsonObject(content.toJson() + ("property_id" to JsonPrimitive(villaId))))
            put("p_client_op_id", operationId)
        }

    override suspend fun update(saved: SavedExpense, content: ExpenseContent): SavedExpense {
        val changes = content.changesFrom(saved.content)
        if (changes.isEmpty()) return saved
        return write("update_expense") {
            put("p_id", saved.id)
            put("p_changes", changes)
            put("p_expected_version", saved.version)
        }
    }

    override suspend fun void(id: String, reason: String) {
        write("void_expense") {
            put("p_id", id)
            put("p_reason", reason)
        }
    }

    private suspend fun write(function: String, parameters: JsonObjectBuilder.() -> Unit): SavedExpense =
        serverCall {
            postgrest.rpc(function, buildJsonObject(parameters)).decodeAs<ExpenseRow>().toSaved()
        }

    private companion object {
        const val RECENT = 200L
    }
}
