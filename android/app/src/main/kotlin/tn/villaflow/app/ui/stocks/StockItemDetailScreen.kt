package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaOutlinedButton

private const val MOVEMENTS_SHOWN = 5

/** Quantity, threshold, target, place, then the last movements (spec Stocks section 10 C). */
@Composable
fun StockItemDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMove: (StockMovementKind) -> Unit,
    onAllMovements: () -> Unit,
    model: StockItemDetailViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var archiving by rememberSaveable { mutableStateOf(false) }
    val detail = state.detail
    val added by model.added.collectAsStateWithLifecycle()
    // Archiving closes the product; adding it to the list leaves it open.
    LaunchedEffect(submit.done) { if (submit.done && !added) onBack() }
    TitledScreen(
        detail?.item?.name ?: stringResource(R.string.stocks_title),
        onBack,
        action = {
            if (detail != null && !detail.item.isArchived) {
                IconButton(onClick = onEdit) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.stock_edit))
                }
            }
        }
    ) {
        when {
            !state.loaded -> LoadingRow()
            detail == null -> EmptyState(R.drawable.ic_inventory, stringResource(R.string.stock_not_found))
            else -> {
                val content = detail.item.content
                SectionCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            quantityText(detail.quantity, content.unit),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        LevelBadge(detail.level)
                    }
                    if (detail.item.isArchived) Explanation(stringResource(R.string.stock_archived_note))
                }
                if (!detail.item.isArchived) {
                    MoveButtons(onMove)
                    VillaOutlinedButton(
                        onClick = model::addToList,
                        enabled = !detail.onList,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(
                            painterResource(if (detail.onList) R.drawable.ic_check else R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(
                                if (detail.onList) R.string.shopping_on_list else R.string.shopping_add_item
                            )
                        )
                    }
                }
                SectionCard {
                    Fact(stringResource(R.string.stock_category), detail.category?.name.orEmpty())
                    Fact(stringResource(R.string.stock_unit), stringResource(content.unit.label))
                    Fact(stringResource(R.string.stock_minimum), quantityText(content.minimum, content.unit))
                    Fact(
                        stringResource(R.string.stock_target),
                        content.target?.let { quantityText(it, content.unit) }
                            ?: stringResource(R.string.stock_none)
                    )
                    content.location?.let { Fact(stringResource(R.string.stock_location), it) }
                    content.brand?.let { Fact(stringResource(R.string.stock_brand), it) }
                    content.notes?.let { Fact(stringResource(R.string.stock_notes), it) }
                }
                Movements(detail, onAllMovements)
                ErrorMessage(submit.error)
                if (!detail.item.isArchived) {
                    VillaOutlinedButton(onClick = { archiving = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.stock_archive))
                    }
                    Explanation(stringResource(R.string.stock_archive_help))
                }
            }
        }
    }
    if (archiving) {
        ConfirmDialog(
            title = stringResource(R.string.stock_archive_title),
            text = stringResource(R.string.stock_archive_text),
            confirm = stringResource(R.string.stock_archive),
            onConfirm = model::archive,
            onDismiss = { archiving = false }
        )
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Explanation(label)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Movements(detail: StockItemDetail, onAll: () -> Unit) {
    SectionCard {
        SectionTitle(stringResource(R.string.stock_last_movements))
        if (detail.movements.isEmpty()) Explanation(stringResource(R.string.stock_no_movement))
        detail.movements.take(MOVEMENTS_SHOWN).forEachIndexed { index, movement ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StockMovementRow(movement, detail.item.content.unit, movement.id in detail.reversed)
        }
        if (detail.movements.isNotEmpty()) {
            TextButton(onClick = onAll) { Text(stringResource(R.string.stock_all_movements)) }
        }
    }
}

/** The three ways the quantity moves. Shown only for a product still followed. */
@Composable
private fun MoveButtons(onMove: (StockMovementKind) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(StockMovementKind.IN, R.string.stock_move_in, R.drawable.ic_add),
            Triple(StockMovementKind.OUT, R.string.stock_move_out, R.drawable.ic_remove),
            Triple(StockMovementKind.ADJUSTMENT, R.string.stock_move_adjust, R.drawable.ic_edit)
        ).forEach { (kind, label, icon) ->
            FilledTonalButton(
                onClick = { onMove(kind) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            ) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(label), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
