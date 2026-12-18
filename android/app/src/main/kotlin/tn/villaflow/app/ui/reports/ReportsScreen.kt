package tn.villaflow.app.ui.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import tn.villaflow.app.R
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.Period
import tn.villaflow.app.domain.Report
import tn.villaflow.app.domain.StockReport
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.RateNote
import tn.villaflow.app.ui.cash.MovementRow
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.CategoryTile
import tn.villaflow.app.ui.expenses.SourceBadge
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.monthName
import tn.villaflow.app.ui.operations.ListedOperationRow
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.stocks.quantityText

@Composable
fun ReportsScreen(
    onBack: () -> Unit,
    onOpen: (ListedOperation) -> Unit,
    onOpenMovement: (CashMovement) -> Unit,
    model: ReportsViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.report_share)
    var showOperations by rememberSaveable { mutableStateOf(false) }
    var showMovements by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        model.onShown()
        onPauseOrDispose {}
    }
    LaunchedEffect(state.export) {
        state.export?.let {
            model.onShared()
            context.share(it, shareTitle)
        }
    }
    val report = state.report
    RefreshableScreen(
        stringResource(R.string.reports_title),
        reading,
        model::refresh,
        onBack = onBack,
        bottomBar = { if (report != null) ExportBar(state, report, model::export) }
    ) {
        if (report == null) return@RefreshableScreen
        item(key = "choices") {
            Column(
                Modifier.padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Spans(state, model::show)
                Filters(state, model)
            }
        }
        if (report.isEmpty) {
            item(key = "empty") {
                EmptyState(R.drawable.ic_chart, stringResource(R.string.report_empty))
            }
        }
        item(key = "figures") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Spent(report)
                BySource(report)
                ByCategory(report)
                Cash(report)
                Advances(report)
                state.stock?.let { StockFigures(it, state.filter.isPartial) }
                RateNote(Modifier.padding(horizontal = 4.dp))
            }
        }
        if (report.operations.isNotEmpty()) {
            item(key = "operations") {
                ListToggle(
                    pluralStringResource(
                        R.plurals.report_operations,
                        report.operations.size,
                        report.operations.size
                    ),
                    showOperations
                ) { showOperations = !showOperations }
            }
        }
        if (showOperations) {
            cardRows(report.operations, key = { "operation ${it.id}" }) { operation ->
                ListedOperationRow(operation, state.data?.categories.orEmpty(), state.today) {
                    onOpen(operation)
                }
            }
        }
        if (report.cash.lines.isNotEmpty()) {
            item(key = "movements") {
                ListToggle(
                    pluralStringResource(
                        R.plurals.report_movements,
                        report.cash.lines.size,
                        report.cash.lines.size
                    ),
                    showMovements
                ) { showMovements = !showMovements }
            }
        }
        if (showMovements) {
            cardRows(report.cash.lines, key = { "movement ${it.movement.id}" }) { line ->
                MovementRow(line, state.today) { onOpenMovement(line.movement) }
            }
        }
    }
}

@Composable
private fun Spans(state: ReportsState, onShow: (Span) -> Unit) {
    val spans =
        listOf(
            Span.PREVIOUS_MONTH to stringResource(R.string.report_previous_month),
            Span.THIS_MONTH to
                YearMonth.from(state.today).monthName().replaceFirstChar(Char::uppercase),
            Span.THREE_MONTHS to stringResource(R.string.report_three_months),
            Span.YEAR to stringResource(R.string.report_year)
        )
    if (isLargeText()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            spans.forEach { (span, label) ->
                FilterChip(state.span == span, { onShow(span) }, { Text(label) })
            }
        }
    } else {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            spans.forEachIndexed { index, (span, label) ->
                SegmentedButton(
                    selected = state.span == span,
                    onClick = { onShow(span) },
                    shape = SegmentedButtonDefaults.itemShape(index, spans.size),
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }
    }
}

@Composable
private fun Filters(state: ReportsState, model: ReportsViewModel) {
    val filter = state.filter
    val resources = LocalResources.current
    var choosingDates by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = state.span == Span.CUSTOM,
            onClick = { choosingDates = true },
            label = {
                Text(
                    if (state.span == Span.CUSTOM) {
                        state.period.label(resources)
                    } else {
                        stringResource(R.string.report_dates)
                    }
                )
            },
            leadingIcon = { Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(18.dp)) }
        )
        ChoiceChip(
            stringResource(R.string.category_label),
            state.data?.categories.orEmpty().map { it.id to it.name },
            filter.categoryId
        ) { model.filter { copy(categoryId = it) } }
        ChoiceChip(
            stringResource(R.string.report_source),
            FundingSource.entries.map { it to stringResource(it.visual.label) },
            filter.source
        ) { model.filter { copy(source = it) } }
        ChoiceChip(stringResource(R.string.report_author), state.authors, filter.authorId) {
            model.filter { copy(authorId = it) }
        }
        ChoiceChip(
            stringResource(R.string.report_type),
            OperationType.entries.map { it to stringResource(it.label) },
            filter.type
        ) { model.filter { copy(type = it) } }
        FilterChip(
            selected = filter.includeVoided,
            onClick = { model.filter { copy(includeVoided = !includeVoided) } },
            label = { Text(stringResource(R.string.report_with_voided)) }
        )
    }
    if (choosingDates) {
        PeriodDialog(state.period, model::show) { choosingDates = false }
    }
}

/** Null means all of them. */
@Composable
private fun <T> ChoiceChip(
    name: String,
    choices: List<Pair<T, String>>,
    selected: T?,
    onChoose: (T?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(choices.firstOrNull { it.first == selected }?.second ?: name) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp)) }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val all = listOf<Pair<T?, String>>(null to stringResource(R.string.report_all))
            (all + choices).forEach { (choice, label) ->
                DropdownMenuItem(
                    text = { Text(label, fontWeight = FontWeight.Bold.takeIf { choice == selected }) },
                    onClick = {
                        open = false
                        onChoose(choice)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodDialog(period: Period, onChoose: (Period) -> Unit, onDismiss: () -> Unit) {
    // The picker counts in UTC days.
    fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.date() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
    val picker = rememberDateRangePickerState(period.from.millis(), period.to.millis())
    val from = picker.selectedStartDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    if (from != null) {
                        onChoose(Period(from.date(), (picker.selectedEndDateMillis ?: from).date()))
                    }
                    onDismiss()
                },
                enabled = from != null
            ) { Text(stringResource(R.string.date_choose)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    ) {
        DateRangePicker(
            picker,
            Modifier.weight(1f).padding(top = 16.dp),
            title = null,
            showModeToggle = false
        )
    }
}

@Composable
private fun Spent(report: Report) {
    SectionCard {
        Column(
            Modifier.semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Explanation(stringResource(R.string.report_spent))
            Text(
                LocalMoney.current.full(report.spent),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            val count = pluralStringResource(R.plurals.home_count, report.expenseCount, report.expenseCount)
            Explanation(listOfNotNull(count, report.changeWords()).joinToString(" · "))
        }
        MonthsChart(report.trend)
    }
}

/** Said, never judged: the same colour for more and for less. */
@Composable
private fun Report.changeWords(): String? {
    val change = change ?: return null
    val sign = if (change > 0) {
        "+"
    } else if (change < 0) {
        "−"
    } else {
        ""
    }
    val percent = sign + stringResource(R.string.percent, kotlin.math.abs(change))
    val month = period.previous.month
    return if (month != null) {
        stringResource(R.string.report_change_month, percent, month.monthName())
    } else {
        stringResource(R.string.report_change, percent)
    }
}

@Composable
private fun BySource(report: Report) {
    if (report.sources.isEmpty()) return
    SectionCard(spacing = 10.dp) {
        SectionTitle(stringResource(R.string.report_by_source))
        report.sources.forEachIndexed { index, share ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AmountRow(share.amount, share.percent) { SourceBadge(share.source) }
        }
    }
}

@Composable
private fun ByCategory(report: Report) {
    if (report.categories.isEmpty()) return
    SectionCard(spacing = 10.dp) {
        SectionTitle(stringResource(R.string.report_by_category))
        report.categories.forEachIndexed { index, share ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AmountRow(share.amount, share.percent) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryTile(share.category.visual, size = 32.dp)
                    Text(
                        share.category?.name ?: stringResource(R.string.home_other_categories),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun AmountRow(amount: Money, percent: Int, name: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.weight(1f)) { name() }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                LocalMoney.current.short(amount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Explanation(stringResource(R.string.percent, percent))
        }
    }
}

@Composable
private fun Cash(report: Report) {
    val cash = report.cash
    SectionCard(spacing = 8.dp) {
        SectionTitle(stringResource(R.string.cash_title))
        Figure(stringResource(R.string.report_cash_opening), cash.opening)
        Figure(stringResource(R.string.cash_in), cash.totals.moneyIn)
        Figure(stringResource(R.string.cash_out), cash.totals.moneyOut)
        Figure(stringResource(R.string.report_cash_closing), cash.closing)
        if (report.filter.isPartial) Explanation(stringResource(R.string.report_cash_partial))
    }
}

@Composable
private fun Advances(report: Report) {
    SectionCard(spacing = 8.dp) {
        SectionTitle(stringResource(R.string.advances_title))
        Figure(stringResource(R.string.report_advanced), report.advanced)
        Figure(stringResource(R.string.report_reimbursed), report.reimbursed)
        Figure(stringResource(R.string.report_remaining), report.remaining)
    }
}

/** What the stock did during the period; low and out products are those of today. */
@Composable
private fun StockFigures(stock: StockReport, filtered: Boolean) {
    SectionCard(spacing = 8.dp) {
        SectionTitle(stringResource(R.string.stocks_title))
        Count(stringResource(R.string.report_stock_tracked), stock.tracked.toString())
        Count(stringResource(R.string.report_stock_low), stock.low.toString())
        Count(stringResource(R.string.report_stock_out), stock.out.toString())
        Count(stringResource(R.string.report_stock_entries), stock.entries.toString())
        Count(stringResource(R.string.report_stock_exits), stock.exits.toString())
        Count(
            stringResource(R.string.report_stock_purchases),
            pluralStringResource(R.plurals.report_stock_purchases_value, stock.purchases, stock.purchases)
        )
        if (stock.purchases > 0) Figure(stringResource(R.string.report_stock_purchased), stock.purchased)
        if (stock.consumed.isNotEmpty()) {
            Explanation(
                stringResource(
                    R.string.report_stock_consumed,
                    stock.consumed.map {
                        "${it.item.name} ${quantityText(it.quantity, it.item.content.unit)}"
                    }
                        .joinToString(" · ")
                )
            )
        }
        if (filtered) Explanation(stringResource(R.string.report_stock_unfiltered))
    }
}

@Composable
private fun Count(name: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Explanation(name, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Figure(name: String, amount: Money) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Explanation(name, Modifier.weight(1f))
        Text(
            LocalMoney.current.short(amount),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ListToggle(title: String, open: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (open) R.string.report_list_open else R.string.report_list_closed)
    TextButton(
        onClick = onToggle,
        modifier = Modifier.padding(top = 8.dp).semantics { stateDescription = state }
    ) {
        Text(title)
        Icon(
            painterResource(if (open) R.drawable.ic_collapse else R.drawable.ic_expand),
            contentDescription = null,
            modifier = Modifier.padding(start = 8.dp).size(20.dp)
        )
    }
}

@Composable
private fun ExportBar(state: ReportsState, report: Report, onExport: (ExportFormat) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.exportFailed) {
                Text(
                    stringResource(R.string.report_export_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            // As high as each other when the text is large.
            Row(
                Modifier.height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val enabled = !report.isEmpty && state.exporting == null
                OutlinedButton(
                    onClick = { onExport(ExportFormat.CSV) },
                    enabled = enabled,
                    shape = MaterialTheme.shapes.medium,
                    colors =
                    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp)
                ) {
                    Text(
                        stringResource(R.string.report_export_csv),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                PrimaryButton(
                    stringResource(
                        if (report.period.month != null) {
                            R.string.report_export_pdf_month
                        } else {
                            R.string.report_export_pdf
                        }
                    ),
                    onClick = { onExport(ExportFormat.PDF) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    enabled = enabled
                )
            }
        }
    }
}

private fun Context.share(export: ReadyExport, title: String) {
    val authority = "$packageName.files"
    val uris = ArrayList<Uri>(export.files.map { FileProvider.getUriForFile(this, authority, it) })
    val send =
        if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
    send.type = export.format.mimeType
    // Some apps only receive the right to read what is in the clip.
    send.clipData =
        ClipData.newUri(contentResolver, title, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, title))
}
