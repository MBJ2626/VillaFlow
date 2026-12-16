package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.VillaRepository

class SupabaseVillaRepository(private val postgrest: Postgrest, private val currentUserId: () -> String?) :
    VillaRepository {
    override suspend fun myName(): String = serverCall {
        val me = requireUserId()
        postgrest
            .from("profiles")
            .select(Columns.list("full_name")) { filter { eq("id", me) } }
            .decodeSingle<NameRow>()
            .fullName
    }

    override suspend fun saveMyName(name: String) = serverCall {
        val me = requireUserId()
        postgrest.from("profiles").update(buildJsonObject { put("full_name", name) }) {
            filter { eq("id", me) }
        }
        Unit
    }

    override suspend fun myVilla(): Pair<Villa, Member>? = serverCall {
        val me = requireUserId()
        postgrest
            .from("property_members")
            .select(
                Columns.raw(
                    "user_id,role,profiles(full_name)," +
                        "properties(id,name,address,low_cash_threshold,manager_can_manage_categories)"
                )
            ) {
                filter {
                    eq("user_id", me)
                    eq("status", "active")
                }
                order("joined_at", Order.ASCENDING)
                limit(1)
            }.decodeList<MembershipRow>()
            .firstOrNull()
            ?.let { row -> row.properties?.let { it.toDomain() to row.toDomain() } }
    }

    override suspend fun receivedInvitations(): List<ReceivedInvitation> = serverCall {
        postgrest.rpc("my_invitations").decodeList<ReceivedInvitationRow>().map { it.toDomain() }
    }

    override suspend fun overview(villaId: String): VillaOverview = serverCall {
        val members =
            postgrest
                .from("property_members")
                .select(Columns.raw("user_id,role,profiles(full_name)")) {
                    filter {
                        eq("property_id", villaId)
                        eq("status", "active")
                    }
                    order("joined_at", Order.ASCENDING)
                }.decodeList<MembershipRow>()
        val invitation =
            postgrest
                .from("invitations")
                .select(Columns.list("email", "expires_at")) {
                    filter {
                        eq("property_id", villaId)
                        eq("status", "pending")
                        gt("expires_at", Instant.now().toString())
                    }
                }.decodeList<SentInvitationRow>()
                .firstOrNull()
        val opening =
            postgrest
                .from("cashbox_transactions")
                .select(Columns.list("id")) {
                    filter {
                        eq("property_id", villaId)
                        eq("type", "opening_balance")
                        eq("status", "active")
                    }
                    limit(1)
                }.decodeList<IdRow>()
        VillaOverview(members.map { it.toDomain() }, invitation?.toDomain(), opening.isNotEmpty())
    }

    override suspend fun createVilla(name: String, address: String?, operationId: String) =
        call("create_property") {
            put("p_name", name)
            put("p_address", address)
            put("p_client_op_id", operationId)
        }

    override suspend fun openCashbox(
        villaId: String,
        amount: BigDecimal,
        date: LocalDate,
        operationId: String
    ) = call("create_cash_movement") {
        putJsonObject("p_payload") {
            put("property_id", villaId)
            put("type", "opening_balance")
            put("amount", amount.toPlainString())
            put("transaction_date", date.toString())
        }
        put("p_client_op_id", operationId)
    }

    override suspend fun invite(villaId: String, email: String) = call("invite_member") {
        put("p_property_id", villaId)
        put("p_email", email)
    }

    override suspend fun acceptInvitation(invitationId: String) =
        call("accept_invitation") { put("p_invitation_id", invitationId) }

    override suspend fun removeManager(villaId: String, userId: String) = call("remove_member") {
        put("p_property_id", villaId)
        put("p_user_id", userId)
    }

    override suspend fun updateVilla(villa: Villa) = serverCall {
        val updated =
            postgrest
                .from("properties")
                .update(
                    buildJsonObject {
                        put("name", villa.name)
                        put("address", villa.address)
                        put("low_cash_threshold", villa.lowCashThreshold.toPlainString())
                        put("manager_can_manage_categories", villa.managerCanManageCategories)
                    }
                ) {
                    select(Columns.list("id"))
                    filter { eq("id", villa.id) }
                }.decodeList<IdRow>()
        // Row level security hides the row from anyone but the owner instead of failing.
        if (updated.isEmpty()) throw AppException(AppError.OWNER_ONLY)
    }

    private suspend fun call(function: String, parameters: JsonObjectBuilder.() -> Unit) = serverCall {
        postgrest.rpc(function, buildJsonObject(parameters))
        Unit
    }

    private fun requireUserId() = currentUserId() ?: throw AppException(AppError.NOT_AUTHENTICATED)
}
