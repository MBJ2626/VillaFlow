package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import java.math.BigDecimal
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceRepository
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.ReimbursementContent

class SupabaseAdvanceRepository(private val postgrest: Postgrest) : AdvanceRepository {
    override suspend fun advances(villaId: String): List<Advance> = serverCall {
        readAll { rows ->
            postgrest
                .from("personal_advances")
                .select(Columns.raw(AdvanceRow.COLUMNS)) {
                    filter {
                        eq("property_id", villaId)
                        eq("status", "active")
                    }
                    order("created_at", Order.ASCENDING)
                    order("id", Order.ASCENDING)
                    range(rows)
                }.decodeList<AdvanceRow>()
        }.map { it.toDomain() }
    }

    override suspend fun reimbursements(villaId: String): List<Reimbursement> = serverCall {
        readAll { rows ->
            postgrest
                .from("reimbursements")
                .select(Columns.raw(ReimbursementRow.COLUMNS)) {
                    filter { eq("property_id", villaId) }
                    order("payment_date", Order.DESCENDING)
                    order("created_at", Order.DESCENDING)
                    order("id", Order.DESCENDING)
                    range(rows)
                }.decodeList<ReimbursementRow>()
        }.map { it.toDomain() }
    }

    override suspend fun reimbursement(id: String): Reimbursement = serverCall {
        postgrest
            .from("reimbursements")
            .select(Columns.raw(ReimbursementRow.COLUMNS)) { filter { eq("id", id) } }
            .decodeList<ReimbursementRow>()
            .firstOrNull()
            ?.toDomain() ?: throw AppException(AppError.NOT_FOUND)
    }

    override suspend fun create(
        villaId: String,
        content: ReimbursementContent,
        parts: Map<String, BigDecimal>,
        operationId: String
    ): Reimbursement = write("create_reimbursement") {
        putJsonObject("p_payload") {
            put("property_id", villaId)
            put("amount", content.amount.toPlainString())
            put("payment_source", content.source.code)
            put("payment_date", content.date.toString())
            put("payment_method", content.paymentMethod?.code)
            put("note", content.note)
        }
        putJsonArray("p_allocations") {
            parts.forEach { (advanceId, amount) ->
                addJsonObject {
                    put("advance_id", advanceId)
                    put("amount", amount.toPlainString())
                }
            }
        }
        put("p_client_op_id", operationId)
    }

    override suspend fun update(saved: Reimbursement, content: ReimbursementContent): Reimbursement {
        val old = saved.content
        if (old.copy(date = content.date, paymentMethod = content.paymentMethod, note = content.note) ==
            old
        ) {
            return saved
        }
        return write("update_reimbursement") {
            put("p_id", saved.id)
            putJsonObject("p_changes") {
                if (old.date != content.date) put("payment_date", content.date.toString())
                if (old.paymentMethod != content.paymentMethod) {
                    put("payment_method", content.paymentMethod?.code)
                }
                if (old.note != content.note) put("note", content.note)
            }
            put("p_expected_version", saved.version)
        }
    }

    override suspend fun void(id: String, reason: String) {
        write("void_reimbursement") {
            put("p_id", id)
            put("p_reason", reason)
        }
    }

    /** The server answers with the bare row: its parts are read again. */
    private suspend fun write(function: String, parameters: JsonObjectBuilder.() -> Unit): Reimbursement =
        reimbursement(
            serverCall { postgrest.rpc(function, buildJsonObject(parameters)).decodeAs<IdRow>().id }
        )
}
