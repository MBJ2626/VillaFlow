package tn.villaflow.app.data

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonPrimitive
import tn.villaflow.app.domain.ExchangeRate
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SentInvitation
import tn.villaflow.app.domain.Villa

/** Reads a JSON number from its raw text, never through a Double, and writes a string. */
internal object AmountSerializer : KSerializer<BigDecimal> {
    override val descriptor = PrimitiveSerialDescriptor("Amount", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): BigDecimal =
        BigDecimal((decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content)

    override fun serialize(encoder: Encoder, value: BigDecimal) = encoder.encodeString(value.toPlainString())
}

@Serializable
internal data class NameRow(@SerialName("full_name") val fullName: String)

@Serializable
internal data class RateRow(
    @SerialName("rate_date") val date: String,
    @Serializable(with = AmountSerializer::class) val rate: BigDecimal
) {
    fun toDomain() = ExchangeRate(rate, LocalDate.parse(date))
}

@Serializable
internal data class IdRow(val id: String)

@Serializable
internal data class OperationIdRow(@SerialName("client_op_id") val operationId: String? = null)

@Serializable
internal data class VillaRow(
    val id: String,
    val name: String,
    val address: String? = null,
    @SerialName("low_cash_threshold") @Serializable(with = AmountSerializer::class) val lowCashThreshold:
    BigDecimal,
    @SerialName("manager_can_manage_categories") val managerCanManageCategories: Boolean = true
) {
    fun toDomain() = Villa(id, name, address, lowCashThreshold, managerCanManageCategories)
}

@Serializable
internal data class MembershipRow(
    @SerialName("user_id") val userId: String,
    val role: String,
    val profiles: NameRow,
    val properties: VillaRow? = null,
    @SerialName("joined_at") val joinedAt: String? = null
) {
    fun toDomain() = Member(userId, profiles.fullName, if (role == "owner") Role.OWNER else Role.MANAGER)
}

@Serializable
internal data class SentInvitationRow(val email: String, @SerialName("expires_at") val expiresAt: String) {
    fun toDomain() = SentInvitation(email, expiresAt.toInstant())
}

@Serializable
internal data class ReceivedInvitationRow(
    val id: String,
    @SerialName("property_name") val propertyName: String,
    @SerialName("inviter_name") val inviterName: String,
    @SerialName("expires_at") val expiresAt: String
) {
    fun toDomain() = ReceivedInvitation(id, propertyName, inviterName, expiresAt.toInstant())
}
