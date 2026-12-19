package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import java.time.Clock
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.DeviceRepository
import tn.villaflow.app.domain.Notification
import tn.villaflow.app.domain.NotificationRepository
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.prepOf

@Serializable
internal data class NotificationRow(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    @SerialName("entity_type") val entityType: String? = null,
    @SerialName("entity_id") val entityId: String? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String
) {
    fun toDomain() = Notification(
        id = id,
        type = NotificationType.of(type),
        title = title,
        body = body,
        operation = operationRef(entityType, entityId),
        createdAt = createdAt.toInstant(),
        isRead = readAt != null,
        productId = productOf(entityType, entityId),
        prep = prepOf(entityType, entityId)
    )

    companion object {
        const val COLUMNS = "id,type,title,body,entity_type,entity_id,read_at,created_at"
    }
}

fun productOf(type: String?, id: String?): String? = id.takeIf { type == "stock_item" }

fun operationRef(type: String?, id: String?): OperationRef? {
    val known = OperationType.entries.firstOrNull { it.code == type } ?: return null
    return id?.let { OperationRef(known, it) }
}

@Serializable
private data class PreferenceRow(val type: String)

class SupabaseNotificationRepository(private val postgrest: Postgrest, private val clock: Clock) :
    NotificationRepository {
    override suspend fun markRead(id: String) = serverCall {
        postgrest.from("notifications").update(read()) {
            filter {
                eq("id", id)
                exact("read_at", null)
            }
        }
        Unit
    }

    override suspend fun markAllRead(villaId: String, upTo: Instant) = serverCall {
        postgrest.from("notifications").update(read()) {
            filter {
                eq("property_id", villaId)
                exact("read_at", null)
                lte("created_at", upTo.toString())
            }
        }
        Unit
    }

    override suspend fun disabledTypes(villaId: String): Set<NotificationType> = serverCall {
        postgrest
            .from("notification_preferences")
            .select(Columns.list("type")) {
                filter {
                    eq("property_id", villaId)
                    eq("enabled", false)
                }
            }.decodeList<PreferenceRow>()
            .mapNotNull { NotificationType.of(it.type) }
            .toSet()
    }

    override suspend fun setEnabled(
        villaId: String,
        userId: String,
        type: NotificationType,
        enabled: Boolean
    ) = serverCall {
        val row =
            buildJsonObject {
                put("user_id", userId)
                put("property_id", villaId)
                put("type", type.code)
                put("enabled", enabled)
            }
        postgrest.from("notification_preferences").upsert(row) { onConflict = "user_id,property_id,type" }
        Unit
    }

    private fun read() = buildJsonObject { put("read_at", clock.instant().toString()) }
}

class SupabaseDeviceRepository(private val postgrest: Postgrest) : DeviceRepository {
    override suspend fun register(token: String) = serverCall {
        postgrest.rpc("register_device", buildJsonObject { put("p_token", token) })
        Unit
    }
}
