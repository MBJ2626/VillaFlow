package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.StockMovementField
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.reasons
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.operations.DateField
import tn.villaflow.app.ui.operations.Notice

/** Spec Stocks section 6: an entry, an exit or a count. No amount: money stays in the expenses. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockMovementFormScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    onPurchase: (itemId: String) -> Unit,
    model: StockMovementFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onSaved(state.sent) }
    val form = state.form
    TitledScreen(
        stringResource(
            when (form?.kind) {
                StockMovementKind.OUT -> R.string.stock_move_out_title
                StockMovementKind.ADJUSTMENT -> R.string.stock_move_adjust_title
                else -> R.string.stock_move_in_title
            }
        ),
        onClose,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.cancel
    ) {
        if (form == null) {
            if (state.loadError != null) ErrorMessage(state.loadError) else LoadingRow()
            return@TitledScreen
        }
        val errors = state.fieldErrors
        SectionCard(spacing = 4.dp) {
            Text(form.itemName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Explanation(stringResource(R.string.stock_in_stock_now, quantityText(state.current, form.unit)))
        }
        Text(
            stringResource(R.string.stock_move_reason),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            form.kind.reasons.forEach { reason ->
                VillaFilterChip(
                    selected = form.reason == reason,
                    onClick = { model.edit { copy(reason = reason) } },
                    label = { Text(stringResource(reason.label)) }
                )
            }
        }
        if (form.kind == StockMovementKind.IN) {
            Notice(stringResource(R.string.purchase_hint), stringResource(R.string.purchase_hint_action)) {
                onPurchase(form.itemId)
            }
        }
        val adjusting = form.kind == StockMovementKind.ADJUSTMENT
        FormField(
            form.quantity,
            { model.edit { copy(quantity = it) } },
            stringResource(
                when (form.kind) {
                    StockMovementKind.IN -> R.string.stock_move_quantity_in
                    StockMovementKind.OUT -> R.string.stock_move_quantity_out
                    StockMovementKind.ADJUSTMENT -> R.string.stock_move_quantity_counted
                }
            ),
            keyboardType = if (form.unit.allowsDecimals) KeyboardType.Decimal else KeyboardType.Number,
            suffix = form.unit.symbolOrNull(),
            help =
            form.preview(state.current)?.let { (direction, quantity, after) ->
                val afterText = stringResource(R.string.stock_move_after, quantityText(after, form.unit))
                if (adjusting) {
                    val sign = if (direction == Direction.IN) "+" else "−"
                    stringResource(
                        R.string.stock_move_gap,
                        sign + quantityText(quantity, form.unit),
                        afterText
                    )
                } else {
                    afterText
                }
            } ?: stringResource(R.string.stock_move_counted_help).takeIf { adjusting },
            error = errors[StockMovementField.QUANTITY]
        )
        DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
        ErrorMessage(errors[StockMovementField.DATE])
        FormField(
            form.comment,
            { model.edit { copy(comment = it) } },
            stringResource(
                if (adjusting) R.string.stock_move_comment_required else R.string.stock_notes_optional
            ),
            capitalization = KeyboardCapitalization.Sentences,
            error = errors[StockMovementField.COMMENT],
            singleLine = false
        )
        ErrorMessage(submit.error)
        PrimaryButton(stringResource(R.string.save), model::save, busy = submit.busy)
    }
}
