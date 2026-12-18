package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.PostgrestFilterBuilder
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

private val NOTIFICATIONS_KEPT = Duration.ofDays(90)

/** What the phone keeps of a villa. The names are stored with the rows. */
internal enum class Kind(
    val table: String,
    val columns: String,
    val filter: PostgrestFilterBuilder.() -> Unit = {}
) {
    MEMBER("property_members", "id,user_id,role,joined_at,profiles(full_name)", { eq("status", "active") }),
    INVITATION("invitations", "id,email,expires_at", { eq("status", "pending") }),
    CATEGORY("categories", "id,name,icon,sort_order,is_active"),
    EXPENSE("expenses", ExpenseRow.COLUMNS),
    MOVEMENT("cashbox_transactions", MovementRow.COLUMNS),

    /** Those of cancelled expenses are left out. */
    ADVANCE("personal_advances", AdvanceRow.COLUMNS, { eq("status", "active") }),
    REIMBURSEMENT("reimbursements", ReimbursementRow.COLUMNS),
    COMMENT("comments", "id,body,entity_id,author_id,created_at,edited_at,profiles(full_name)"),
    RECEIPT(
        "attachments",
        "id,file_name,mime_type,storage_path,created_at,expense_id,cashbox_transaction_id,reimbursement_id," +
            "prep_task_id"
    ),
    CHANGE(
        "activity_logs",
        "id,entity_type,entity_id,action,old_values,new_values,reason,created_at,profiles(full_name)"
    ),

    /** Only those of the signed-in person: the server hides the others. */
    NOTIFICATION(
        "notifications",
        NotificationRow.COLUMNS,
        { gte("created_at", Instant.now().minus(NOTIFICATIONS_KEPT).toString()) }
    ),

    STOCK_CATEGORY("stock_categories", StockCategoryRow.COLUMNS),

    /** Archived ones included: their movements stay in the history. */
    STOCK_ITEM("stock_items", StockItemRow.COLUMNS),
    STOCK_MOVEMENT("stock_movements", StockMovementRow.COLUMNS),

    /** Received and cancelled lines included: their history refers to them. */
    SHOPPING("shopping_items", ShoppingItemRow.COLUMNS),

    /** Closed ones included: the home screen offers the earlier preparations. */
    PREP_SESSION("prep_sessions", PrepSessionRow.COLUMNS),
    PREP_TASK("prep_tasks", PrepTaskRow.COLUMNS),

    /** Deactivated items included: they stay readable, and the list shows the active ones. */
    PREP_CHECKLIST("prep_checklist_items", PrepChecklistRow.COLUMNS),

    /** The last one only, and the same for every villa. */
    RATE("exchange_rates", "id:rate_date,rate_date,rate")
}

/** Reads the whole villa. The rows are kept as received, so that the phone stores what the server said. */
class VillaReader(private val postgrest: Postgrest) {
    /** [changesSince] spares reading the whole history again: its rows never change. */
    internal suspend fun read(villaId: String, changesSince: Instant?): Map<Kind, List<JsonObject>> =
        serverCall {
            coroutineScope {
                Kind.entries.map { kind ->
                    async {
                        kind to
                            if (kind == Kind.RATE) {
                                lastRate()
                            } else {
                                rows(kind, villaId, changesSince.takeIf { kind == Kind.CHANGE })
                            }
                    }
                }.awaitAll().toMap()
            }
        }

    private suspend fun lastRate(): List<JsonObject> = postgrest
        .from(Kind.RATE.table)
        .select(Columns.raw(Kind.RATE.columns)) {
            order("rate_date", Order.DESCENDING)
            limit(1)
        }.decodeList<JsonObject>()

    private suspend fun rows(kind: Kind, villaId: String, since: Instant?): List<JsonObject> =
        readAll { range ->
            postgrest
                .from(kind.table)
                .select(Columns.raw(kind.columns)) {
                    filter {
                        eq("property_id", villaId)
                        kind.filter(this)
                        if (since != null) gte("created_at", since.toString())
                    }
                    // A row added between two pages can only be read twice, never missed.
                    order("id", Order.ASCENDING)
                    range(range)
                }.decodeList<JsonObject>()
        }
}

internal val JsonObject.id: String get() = getValue("id").jsonPrimitive.content
