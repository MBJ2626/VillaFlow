package tn.villaflow.app.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.QueuedOperation
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.SyncStatus
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.parsePositiveAmount
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.stocks.quantityText
import tn.villaflow.app.ui.villaToday

/** What was not sent, why, and what can be done about it. */
@Composable
fun SyncScreen(onBack: () -> Unit, onEdit: (NewOperation) -> Unit, model: SyncViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    TitledScreen(stringResource(R.string.sync_title), onBack) {
        SectionCard {
            SectionTitle(state.sync.label())
            Explanation(
                stringResource(
                    when (state.sync.status) {
                        SyncStatus.REFUSED -> R.string.sync_refused_text
                        SyncStatus.OFFLINE -> R.string.sync_offline_text
                        SyncStatus.STALE -> R.string.sync_stale_text
                        SyncStatus.WAITING -> R.string.sync_waiting_text
                        SyncStatus.UPDATING -> R.string.sync_updating_text
                        SyncStatus.UP_TO_DATE -> R.string.sync_up_to_date_text
                    }
                )
            )
            state.sync.readAt?.let { Explanation(stringResource(R.string.sync_read_at, it.label())) }
            if (state.sync.online) {
                TextButton(onClick = model::refresh) { Text(stringResource(R.string.sync_now)) }
            }
        }
        if (state.refused.isNotEmpty()) {
            SectionCard {
                SectionTitle(stringResource(R.string.refused_title))
                ErrorMessage(submit.error)
                state.refused.forEachIndexed { index, queued ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Refused(
                        queued,
                        enabled = !submit.busy,
                        onSwitch = {
                            model.switchToManager(queued)
                        }.takeIf { state.canSwitchToManager(queued) },
                        onEdit = { onEdit(queued.operation) },
                        onRetry = { model.retry(queued) },
                        onDelete = { deletingId = queued.id }
                    )
                }
            }
        }
        if (state.waiting.isNotEmpty()) {
            SectionCard {
                SectionTitle(stringResource(R.string.outbox_waiting_title))
                state.waiting.forEach { Entered(it) }
            }
        }
    }
    state.refused.firstOrNull { it.id == deletingId }?.let { queued ->
        ConfirmDialog(
            title = stringResource(R.string.refused_delete_title),
            text = stringResource(R.string.refused_delete_text),
            confirm = stringResource(R.string.refused_delete),
            onConfirm = { model.delete(queued) },
            onDismiss = { deletingId = null }
        )
    }
}

@Composable
private fun Refused(
    queued: QueuedOperation,
    enabled: Boolean,
    onSwitch: (() -> Unit)?,
    onEdit: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Entered(queued)
        ErrorMessage(queued.error ?: AppError.UNKNOWN)
        if (onSwitch != null) {
            VillaButton(
                onClick = onSwitch,
                enabled = enabled,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.cash_short_switch), fontWeight = FontWeight.SemiBold) }
        }
        FlowRow {
            TextButton(onEdit, enabled = enabled) { Text(stringResource(R.string.refused_edit)) }
            TextButton(onRetry, enabled = enabled) { Text(stringResource(R.string.retry)) }
            TextButton(onDelete, enabled = enabled) { Text(stringResource(R.string.refused_delete)) }
        }
    }
}

/** An operation as it was typed. */
@Composable
private fun Entered(queued: QueuedOperation) {
    val (title, amount, date) = queued.operation.summary()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (date.isNotEmpty()) Explanation(LocalDate.parse(date).relativeTo(villaToday()))
        }
        Text(
            amount,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Title, figure and date. */
@Composable
private fun NewOperation.summary(): Triple<String, String, String> {
    val (title, figure, date) = typed()
    if (this is NewOperation.OfStockMovement ||
        this is NewOperation.OfStockCount ||
        this is NewOperation.OfStockReception ||
        this is NewOperation.OfShoppingItem
    ) {
        return Triple(title, figure, date)
    }
    val money = stringResource(
        R.string.amount_with_currency,
        parsePositiveAmount(figure)?.let { formatAmount(it) } ?: figure
    )
    return Triple(title, money, date)
}

@Composable
private fun NewOperation.typed(): Triple<String, String, String> = when (this) {
    is NewOperation.OfStockMovement ->
        Triple(
            form.itemName,
            form.parsedQuantity()?.let { stockFigure(form, it) } ?: form.quantity,
            form.date
        )
    is NewOperation.OfStockCount ->
        Triple(
            stringResource(R.string.stock_count_title),
            pluralStringResource(R.plurals.products, form.lines.size, form.lines.size),
            form.date
        )
    is NewOperation.OfStockReception ->
        Triple(
            stringResource(R.string.reception_for, form.expenseTitle),
            pluralStringResource(R.plurals.products, form.lines.size, form.lines.size),
            form.date
        )
    is NewOperation.OfShoppingItem ->
        Triple(
            stringResource(R.string.shopping_title),
            form.label,
            ""
        )
    is NewOperation.OfExpense -> Triple(form.title, form.amount, form.date)
    is NewOperation.OfMovement ->
        Triple(
            stringResource(
                when (form.type) {
                    MovementType.TOP_UP -> R.string.movement_top_up
                    MovementType.OTHER_INCOME -> R.string.cash_other_income
                    else -> R.string.cash_adjustment
                }
            ),
            form.amount,
            form.date
        )
    is NewOperation.OfReimbursement ->
        Triple(stringResource(R.string.reimbursement_title), form.amount, form.date)
}

@Composable
private fun stockFigure(
    form: tn.villaflow.app.domain.StockMovementForm,
    quantity: java.math.BigDecimal
): String {
    val text = quantityText(quantity, form.unit)
    return when (form.kind) {
        StockMovementKind.IN -> "+$text"
        StockMovementKind.OUT -> "−$text"
        StockMovementKind.ADJUSTMENT -> stringResource(R.string.stock_counted_short, text)
    }
}
