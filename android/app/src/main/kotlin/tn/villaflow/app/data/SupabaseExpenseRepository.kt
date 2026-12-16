package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.SavedExpense

class SupabaseExpenseRepository(private val postgrest: Postgrest) : ExpenseRepository {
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
}
