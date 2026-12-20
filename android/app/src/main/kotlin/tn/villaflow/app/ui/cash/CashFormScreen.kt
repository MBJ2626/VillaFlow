package tn.villaflow.app.ui.cash

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.operations.AmountField
import tn.villaflow.app.ui.operations.DateField
import tn.villaflow.app.ui.operations.Notice
import tn.villaflow.app.ui.operations.OperationFormScreen
import tn.villaflow.app.ui.operations.ReceiptPicker
import tn.villaflow.app.ui.theme.Tones

private val types =
    listOf(
        MovementType.TOP_UP to R.string.cash_top_up,
        MovementType.OTHER_INCOME to R.string.cash_other_income,
        MovementType.ADJUSTMENT to R.string.cash_adjustment
    )

private val directions =
    listOf(
        Direction.IN to R.string.movement_direction_in,
        Direction.OUT to R.string.movement_direction_out
    )

@Composable
fun CashFormScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    model: CashFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    OperationFormScreen(
        title = stringResource(if (state.isNew) R.string.movement_detail else R.string.movement_edit),
        submitLabel = stringResource(R.string.save),
        ready = state.isNew || state.original != null,
        touched = state.touched,
        loadError = state.loadError,
        submit = submit,
        onLoad = model::load,
        onSubmit = model::submit,
        onDiscard = model::discard,
        onClose = onClose,
        onSaved = onSaved,
        sent = state.sent,
        explained = submit.error == AppError.INSUFFICIENT_CASH && state.lacksCash
    ) { Fields(state, model) }
}

@Composable
private fun Fields(state: CashFormState, model: CashFormViewModel) {
    val form = state.form
    val original = state.original
    if (original == null) {
        Choice(R.string.movement_type, types, form.type) { model.edit { copy(type = it) } }
        if (form.type == MovementType.ADJUSTMENT) {
            Choice(R.string.movement_direction, directions, form.adjustment) {
                model.edit { copy(adjustment = it) }
            }
        }
        AmountField(
            form.amount,
            state.fieldErrors[OperationField.AMOUNT],
            takeFocus = !state.touched
        ) { model.edit { copy(amount = it) } }
        state.balance?.let { BeforeAndAfter(it, state.balanceAfter) }
        if (state.lacksCash) {
            Notice(stringResource(R.string.movement_negative, formatAmount(state.balance!!)))
        }
    } else {
        Explanation(
            stringResource(R.string.movement_amount_fixed, formatAmount(original.content.amount))
        )
    }
    DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
    FormField(
        value = form.note,
        onValueChange = { model.edit { copy(note = it) } },
        label = stringResource(if (form.needsReason) R.string.note_reason_label else R.string.note_optional),
        capitalization = KeyboardCapitalization.Sentences,
        error = state.fieldErrors[OperationField.NOTE],
        singleLine = false
    )
    ReceiptPicker(form.receipts, model.drafts, prominent = false)
}

/** Goes to the next line with large text instead of cutting words. */
@Composable
private fun <T> Choice(
    @StringRes label: Int,
    choices: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (choice, name) ->
                VillaFilterChip(
                    selected = choice == selected,
                    onClick = { onSelect(choice) },
                    label = { Text(stringResource(name)) }
                )
            }
        }
    }
}

@Composable
private fun BeforeAndAfter(before: BigDecimal, after: BigDecimal?) {
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BalanceColumn(R.string.movement_before, before, Modifier.weight(1f), Alignment.Start)
            Icon(
                painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val color =
                when {
                    after == null -> MaterialTheme.colorScheme.onSurfaceVariant
                    after.signum() < 0 -> MaterialTheme.colorScheme.error
                    after > before -> Tones.GREEN.current.content
                    else -> MaterialTheme.colorScheme.onSurface
                }
            BalanceColumn(R.string.movement_after, after ?: before, Modifier.weight(1f), Alignment.End, color)
        }
    }
}

@Composable
private fun BalanceColumn(
    @StringRes label: Int,
    amount: BigDecimal,
    modifier: Modifier,
    alignment: Alignment.Horizontal,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = alignment) {
        Explanation(stringResource(label))
        Text(
            stringResource(R.string.amount_with_currency, formatAmount(amount)),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
