package tn.villaflow.app

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.minimalConfig
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import tn.villaflow.app.ui.villaToday

fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

/** Someone else at the same time, on another phone: a second connection, which does what the app does. */
class OtherMember {
    val client =
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) { minimalConfig() }
            install(Postgrest)
            install(Storage)
            install(Realtime)
        }

    suspend fun signIn(login: String) = client.auth.signInWith(Email) {
        email = "$login@villaflow.test"
        password = LOCAL_PASSWORD
    }

    suspend fun villaId(): String = rows("properties").single().text("id")

    suspend fun rows(table: String): List<JsonObject> = client.postgrest.from(table).select().decodeList()

    suspend fun expenses(title: String): List<JsonObject> =
        client.postgrest.from("expenses").select { filter { eq("title", title) } }.decodeList()

    /** In the villa and the category of an expense that exists. */
    suspend fun addExpense(title: String, amount: String, source: String): JsonObject {
        val model = rows("expenses").first()
        return call("create_expense") {
            putJsonObject("p_payload") {
                put("property_id", model.text("property_id"))
                put("category_id", model.text("category_id"))
                put("title", title)
                put("amount", amount)
                put("expense_date", villaToday().toString())
                put("funding_source", source)
            }
            put("p_client_op_id", UUID.randomUUID().toString())
        }
    }

    suspend fun changeAmount(expense: JsonObject, amount: String) = call("update_expense") {
        put("p_id", expense.text("id"))
        putJsonObject("p_changes") { put("amount", amount) }
        put("p_expected_version", expense.text("version").toInt())
    }

    suspend fun voidExpense(id: String) = call("void_expense") {
        put("p_id", id)
        put("p_reason", "Fin de l'essai")
    }

    suspend fun call(function: String, parameters: JsonObjectBuilder.() -> Unit): JsonObject =
        client.postgrest.rpc(function, buildJsonObject(parameters)).decodeAs()

    suspend fun close() = client.close()
}
