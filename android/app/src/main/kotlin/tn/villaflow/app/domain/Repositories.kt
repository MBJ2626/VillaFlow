package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Every function throws [AppException] when it fails. */
interface AuthRepository {
    /** Null while the stored session is being read. */
    val signedIn: Flow<Boolean?>

    suspend fun signIn(email: String, password: String)

    /** Forgets the session on this phone, even offline. */
    suspend fun signOut()
}

/** Every function throws [AppException] when it fails. Operation ids make a retry harmless. */
interface VillaRepository {
    suspend fun myName(): String

    suspend fun saveMyName(name: String)

    /** The villa of the signed-in person and their own membership, or null before onboarding. */
    suspend fun myVilla(): Pair<Villa, Member>?

    suspend fun receivedInvitations(): List<ReceivedInvitation>

    suspend fun overview(villaId: String): VillaOverview

    suspend fun createVilla(name: String, address: String?, operationId: String)

    suspend fun openCashbox(villaId: String, amount: BigDecimal, date: LocalDate, operationId: String)

    suspend fun invite(villaId: String, email: String)

    suspend fun acceptInvitation(invitationId: String)

    suspend fun removeManager(villaId: String, userId: String)

    suspend fun updateVilla(villa: Villa)
}
