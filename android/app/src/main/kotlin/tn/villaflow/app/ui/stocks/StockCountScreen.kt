package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import tn.villaflow.app.R
import tn.villaflow.app.domain.CountEntry
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.theme.Tones

/** Counts typed one after the other, then a recap to confirm (roadmap P1.3). */
@Composable
fun StockCountScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    model: StockCountViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onSaved(state.sent) }
    TitledScreen(
        stringResource(
            if (state.reviewing) R.string.stock_count_review_title else R.string.stock_count_title
        ),
        if (state.reviewing) model::correct else onClose,
        backIcon = if (state.reviewing) R.drawable.ic_arrow_back else R.drawable.ic_close,
        backLabel = if (state.reviewing) R.string.stock_count_correct else R.string.cancel
    ) {
        val items = state.items
        when {
            items == null -> LoadingRow()
            items.isEmpty() -> Explanation(stringResource(R.string.stock_count_empty))
            state.reviewing -> {
                Explanation(stringResource(R.string.stock_count_review_help))
                SectionCard(spacing = 8.dp) {
                    state.changes.forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ReviewRow(entry)
                    }
                }
                ErrorMessage(submit.error)
                PrimaryButton(stringResource(R.string.stock_count_save), model::save, busy = submit.busy)
                VillaOutlinedButton(onClick = model::correct, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.stock_count_correct))
                }
            }
            else -> {
                Explanation(stringResource(R.string.stock_count_help))
                if (state.usedCategories.size > 1) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VillaFilterChip(
                            selected = state.categoryId == null,
                            onClick = { model.category(null) },
                            label = { Text(stringResource(R.string.stocks_all_categories)) }
                        )
                        state.usedCategories.forEach { category ->
                            VillaFilterChip(
                                selected = state.categoryId == category.id,
                                onClick = { model.category(category.id) },
                                label = { Text(category.name) }
                            )
                        }
                    }
                }
                SectionCard(spacing = 8.dp) {
                    state.shown.forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        CountRow(entry) { model.type(entry.tracked.item.id, it) }
                    }
                }
                when {
                    state.hasInvalid -> Explanation(stringResource(R.string.stock_count_invalid))
                    state.changes.isEmpty() -> Explanation(stringResource(R.string.stock_count_nothing_typed))
                }
                val count = state.changes.size
                PrimaryButton(
                    if (count == 0) {
                        stringResource(R.string.stock_count_review_none)
                    } else {
                        pluralStringResource(R.plurals.stock_count_review, count, count)
                    },
                    model::review,
                    enabled = state.changes.isNotEmpty() && !state.hasInvalid
                )
            }
        }
    }
}

@Composable
private fun CountRow(entry: CountEntry, onType: (String) -> Unit) {
    val item = entry.tracked.item
    val unit = item.content.unit
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.stock_count_expected, quantityText(entry.tracked.quantity, unit)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Gap(entry)
        }
        FormField(
            entry.typed,
            onType,
            stringResource(R.string.stock_count_counted),
            modifier = Modifier.width(120.dp),
            keyboardType = if (unit.allowsDecimals) KeyboardType.Decimal else KeyboardType.Number,
            suffix = unit.symbolOrNull(),
            error = if (entry.isInvalid) tn.villaflow.app.domain.AppError.QUANTITY_INVALID else null
        )
    }
}

/** The gap once a valid count is typed: nothing before, "Identique" when they agree. */
@Composable
private fun Gap(entry: CountEntry) {
    if (entry.counted == null) return
    val gap = entry.difference
    val tone = when {
        gap == null -> Tones.GREEN
        gap.signum() > 0 -> Tones.BLUE
        else -> Tones.AMBER
    }.current
    Text(
        if (gap == null) {
            stringResource(R.string.stock_count_same)
        } else {
            stringResource(R.string.stock_count_gap, signed(gap, entry.tracked.item.content.unit))
        },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = tone.content
    )
}

@Composable
private fun ReviewRow(entry: CountEntry) {
    val unit = entry.tracked.item.content.unit
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.tracked.item.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(
                    R.string.stock_count_line,
                    entry.tracked.quantity.quantityNumber(),
                    quantityText(entry.counted ?: return@Column, unit)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Gap(entry)
    }
}

@Composable
private fun signed(gap: BigDecimal, unit: StockUnit): String =
    (if (gap.signum() > 0) "+" else "−") + quantityText(gap.abs(), unit)
