package tn.villaflow.app

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseContent
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.Voiding

val villa = Villa("villa", "Villa Yasmine", "Hammamet", BigDecimal("200.000"))
val owner = Member("owner", "Sami", Role.OWNER)
val manager = Member("manager", "Karim", Role.MANAGER)
val invitation =
    ReceivedInvitation("invitation", "Villa Yasmine", "Sami", Instant.parse("2026-12-24T09:00:00Z"))

fun expense(
    id: String,
    title: String = "Test",
    amount: String = "50",
    day: Int = 10,
    source: FundingSource = FundingSource.CASHBOX,
    categoryId: String = "category",
    supplier: String? = null,
    voided: Boolean = false,
    version: Int = 1,
    author: Member = manager
) = Expense(
    id = id,
    content =
    ExpenseContent(
        title = title,
        categoryId = categoryId,
        amount = BigDecimal(amount).setScale(3),
        date = LocalDate.of(2026, 12, day),
        source = source,
        supplier = supplier,
        paymentMethod = null,
        description = null
    ),
    version = version,
    authorId = author.userId,
    authorName = author.name,
    createdAt = Instant.parse("2026-12-10T09:00:00Z"),
    voiding = if (voided) Voiding("Doublon", author.name, Instant.parse("2026-12-12T09:00:00Z")) else null,
    receiptCount = 0
)

/** Records calls, and fails the next one when [failure] is set. */
open class Recorder {
    val calls = mutableListOf<String>()
    var failure: AppError? = null

    protected fun record(call: String) {
        calls += call
        failure?.let {
            failure = null
            throw AppException(it)
        }
    }
}

class FakeAuth(initial: Boolean? = false) :
    Recorder(),
    AuthRepository {
    override val signedIn = MutableStateFlow(initial)

    override suspend fun signIn(email: String, password: String) {
        record("signIn $email $password")
        signedIn.value = true
    }

    override suspend fun signOut() {
        record("signOut")
        signedIn.value = false
    }
}

class FakeVillas :
    Recorder(),
    VillaRepository {
    var name = "Sami"
    var mine: Pair<Villa, Member>? = villa to owner
    var invitations = listOf<ReceivedInvitation>()
    var overview = VillaOverview(listOf(owner), null, hasOpeningBalance = false)

    override suspend fun myName(): String {
        record("myName")
        return name
    }

    override suspend fun saveMyName(name: String) {
        record("saveMyName $name")
        this.name = name
    }

    override suspend fun myVilla() = mine

    override suspend fun receivedInvitations() = invitations

    override suspend fun overview(villaId: String): VillaOverview {
        record("overview")
        return overview
    }

    override suspend fun createVilla(name: String, address: String?, operationId: String) =
        record("createVilla $name $address $operationId")

    override suspend fun openCashbox(
        villaId: String,
        amount: BigDecimal,
        date: LocalDate,
        operationId: String
    ) = record("openCashbox $amount $date $operationId")

    override suspend fun invite(villaId: String, email: String) = record("invite $email")

    override suspend fun acceptInvitation(invitationId: String) = record("accept $invitationId")

    override suspend fun removeManager(villaId: String, userId: String) = record("remove $userId")

    override suspend fun updateVilla(villa: Villa) = record("update $villa")
}
