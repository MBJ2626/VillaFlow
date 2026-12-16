package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant

enum class Role { OWNER, MANAGER }

data class Villa(
    val id: String,
    val name: String,
    val address: String?,
    val lowCashThreshold: BigDecimal,
    val managerCanManageCategories: Boolean = true
)

data class Member(val userId: String, val name: String, val role: Role)

/** An invitation the signed-in person can accept. */
data class ReceivedInvitation(
    val id: String,
    val villaName: String,
    val inviterName: String,
    val expiresAt: Instant
)

/** An invitation the owner sent, still waiting. */
data class SentInvitation(val email: String, val expiresAt: Instant)

/** Who is in the villa, and what the owner still has to set up. */
data class VillaOverview(
    val members: List<Member>,
    val pendingInvitation: SentInvitation?,
    val hasOpeningBalance: Boolean
) {
    val manager: Member? get() = members.firstOrNull { it.role == Role.MANAGER }
}
