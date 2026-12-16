package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.CashRepository
import tn.villaflow.app.domain.MovementContent

class SupabaseCashRepository(private val postgrest: Postgrest) : CashRepository {
    override suspend fun create(villaId: String, content: MovementContent, operationId: String) =
        write("create_cash_movement") {
            putJsonObject("p_payload") {
                put("property_id", villaId)
                put("type", content.type.code)
                put("direction", content.direction.code)
                put("amount", content.amount.toPlainString())
                put("transaction_date", content.date.toString())
                put("note", content.note)
            }
            put("p_client_op_id", operationId)
        }

    override suspend fun update(saved: CashMovement, content: MovementContent): CashMovement {
        if (saved.content.date == content.date && saved.content.note == content.note) return saved
        return write("update_cash_movement") {
            put("p_id", saved.id)
            putJsonObject("p_changes") {
                if (saved.content.date != content.date) put("transaction_date", content.date.toString())
                if (saved.content.note != content.note) put("note", content.note)
            }
            put("p_expected_version", saved.version)
        }
    }

    override suspend fun void(id: String, reason: String) {
        write("void_cash_movement") {
            put("p_id", id)
            put("p_reason", reason)
        }
    }

    private suspend fun write(function: String, parameters: JsonObjectBuilder.() -> Unit): CashMovement =
        serverCall {
            postgrest.rpc(function, buildJsonObject(parameters)).decodeAs<MovementRow>().toDomain()
        }
}
