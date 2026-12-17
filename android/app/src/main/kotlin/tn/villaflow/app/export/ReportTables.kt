package tn.villaflow.app.export

import android.content.res.Resources
import java.math.BigDecimal
import tn.villaflow.app.R
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.Cell
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.LocalState
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.ReportSource
import tn.villaflow.app.domain.csv
import tn.villaflow.app.ui.MoneyText
import tn.villaflow.app.ui.cash.title
import tn.villaflow.app.ui.expenses.label
import tn.villaflow.app.ui.expenses.visual

/**
 * The two CSV files, oldest first. Expenses, reimbursements and cancelled amounts each have their column,
 * so that the sum of a column always means something.
 */
class ReportTables(private val resources: Resources, private val source: ReportSource) {
    private val report = source.report
    private val money = MoneyText(resources, source.currency, source.data.rate)
    private val categories = source.data.categories.associate { it.id to it.name }

    /** Cash movements entered by hand are in [cash]. */
    fun operations(): String {
        val header =
            listOf(
                R.string.export_date,
                R.string.export_type,
                R.string.title_label,
                R.string.category_label,
                R.string.supplier_label,
                R.string.export_source,
                R.string.payment_label,
                R.string.export_expense_amount,
                R.string.export_reimbursement_amount,
                R.string.export_voided_amount,
                R.string.entered_by,
                R.string.export_state,
                R.string.export_void_reason,
                R.string.description_label,
                R.string.detail_receipts
            )
        return csv(titles(header), report.operations.reversed().mapNotNull { row(it) })
    }

    fun cash(): String {
        val header =
            listOf(
                R.string.export_date,
                R.string.export_movement,
                R.string.note_label,
                R.string.export_cash_in,
                R.string.export_cash_out,
                R.string.export_voided_amount,
                R.string.export_balance,
                R.string.entered_by,
                R.string.export_state,
                R.string.export_void_reason
            )
        val rows =
            report.cash.lines.reversed().map { (movement, balance) ->
                val content = movement.content
                fun amountIf(shown: Boolean) = cell(movement.money.takeIf { shown })
                listOf(
                    Cell.Day(content.date),
                    Cell.Words(movement.title(resources)),
                    Cell.Words(content.note),
                    amountIf(!movement.isVoided && content.direction == Direction.IN),
                    amountIf(!movement.isVoided && content.direction == Direction.OUT),
                    amountIf(movement.isVoided),
                    cell(balance),
                    Cell.Words(movement.authorName),
                    state(movement.isVoided, movement.local),
                    Cell.Words(movement.voidReason)
                ) + original(content.amount, movement.rate)
            }
        return csv(titles(header), rows)
    }

    private fun row(operation: ListedOperation): List<Cell>? {
        val isVoided = operation.voidReason != null
        val isExpense = operation is ListedOperation.OfExpense
        val (type, details, after) =
            when (operation) {
                is ListedOperation.OfMovement -> return null
                is ListedOperation.OfExpense -> {
                    val content = operation.expense.content
                    Triple(
                        R.string.detail_title,
                        listOf(
                            content.title,
                            categories[content.categoryId],
                            content.supplier,
                            resources.getString(content.source.visual.label),
                            content.paymentMethod?.let { resources.getString(it.label) }
                        ),
                        content.description
                    )
                }
                is ListedOperation.OfReimbursement -> {
                    val content = operation.reimbursement.content
                    Triple(
                        R.string.reimbursement_title,
                        listOf(
                            operation.reimbursement.parts.joinToString { it.title },
                            null,
                            null,
                            resources.getString(content.source.visual.label),
                            content.paymentMethod?.let { resources.getString(it.label) }
                        ),
                        content.note
                    )
                }
            }
        fun amountIf(shown: Boolean) = cell(operation.money.takeIf { shown })
        return listOf(Cell.Day(operation.date), Cell.Words(resources.getString(type))) +
            details.map(Cell::Words) +
            listOf(
                amountIf(!isVoided && isExpense),
                amountIf(!isVoided && !isExpense),
                amountIf(isVoided),
                Cell.Words(operation.authorName),
                state(isVoided, operation.local),
                Cell.Words(operation.voidReason),
                Cell.Words(after),
                Cell.Words(source.receiptNames(operation.id))
            ) +
            original(operation.amount, operation.rate)
    }

    /** The titles of amounts name the currency. In euros, the last two columns let anyone check. */
    private fun titles(header: List<Int>): List<String> =
        header.map { resources.getString(it, money.symbol) } +
            if (money.isEuro) {
                listOf(resources.getString(R.string.export_dinars), resources.getString(R.string.export_rate))
            } else {
                emptyList()
            }

    private fun original(dinars: BigDecimal, rate: BigDecimal?): List<Cell> =
        if (money.isEuro) listOf(Cell.Amount(dinars), Cell.Amount(rate)) else emptyList()

    private fun cell(amount: Money?) = Cell.Amount(amount?.let(money::value))

    private fun state(isVoided: Boolean, local: LocalState?) = Cell.Words(
        resources.getString(
            when {
                isVoided -> R.string.export_state_voided
                local == LocalState.WAITING -> R.string.waiting
                else -> R.string.export_state_saved
            }
        )
    )
}

internal fun ReportSource.receiptNames(operationId: String): String =
    data.receipts[operationId].orEmpty().joinToString { it.fileName }

internal val CashMovement.signedSymbol get() = if (content.direction == Direction.IN) "+" else "−"
