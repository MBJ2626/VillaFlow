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
import tn.villaflow.app.domain.FlagReason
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
        createdAt = createdAt.toInstant()
    )

    companion object {
        const val COLUMNS = "id,title,checkin_date,checkin_time,note,state,closed_at,version,created_at"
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
    val version: Int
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
        version = version
    )

    companion object {
        const val COLUMNS =
            "id,session_id,zone,zone_order,sort_order,title,help,is_required,state,na_reason,flag_reason,note,version"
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

    private fun JsonObjectBuilder.putForm(form: PrepForm) {
        put("title", form.title.trim())
        put("checkin_date", form.checkinDate?.toString())
        put("checkin_time", form.checkinTime?.toString().orEmpty())
        put("note", form.note.trim())
    }

    private suspend fun call(function: String, parameters: JsonObjectBuilder.() -> Unit) {
        serverCall { postgrest.rpc(function, buildJsonObject(parameters)) }
    }
}
