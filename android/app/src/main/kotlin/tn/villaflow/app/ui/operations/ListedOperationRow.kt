package tn.villaflow.app.ui.operations

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.cash.icon
import tn.villaflow.app.ui.cash.signedAmount
import tn.villaflow.app.ui.cash.title
import tn.villaflow.app.ui.cash.tone
import tn.villaflow.app.ui.expenses.SourceBadge
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.operations.OperationRow
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.sync.WaitingBadge
import tn.villaflow.app.ui.theme.Tones

/** A row for the lists that mix every kind of operation. */
@Composable
fun ListedOperationRow(
    operation: ListedOperation,
    categories: List<Category>,
    today: LocalDate,
    onClick: () -> Unit
) {
    when (operation) {
        is ListedOperation.OfExpense -> {
            val expense = operation.expense
            val visual = expense.category(categories).visual
            OperationRow(
                icon = visual.icon,
                tone = visual.tone,
                title = expense.content.title,
                details = listOf(meta(expense.content.date, expense.authorName, today)),
                amount = formatAmount(expense.content.amount),
                onClick = onClick,
                voided = expense.voiding != null
            ) {
                if (expense.local == null) {
                    SourceBadge(expense.content.source)
                } else {
                    WaitingBadge(expense.local)
                }
            }
        }
        is ListedOperation.OfMovement -> {
            val movement = operation.movement
            OperationRow(
                icon = movement.icon,
                tone = movement.tone,
                title = movement.title(),
                details = listOf(meta(movement.content.date, movement.authorName, today)),
                amount = signedAmount(movement.content.direction, movement.content.amount),
                onClick = onClick,
                voided = movement.isVoided
            ) { WaitingBadge(movement.local) }
        }
        is ListedOperation.OfReimbursement -> {
            val reimbursement = operation.reimbursement
            OperationRow(
                icon = R.drawable.ic_swap,
                tone = Tones.ORANGE,
                title = stringResource(R.string.reimbursement_title),
                details = listOf(meta(reimbursement.content.date, reimbursement.authorName, today)),
                amount = formatAmount(reimbursement.content.amount),
                onClick = onClick,
                voided = reimbursement.voidReason != null
            ) { WaitingBadge(reimbursement.local) }
        }
    }
}

@Composable
private fun meta(date: LocalDate, author: String, today: LocalDate) =
    stringResource(R.string.cash_line_meta, date.relativeTo(today), author)

private fun Expense.category(categories: List<Category>) =
    categories.firstOrNull { it.id == content.categoryId }
