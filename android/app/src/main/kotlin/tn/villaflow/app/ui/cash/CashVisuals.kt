package tn.villaflow.app.ui.cash

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import java.math.BigDecimal
import tn.villaflow.app.R
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.theme.Tones

@Composable
fun CashMovement.title(): String = title(LocalResources.current)

fun CashMovement.title(resources: Resources): String = when (origin?.type) {
    OperationType.EXPENSE ->
        resources.getString(
            if (isReversal) R.string.movement_expense_reversal else R.string.movement_expense,
            originTitle.orEmpty()
        )
    OperationType.REIMBURSEMENT ->
        resources.getString(
            if (isReversal) R.string.movement_reimbursement_reversal else R.string.movement_reimbursement
        )
    else ->
        resources.getString(
            when (content.type) {
                MovementType.OPENING_BALANCE -> R.string.movement_opening
                MovementType.TOP_UP -> R.string.movement_top_up
                MovementType.OTHER_INCOME -> R.string.cash_other_income
                else -> R.string.cash_adjustment
            }
        )
}

@get:DrawableRes
val CashMovement.icon: Int
    get() =
        when {
            isReversal -> R.drawable.ic_undo
            origin?.type == OperationType.EXPENSE -> R.drawable.ic_receipt
            origin != null -> R.drawable.ic_swap
            content.type == MovementType.ADJUSTMENT -> R.drawable.ic_edit
            else -> R.drawable.ic_add
        }

val CashMovement.tone: Tones
    get() =
        when {
            isReversal -> Tones.TEAL
            origin?.type == OperationType.EXPENSE -> Tones.BLUE
            origin != null -> Tones.ORANGE
            content.type == MovementType.ADJUSTMENT -> Tones.AMBER
            else -> Tones.GREEN
        }

/** With its sign: the colour is never the only clue. */
@Composable
fun signedAmount(direction: Direction, amount: BigDecimal): String = stringResource(
    if (direction == Direction.IN) R.string.cash_amount_in else R.string.cash_amount_out,
    formatAmount(amount)
)
