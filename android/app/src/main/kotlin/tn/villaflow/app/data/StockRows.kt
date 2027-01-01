package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.PurchaseLine
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.SettledLine
import tn.villaflow.app.domain.ShoppingForm
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.StockCountForm
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemContent
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.StockMovementForm
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.StockReason
import tn.villaflow.app.domain.StockReceptionForm
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.domain.parseQuantity
import tn.villaflow.app.domain.plain

private const val QUANTITY_DECIMALS = 3

@Serializable
internal data class StockCategoryRow(
    val id: String,
    val name: String,
    @SerialName("sort_order") val sortOrder: Int,
    @SerialName("is_active") val isActive: Boolean
) {
    fun toDomain() = StockCategory(id, name, sortOrder, isActive)

    companion object {
        const val COLUMNS = "id,name,sort_order,is_active"
    }
}

@Serializable
internal data class StockItemRow(
    val id: String,
    @SerialName("category_id") val categoryId: String,
    val name: String,
    val unit: String,
    @SerialName("minimum_quantity") @Serializable(with = AmountSerializer::class) val minimum: BigDecimal,
    @SerialName(
        "target_quantity"
    ) @Serializable(with = AmountSerializer::class) val target: BigDecimal? = null,
    val location: String? = null,
    val brand: String? = null,
    val notes: String? = null,
    val status: String,
    val version: Int,
    @SerialName("created_at") val createdAt: String
) {
    fun toDomain() = StockItem(
        id = id,
        content =
        StockItemContent(
            name = name,
            categoryId = categoryId,
            unit = StockUnit.entries.first { it.code == unit },
            minimum = minimum.setScale(QUANTITY_DECIMALS),
            target = target?.setScale(QUANTITY_DECIMALS),
            location = location,
            brand = brand,
            notes = notes
        ),
        isArchived = status == "archived",
        version = version,
        createdAt = createdAt.toInstant()
    )

    companion object {
        const val COLUMNS =
            "id,category_id,name,unit,minimum_quantity,target_quantity,location,brand,notes,status,version,created_at"
    }
}

@Serializable
internal data class ReceptionKeyRow(@SerialName("client_op_id") val operationId: String)

@Serializable
internal data class StockMovementRow(
    val id: String,
    @SerialName("stock_item_id") val itemId: String,
    val kind: String,
    val reason: String,
    val direction: String,
    @Serializable(with = AmountSerializer::class) val quantity: BigDecimal,
    @SerialName("quantity_before") @Serializable(with = AmountSerializer::class) val before: BigDecimal,
    @SerialName("quantity_after") @Serializable(with = AmountSerializer::class) val after: BigDecimal,
    @SerialName("movement_date") val date: String,
    val comment: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("reverses_id") val reversesId: String? = null,
    @SerialName("reception_id") val receptionId: String? = null,
    @SerialName("expense_id") val expenseId: String? = null,
    @SerialName("client_op_id") val operationId: String? = null,
    /** The key of the purchase that brought it: its entries carry none of their own. */
    val reception: ReceptionKeyRow? = null,
    val author: NameRow? = null
) {
    /** Null for a kind or a reason that a newer server knows and this version does not. */
    fun toDomain(): StockMovement? = StockMovement(
        id = id,
        itemId = itemId,
        kind = StockMovementKind.entries.firstOrNull { it.code == kind } ?: return null,
        reason = StockReason.entries.firstOrNull { it.code == reason } ?: return null,
        direction = Direction.entries.first { it.code == direction },
        quantity = quantity.setScale(QUANTITY_DECIMALS),
        before = before.setScale(QUANTITY_DECIMALS),
        after = after.setScale(QUANTITY_DECIMALS),
        date = LocalDate.parse(date),
        comment = comment,
        author = author?.fullName.orEmpty(),
        createdAt = createdAt.toInstant(),
        reversesId = reversesId,
        fromReception = receptionId != null,
        expenseId = expenseId,
        receptionId = receptionId,
        operationId = operationId ?: reception?.operationId
    )

    companion object {
        const val COLUMNS =
            "id,stock_item_id,kind,reason,direction,quantity,quantity_before,quantity_after,movement_date," +
                "comment,created_at,client_op_id,reverses_id,reception_id,expense_id," +
                "reception:stock_receptions(client_op_id),author:profiles!stock_movements_created_by_fkey(full_name)"
    }
}

/** Quantities go as text, like amounts: no binary floating point on the way. */
private fun StockItemContent.toJson(): Map<String, JsonPrimitive> = mapOf(
    "name" to JsonPrimitive(name),
    "category_id" to JsonPrimitive(categoryId),
    "unit" to JsonPrimitive(unit.code),
    "minimum_quantity" to JsonPrimitive(minimum.plain()),
    "target_quantity" to JsonPrimitive(target?.plain()),
    "location" to JsonPrimitive(location),
    "brand" to JsonPrimitive(brand),
    "notes" to JsonPrimitive(notes)
)

internal fun StockItemContent.changesFrom(saved: StockItemContent): JsonObject {
    val before = saved.toJson()
    return JsonObject(toJson().filter { (key, value) -> before[key] != value })
}

class SupabaseStockRepository(private val postgrest: Postgrest) : StockRepository {
    override suspend fun create(
        villaId: String,
        content: StockItemContent,
        quantity: BigDecimal,
        operationId: String
    ): StockItem = write("create_stock_item") {
        put(
            "p_payload",
            JsonObject(
                content.toJson() +
                    ("property_id" to JsonPrimitive(villaId)) +
                    ("quantity" to JsonPrimitive(quantity.plain()))
            )
        )
        put("p_client_op_id", operationId)
    }

    override suspend fun update(saved: StockItem, content: StockItemContent): StockItem {
        val changes = content.changesFrom(saved.content)
        if (changes.isEmpty()) return saved
        return write("update_stock_item") {
            put("p_id", saved.id)
            put("p_changes", changes)
            put("p_expected_version", saved.version)
        }
    }

    override suspend fun archive(saved: StockItem): StockItem = write("archive_stock_item") {
        put("p_id", saved.id)
        put("p_expected_version", saved.version)
    }

    override suspend fun record(form: StockMovementForm) {
        val quantity = form.parsedQuantity() ?: throw AppException(AppError.QUANTITY_INVALID)
        serverCall {
            postgrest.rpc(
                "record_stock_movement",
                buildJsonObject {
                    put(
                        "p_payload",
                        buildJsonObject {
                            put("stock_item_id", form.itemId)
                            put("kind", form.kind.code)
                            put("reason", form.reason.code)
                            put(
                                if (form.kind ==
                                    StockMovementKind.ADJUSTMENT
                                ) {
                                    "counted_quantity"
                                } else {
                                    "quantity"
                                },
                                quantity.plain()
                            )
                            put("movement_date", form.date)
                            put("comment", form.comment.trim().ifEmpty { null })
                        }
                    )
                    put("p_client_op_id", form.operationId)
                }
            )
        }
    }

    override suspend fun count(villaId: String, form: StockCountForm) {
        serverCall {
            postgrest.rpc(
                "record_stock_count",
                buildJsonObject {
                    put(
                        "p_payload",
                        buildJsonObject {
                            put("property_id", villaId)
                            put("movement_date", form.date)
                            put("comment", form.comment)
                            put(
                                "lines",
                                JsonArray(
                                    form.lines.map { line ->
                                        val counted =
                                            line.parsed ?: throw AppException(AppError.QUANTITY_INVALID)
                                        buildJsonObject {
                                            put("stock_item_id", line.itemId)
                                            put("counted_quantity", counted.plain())
                                        }
                                    }
                                )
                            )
                        }
                    )
                    put("p_client_op_id", form.operationId)
                }
            )
        }
    }

    override suspend fun reverse(movementId: String, reason: String, operationId: String) {
        serverCall {
            postgrest.rpc(
                "reverse_stock_movement",
                buildJsonObject {
                    put("p_id", movementId)
                    put("p_reason", reason.trim())
                    put("p_client_op_id", operationId)
                }
            )
        }
    }

    override suspend fun purchase(
        villaId: String,
        content: ExpenseContent,
        lines: List<PurchaseLine>,
        operationId: String,
        settles: List<SettledLine>
    ): SavedExpense = serverCall {
        postgrest.rpc(
            "create_stock_purchase",
            buildJsonObject {
                put("p_expense", JsonObject(content.toJson() + ("property_id" to JsonPrimitive(villaId))))
                put(
                    "p_lines",
                    JsonArray(
                        lines.toJson() +
                            settles.map { buildJsonObject { put("shopping_item_id", it.shoppingItemId) } }
                    )
                )
                put("p_client_op_id", operationId)
            }
        ).decodeAs<ExpenseRow>().toSaved()
    }

    override suspend fun receive(form: StockReceptionForm) {
        serverCall {
            postgrest.rpc(
                "receive_stock_purchase",
                buildJsonObject {
                    put("p_expense_id", form.expenseId)
                    put(
                        "p_payload",
                        buildJsonObject {
                            put("reception_date", form.date)
                            put("note", form.note.trim().ifEmpty { null })
                            put("lines", form.lines.toJson())
                        }
                    )
                    put("p_client_op_id", form.operationId)
                }
            )
        }
    }

    private fun List<PurchaseLine>.toJson() = JsonArray(
        map { line ->
            val quantity = line.parsed() ?: throw AppException(AppError.QUANTITY_INVALID)
            buildJsonObject {
                put("stock_item_id", line.itemId)
                put("quantity", quantity.plain())
                line.shoppingItemId?.let { put("shopping_item_id", it) }
            }
        }
    )

    override suspend fun addShopping(villaId: String, form: ShoppingForm) {
        serverCall {
            postgrest.rpc(
                "add_shopping_item",
                buildJsonObject {
                    put(
                        "p_payload",
                        buildJsonObject {
                            put("property_id", villaId)
                            if (form.itemId != null) {
                                put("stock_item_id", form.itemId)
                            } else {
                                put("label", form.label.trim())
                                put("unit", form.unit.code)
                            }
                            put("wanted_quantity", form.parsedWanted()?.plain())
                            put("priority", form.priority.code)
                            put("note", form.note.trim().ifEmpty { null })
                        }
                    )
                    put("p_client_op_id", form.operationId)
                }
            )
        }
    }

    override suspend fun setShoppingState(line: ShoppingItem, state: ShoppingState) {
        serverCall {
            postgrest.rpc(
                "set_shopping_state",
                buildJsonObject {
                    put("p_id", line.id)
                    put("p_state", state.code)
                    put("p_expected_version", line.version)
                }
            )
        }
    }

    override suspend fun updateShopping(line: ShoppingItem, wanted: String, priority: ShoppingPriority) {
        val quantity =
            if (wanted.isBlank()) {
                ""
            } else {
                (
                    parseQuantity(wanted, line.unit, zeroAllowed = false)
                        ?: throw AppException(AppError.QUANTITY_INVALID)
                    )
                    .plain()
            }
        serverCall {
            postgrest.rpc(
                "update_shopping_item",
                buildJsonObject {
                    put("p_id", line.id)
                    put(
                        "p_changes",
                        buildJsonObject {
                            put("wanted_quantity", quantity)
                            put("priority", priority.code)
                        }
                    )
                    put("p_expected_version", line.version)
                }
            )
        }
    }

    private suspend fun write(function: String, parameters: JsonObjectBuilder.() -> Unit): StockItem =
        serverCall {
            postgrest.rpc(function, buildJsonObject(parameters)).decodeAs<StockItemRow>().toDomain()
        }
}

@Serializable
internal data class ShoppingItemRow(
    val id: String,
    @SerialName("stock_item_id") val itemId: String? = null,
    val label: String? = null,
    @SerialName(
        "wanted_quantity"
    ) @Serializable(with = AmountSerializer::class) val wanted: BigDecimal? = null,
    val unit: String,
    val priority: String,
    val note: String? = null,
    val state: String,
    val version: Int,
    @SerialName("client_op_id") val operationId: String,
    @SerialName("created_at") val createdAt: String,
    val author: NameRow? = null
) {
    /** Null for a state or a unit that a newer server knows and this version does not. */
    fun toDomain(): ShoppingItem? = ShoppingItem(
        id = id,
        itemId = itemId,
        label = label,
        wanted = wanted?.setScale(QUANTITY_DECIMALS),
        unit = StockUnit.entries.firstOrNull { it.code == unit } ?: return null,
        priority = ShoppingPriority.entries.firstOrNull { it.code == priority } ?: ShoppingPriority.NORMAL,
        note = note,
        state = ShoppingState.entries.firstOrNull { it.code == state } ?: return null,
        version = version,
        author = author?.fullName.orEmpty(),
        createdAt = createdAt.toInstant(),
        operationId = operationId
    )

    companion object {
        const val COLUMNS =
            "id,stock_item_id,label,wanted_quantity,unit,priority,note,state,version,client_op_id," +
                "created_at," +
                "author:profiles!shopping_items_created_by_fkey(full_name)"
    }
}
