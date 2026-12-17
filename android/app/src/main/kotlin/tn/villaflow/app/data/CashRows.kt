package tn.villaflow.app.data

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tn.villaflow.app.domain.AMOUNT_DECIMALS
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.MovementContent
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.ReimbursementContent
import tn.villaflow.app.domain.ReimbursementPart
import tn.villaflow.app.domain.total

@Serializable
internal data class MovementRow(
    val id: String,
    val type: String,
    val direction: String,
    @Serializable(with = AmountSerializer::class) val amount: BigDecimal,
    @SerialName("transaction_date") val date: String,
    val note: String? = null,
    @SerialName("expense_id") val expenseId: String? = null,
    @SerialName("reimbursement_id") val reimbursementId: String? = null,
    @SerialName("reverses_id") val reversesId: String? = null,
    @SerialName("void_reason") val voidReason: String? = null,
    val version: Int,
    @SerialName("created_at") val createdAt: String,
    // Absent from the answer of a write, which is the bare row.
    val author: NameRow? = null,
    val expenses: TitleRow? = null,
    @SerialName("client_op_id") val operationId: String? = null,
    // Absent from the rows an earlier version of the app kept, until the next reading.
    @SerialName("created_by") val authorId: String = "",
    @SerialName("eur_rate") @Serializable(with = AmountSerializer::class) val rate: BigDecimal? = null
) {
    fun toDomain() = CashMovement(
        id = id,
        content =
        MovementContent(
            type = MovementType.entries.first { it.code == type },
            direction = Direction.entries.first { it.code == direction },
            amount = amount.setScale(AMOUNT_DECIMALS),
            date = LocalDate.parse(date),
            note = note
        ),
        version = version,
        authorId = authorId,
        authorName = author?.fullName.orEmpty(),
        createdAt = createdAt.toInstant(),
        voidReason = voidReason,
        origin =
        expenseId?.let { OperationRef(OperationType.EXPENSE, it) }
            ?: reimbursementId?.let { OperationRef(OperationType.REIMBURSEMENT, it) },
        originTitle = expenses?.title,
        isReversal = reversesId != null,
        operationId = operationId,
        rate = rate
    )

    companion object {
        const val COLUMNS =
            "id,type,direction,amount,transaction_date,note,expense_id,reimbursement_id,reverses_id," +
                "void_reason,version,created_by,created_at,client_op_id,eur_rate," +
                "author:profiles!cashbox_transactions_created_by_fkey(full_name),expenses(title)"
    }
}

@Serializable
internal data class TitleRow(
    val title: String,
    @SerialName("expense_date") val date: String? = null,
    @SerialName("eur_rate") @Serializable(with = AmountSerializer::class) val rate: BigDecimal? = null
)

@Serializable
internal data class AdvanceRow(
    val id: String,
    @SerialName("expense_id") val expenseId: String,
    @Serializable(with = AmountSerializer::class) val amount: BigDecimal,
    @SerialName("created_at") val createdAt: String,
    val manager: NameRow,
    val expenses: TitleRow,
    @SerialName("reimbursement_allocations") val allocations: List<AllocationRow>
) {
    fun toDomain() = Advance(
        id = id,
        expenseId = expenseId,
        title = expenses.title,
        date = LocalDate.parse(expenses.date),
        createdAt = createdAt.toInstant(),
        managerName = manager.fullName,
        amount = amount.setScale(AMOUNT_DECIMALS),
        reimbursed = allocations.filter { it.isActive }.map { it.amount }.total(),
        rate = expenses.rate
    )

    companion object {
        const val COLUMNS =
            "id,expense_id,amount,created_at,manager:profiles(full_name)," +
                "expenses(title,expense_date,eur_rate)," +
                "reimbursement_allocations(allocated_amount,is_active)"
    }
}

@Serializable
internal data class AllocationRow(
    @SerialName("allocated_amount") @Serializable(with = AmountSerializer::class) val amount: BigDecimal,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("personal_advances") val advance: AllocatedAdvanceRow? = null
)

@Serializable
internal data class AllocatedAdvanceRow(
    val id: String,
    @SerialName("expense_id") val expenseId: String,
    val expenses: TitleRow
)

@Serializable
internal data class ReimbursementRow(
    val id: String,
    @Serializable(with = AmountSerializer::class) val amount: BigDecimal,
    @SerialName("payment_source") val source: String,
    @SerialName("payment_date") val date: String,
    @SerialName("payment_method") val paymentMethod: String? = null,
    val note: String? = null,
    @SerialName("void_reason") val voidReason: String? = null,
    val version: Int,
    @SerialName("created_at") val createdAt: String,
    val author: NameRow,
    @SerialName("reimbursement_allocations") val allocations: List<AllocationRow>,
    @SerialName("client_op_id") val operationId: String? = null,
    // Absent from the rows an earlier version of the app kept, until the next reading.
    @SerialName("created_by") val authorId: String = "",
    @SerialName("eur_rate") @Serializable(with = AmountSerializer::class) val rate: BigDecimal? = null
) {
    fun toDomain() = Reimbursement(
        id = id,
        content =
        ReimbursementContent(
            amount = amount.setScale(AMOUNT_DECIMALS),
            source = FundingSource.entries.first { it.code == source },
            date = LocalDate.parse(date),
            paymentMethod = PaymentMethod.entries.firstOrNull { it.code == paymentMethod },
            note = note
        ),
        version = version,
        authorId = authorId,
        authorName = author.fullName,
        createdAt = createdAt.toInstant(),
        voidReason = voidReason,
        parts =
        allocations.mapNotNull { row ->
            row.advance?.let {
                ReimbursementPart(
                    it.id,
                    it.expenseId,
                    it.expenses.title,
                    row.amount.setScale(AMOUNT_DECIMALS)
                )
            }
        },
        operationId = operationId,
        rate = rate
    )

    companion object {
        const val COLUMNS =
            "id,amount,payment_source,payment_date,payment_method,note,void_reason,version," +
                "created_by,created_at,client_op_id,eur_rate,author:profiles(full_name)," +
                "reimbursement_allocations(allocated_amount,personal_advances(id,expense_id,expenses(title)))"
    }
}
