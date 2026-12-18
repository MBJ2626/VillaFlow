package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import tn.villaflow.app.R
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen

private const val MOVEMENTS_SHOWN = 5

/** Quantity, threshold, target, place, then the last movements (spec Stocks section 10 C). */
@Composable
fun StockItemDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    model: StockItemDetailViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var archiving by rememberSaveable { mutableStateOf(false) }
    val detail = state.detail
    LaunchedEffect(submit.done) { if (submit.done) onBack() }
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
                Movements(detail.movements.take(MOVEMENTS_SHOWN), content.unit)
                ErrorMessage(submit.error)
                if (!detail.item.isArchived) {
                    OutlinedButton(onClick = { archiving = true }, modifier = Modifier.fillMaxWidth()) {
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

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.FRANCE)

@Composable
private fun Movements(movements: List<StockMovement>, unit: StockUnit) {
    SectionCard {
        SectionTitle(stringResource(R.string.stock_last_movements))
        if (movements.isEmpty()) Explanation(stringResource(R.string.stock_no_movement))
        movements.forEachIndexed { index, movement ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(movement.reason.label), style = MaterialTheme.typography.bodyLarge)
                    Explanation(
                        stringResource(
                            R.string.stock_movement_by,
                            movement.date.format(dateFormat),
                            movement.author
                        )
                    )
                }
                val sign = if (movement.direction == Direction.IN) "+" else "−"
                Text(
                    sign + quantityText(movement.quantity, unit),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
