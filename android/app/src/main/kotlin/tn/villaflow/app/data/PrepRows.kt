package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.ChecklistForm
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.MoveDirection
import tn.villaflow.app.domain.PrepChecklistItem
import tn.villaflow.app.domain.PrepForm
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepState
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PreparationRepository
import tn.villaflow.app.domain.TaskState

@Serializable
internal data class PrepSessionRow(
    val id: String,
    val title: String,
    @SerialName("checkin_date") val checkinDate: String,
    @SerialName("checkin_time") val checkinTime: String? = null,
    @SerialName("checkout_date") val checkoutDate: String? = null,
    @SerialName("checkout_time") val checkoutTime: String? = null,
    val note: String? = null,
    val state: String,
    @SerialName("closed_at") val closedAt: String? = null,
    val version: Int,
    @SerialName("created_at") val createdAt: String
) {
    /** Null for a state that a newer server knows and this version does not. */
    fun toDomain(): PrepSession? = PrepSession(
        id = id,
        title = title,
        checkinDate = LocalDate.parse(checkinDate),
        checkinTime = checkinTime?.let(LocalTime::parse),
        note = note,
        state = PrepState.entries.firstOrNull { it.code == state } ?: return null,
        closedAt = closedAt?.toInstant(),
        version = version,
        createdAt = createdAt.toInstant(),
        checkoutDate = checkoutDate?.let(LocalDate::parse),
        checkoutTime = checkoutTime?.let(LocalTime::parse)
    )

    companion object {
        const val COLUMNS =
            "id,title,checkin_date,checkin_time,checkout_date,checkout_time,note,state,closed_at,version,created_at"
    }
}

@Serializable
internal data class PrepTaskRow(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val zone: String,
    @SerialName("zone_order") val zoneOrder: Int,
    @SerialName("sort_order") val sortOrder: Int,
    val title: String,
    val help: String? = null,
    @SerialName("is_required") val isRequired: Boolean,
    val state: String,
    @SerialName("na_reason") val naReason: String? = null,
    @SerialName("flag_reason") val flagReason: String? = null,
    val note: String? = null,
    val version: Int,
    @SerialName("stock_item_id") val stockItemId: String? = null,
    @SerialName("resolved_reason") val resolvedReason: String? = null,
    @SerialName("resolved_at") val resolvedAt: String? = null,
    @SerialName("resolved_by") val resolvedBy: String? = null
) {
    /** Null for a state that a newer server knows and this version does not. An unknown flag still flags. */
    fun toDomain(): PrepTask? = PrepTask(
        id = id,
        sessionId = sessionId,
        zone = zone,
        zoneOrder = zoneOrder,
        sortOrder = sortOrder,
        title = title,
        help = help,
        isRequired = isRequired,
        state = TaskState.entries.firstOrNull { it.code == state } ?: return null,
        naReason = naReason,
        flag = flagReason?.let { code ->
            FlagReason.entries.firstOrNull { it.code == code }
                ?: FlagReason.OTHER
        },
        note = note,
        version = version,
        stockItemId = stockItemId,
        resolved = resolvedReason?.let { code ->
            FlagReason.entries.firstOrNull { it.code == code }
                ?: FlagReason.OTHER
        },
        resolvedAt = resolvedAt?.toInstant(),
        resolvedBy = resolvedBy
    )

    companion object {
        const val COLUMNS =
            "id,session_id,zone,zone_order,sort_order,title,help,is_required,state,na_reason," +
                "flag_reason,note,version,stock_item_id,resolved_reason,resolved_at,resolved_by"
    }
}

@Serializable
internal data class PrepChecklistRow(
    val id: String,
    val zone: String,
    @SerialName("zone_order") val zoneOrder: Int,
    @SerialName("sort_order") val sortOrder: Int,
    val title: String,
    val help: String? = null,
    @SerialName("is_required") val isRequired: Boolean,
    @SerialName("stock_item_id") val stockItemId: String? = null,
    @SerialName("is_active") val isActive: Boolean,
    val version: Int
) {
    fun toDomain() = PrepChecklistItem(
        id, zone, zoneOrder, sortOrder, title, help, isRequired, stockItemId, isActive, version
    )

    companion object {
        const val COLUMNS =
            "id,zone,zone_order,sort_order,title,help,is_required,stock_item_id,is_active,version"
    }
}

class SupabasePreparationRepository(private val postgrest: Postgrest) : PreparationRepository {
    override suspend fun start(villaId: String, form: PrepForm, operationId: String): PrepSession =
        serverCall {
            postgrest.rpc(
                "start_preparation",
                buildJsonObject {
                    put(
                        "p_payload",
                        buildJsonObject {
                            put("property_id", villaId)
                            putForm(form)
                        }
                    )
                    put("p_client_op_id", operationId)
                }
            ).decodeAs<PrepSessionRow>().toDomain() ?: throw AppException(AppError.UNKNOWN)
        }

    override suspend fun update(session: PrepSession, form: PrepForm) = call("update_preparation") {
        put("p_id", session.id)
        put("p_changes", buildJsonObject { putForm(form) })
        put("p_expected_version", session.version)
    }

    override suspend fun addTask(
        sessionId: String,
        zone: String,
        title: String,
        isRequired: Boolean,
        operationId: String
    ) = call("add_prep_task") {
        put(
            "p_payload",
            buildJsonObject {
                put("session_id", sessionId)
                put("zone", zone.trim())
                put("title", title.trim())
                put("is_required", isRequired)
            }
        )
        put("p_client_op_id", operationId)
    }

    override suspend fun setState(task: PrepTask, state: TaskState, naReason: String?) =
        call("set_prep_task_state") {
            put("p_id", task.id)
            put("p_state", state.code)
            put("p_na_reason", naReason?.trim()?.ifEmpty { null })
            put("p_expected_version", task.version)
        }

    override suspend fun flag(task: PrepTask, reason: FlagReason?) = call("flag_prep_task") {
        put("p_id", task.id)
        put("p_flag_reason", reason?.code)
        put("p_expected_version", task.version)
    }

    override suspend fun resolve(task: PrepTask) = call("resolve_prep_flag") {
        put("p_id", task.id)
        put("p_expected_version", task.version)
    }

    override suspend fun setNote(task: PrepTask, note: String) = call("update_prep_task_note") {
        put("p_id", task.id)
        put("p_note", note.trim().ifEmpty { null })
        put("p_expected_version", task.version)
    }

    override suspend fun close(session: PrepSession) = call("close_preparation") {
        put("p_id", session.id)
        put("p_expected_version", session.version)
    }

    override suspend fun reopen(session: PrepSession) = call("reopen_preparation") {
        put("p_id", session.id)
        put("p_expected_version", session.version)
    }

    override suspend fun addChecklistItem(villaId: String, form: ChecklistForm, operationId: String) =
        call("add_prep_checklist_item") {
            put(
                "p_payload",
                buildJsonObject {
                    put("property_id", villaId)
                    putChecklist(form)
                }
            )
            put("p_client_op_id", operationId)
        }

    override suspend fun updateChecklistItem(item: PrepChecklistItem, form: ChecklistForm) =
        call("update_prep_checklist_item") {
            put("p_id", item.id)
            put("p_changes", buildJsonObject { putChecklist(form) })
            put("p_expected_version", item.version)
        }

    override suspend fun deactivateChecklistItem(item: PrepChecklistItem) =
        call("deactivate_prep_checklist_item") {
            put("p_id", item.id)
            put("p_expected_version", item.version)
        }

    override suspend fun moveChecklistItem(item: PrepChecklistItem, direction: MoveDirection) =
        call("move_prep_checklist_item") {
            put("p_id", item.id)
            put("p_direction", direction.step)
            put("p_expected_version", item.version)
        }

    override suspend fun moveChecklistZone(villaId: String, zone: String, direction: MoveDirection) =
        call("move_prep_checklist_zone") {
            put("p_property_id", villaId)
            put("p_zone", zone)
            put("p_direction", direction.step)
        }

    override suspend fun renameChecklistZone(villaId: String, zone: String, name: String) =
        call("rename_prep_checklist_zone") {
            put("p_property_id", villaId)
            put("p_zone", zone)
            put("p_name", name.trim())
        }

    override suspend fun deactivateChecklistZone(villaId: String, zone: String) =
        call("deactivate_prep_checklist_zone") {
            put("p_property_id", villaId)
            put("p_zone", zone)
        }

    private fun JsonObjectBuilder.putChecklist(form: ChecklistForm) {
        put("zone", form.zone.trim())
        put("title", form.title.trim())
        put("is_required", form.isRequired)
        put("stock_item_id", form.stockItemId)
    }

    private fun JsonObjectBuilder.putForm(form: PrepForm) {
        put("title", form.title.trim())
        put("checkin_date", form.checkinDate?.toString())
        put("checkin_time", form.checkinTime?.toString().orEmpty())
        put("checkout_date", form.checkoutDate?.toString())
        put("checkout_time", form.checkoutTime?.toString().orEmpty())
        put("note", form.note.trim())
    }

    private suspend fun call(function: String, parameters: JsonObjectBuilder.() -> Unit) {
        serverCall { postgrest.rpc(function, buildJsonObject(parameters)) }
    }
}
