package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen

/** The chronology of one product (spec Stocks section 10 D). A tap on a movement offers to undo it. */
@Composable
fun StockMovementsScreen(
    onBack: () -> Unit,
    onReversed: () -> Unit,
    model: StockMovementsViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var undoing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(submit.done) {
        if (submit.done) {
            undoing = null
            model.forget()
            onReversed()
        }
    }
    val item = state.item
    TitledScreen(item?.name ?: stringResource(R.string.stock_movements_title), onBack) {
        if (state.movements.isEmpty()) {
            EmptyState(R.drawable.ic_inventory, stringResource(R.string.stock_no_movement))
            return@TitledScreen
        }
        Explanation(stringResource(R.string.stock_movements_help))
        val unit = item?.content?.unit ?: return@TitledScreen
        SectionCard(padding = PaddingValues(vertical = 4.dp), spacing = 0.dp) {
            state.movements.forEachIndexed { index, movement ->
                if (index > 0) {
                    HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
                StockMovementRow(
                    movement,
                    unit,
                    state.isReversed(movement),
                    onClick = { undoing = movement.id }.takeIf { state.canReverse(movement) },
                    padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
    state.movements.firstOrNull { it.id == undoing }?.let { movement ->
        ReverseDialog(movement, submit.busy, submit.error, onConfirm = { model.reverse(movement, it) }) {
            undoing = null
            model.forget()
        }
    }
}

@Composable
private fun ReverseDialog(
    movement: StockMovement,
    busy: Boolean,
    error: tn.villaflow.app.domain.AppError?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by rememberSaveable(movement.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stock_reverse_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.stock_reverse_text))
                FormField(
                    reason,
                    { reason = it },
                    stringResource(R.string.stock_reverse_reason),
                    capitalization = KeyboardCapitalization.Sentences
                )
                ErrorMessage(error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(reason)
            }, enabled = !busy) { Text(stringResource(R.string.stock_reverse)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.stock_reverse_keep)) }
        }
    )
}
