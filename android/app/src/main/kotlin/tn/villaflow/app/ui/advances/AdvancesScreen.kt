package tn.villaflow.app.ui.advances

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import java.math.RoundingMode
import tn.villaflow.app.R
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AdvanceStatus
import tn.villaflow.app.domain.AdvanceTotals
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.RateNote
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.expenses.SourceBadge
import tn.villaflow.app.ui.operations.OperationRow
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.sync.WaitingBadge
import tn.villaflow.app.ui.theme.Tones

private enum class AdvanceTab(@param:StringRes val label: Int, @param:StringRes val empty: Int) {
    OPEN(R.string.advances_tab_open, R.string.advances_none_open),
    SETTLED(R.string.advances_tab_settled, R.string.advances_none_settled),
    REIMBURSEMENTS(R.string.advances_tab_reimbursements, R.string.advances_none_reimbursed)
}

@Composable
fun AdvancesScreen(
    onReimburse: () -> Unit,
    onOpenExpense: (String) -> Unit,
    onOpenReimbursement: (String) -> Unit,
    model: AdvancesViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(AdvanceTab.OPEN) }
    LifecycleResumeEffect(Unit) {
        model.onShown()
        onPauseOrDispose {}
    }
    RefreshableScreen(
        stringResource(R.string.advances_title),
        reading,
        model::refresh
    ) {
        if (state.advances.isNullOrEmpty() && state.reimbursements.isEmpty()) {
            item(key = "none") {
                EmptyState(R.drawable.ic_person, stringResource(R.string.advances_none))
            }
            return@RefreshableScreen
        }
        item(key = "totals") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Totals(state.totals, state.creditor)
                RateNote(Modifier.padding(horizontal = 4.dp))
                if (state.canReimburse) ReimburseButton(onReimburse)
            }
        }
        item(key = "tabs") { Tabs(tab, state) { tab = it } }
        when (tab) {
            AdvanceTab.OPEN -> advances(state.open, state, onOpenExpense)
            AdvanceTab.SETTLED -> advances(state.settled, state, onOpenExpense)
            AdvanceTab.REIMBURSEMENTS ->
                cardRows(state.reimbursements, key = { it.id }) { reimbursement ->
                    ReimbursementRow(reimbursement, state) { onOpenReimbursement(reimbursement.id) }
                }
        }
        val isEmpty =
            when (tab) {
                AdvanceTab.OPEN -> state.open.isEmpty()
                AdvanceTab.SETTLED -> state.settled.isEmpty()
                AdvanceTab.REIMBURSEMENTS -> state.reimbursements.isEmpty()
            }
        if (isEmpty) {
            item(key = "empty") { EmptyState(R.drawable.ic_check, stringResource(tab.empty)) }
        }
    }
}

private fun LazyListScope.advances(advances: List<Advance>, state: AdvancesState, onOpen: (String) -> Unit) =
    cardRows(advances, key = { it.id }) { AdvanceRow(it, state) { onOpen(it.expenseId) } }

@Composable
private fun Totals(totals: AdvanceTotals, creditor: String?) {
    val green = Tones.GREEN.current.content
    val money = LocalMoney.current
    SectionCard {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Explanation(
                if (creditor == null) {
                    stringResource(R.string.advances_due)
                } else {
                    stringResource(R.string.advances_due_to, creditor)
                }
            )
            Text(
                money.full(money.today(totals.remaining)),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold
            )
        }
        if (totals.advanced.signum() > 0) {
            // Only a drawing: the amounts below say it exactly.
            val share = totals.reimbursed.divide(totals.advanced, 4, RoundingMode.HALF_UP).toFloat()
            LinearProgressIndicator(
                progress = { share },
                color = green,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().heightIn(min = 8.dp).clearAndSetSemantics {}
            )
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Total(R.string.advances_advanced, totals.advanced, MaterialTheme.colorScheme.onSurface)
            Total(R.string.advances_reimbursed, totals.reimbursed, green)
        }
    }
}

@Composable
private fun Total(@StringRes label: Int, amount: BigDecimal, color: Color) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Explanation(stringResource(label))
        Text(
            LocalMoney.current.let { it.short(it.today(amount)) },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun ReimburseButton(onClick: () -> Unit) {
    VillaButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Icon(painterResource(R.drawable.ic_swap), contentDescription = null, Modifier.size(20.dp))
        Text(
            stringResource(R.string.advances_reimburse),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/** Scrolls sideways when the three names do not fit. */
@Composable
private fun Tabs(selected: AdvanceTab, state: AdvancesState, onSelect: (AdvanceTab) -> Unit) {
    SecondaryScrollableTabRow(
        selectedTabIndex = selected.ordinal,
        edgePadding = 0.dp,
        containerColor = Color.Transparent,
        minTabWidth = 72.dp,
        modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)
    ) {
        AdvanceTab.entries.forEach { tab ->
            val name = stringResource(tab.label)
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        if (tab == AdvanceTab.OPEN) {
                            stringResource(R.string.advances_tab_count, name, state.open.size)
                        } else {
                            name
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun AdvanceRow(advance: Advance, state: AdvancesState, onClick: () -> Unit) {
    val money = LocalMoney.current
    val meta =
        stringResource(
            R.string.advance_meta,
            advance.date.relativeTo(state.today),
            money.full(advance.money)
        )
    val settled = advance.status == AdvanceStatus.SETTLED
    OperationRow(
        icon = if (settled) R.drawable.ic_check else R.drawable.ic_person,
        tone = if (settled) Tones.GREEN else Tones.ORANGE,
        title = advance.title,
        details = listOfNotNull(meta, advance.managerName.takeIf { state.severalManagers }),
        amount = money.short(money.today(advance.remaining)),
        onClick = onClick
    ) {
        StatusBadge(advance.status)
        WaitingBadge(advance.local)
    }
}

@Composable
private fun StatusBadge(status: AdvanceStatus) {
    val (label, tones) =
        when (status) {
            AdvanceStatus.OPEN -> R.string.advance_open to Tones.ORANGE
            AdvanceStatus.PARTIAL -> R.string.advance_partial to Tones.BLUE
            AdvanceStatus.SETTLED -> R.string.advance_settled to Tones.GREEN
        }
    val tone = tones.current
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = tone.content,
        modifier =
        Modifier
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun ReimbursementRow(reimbursement: Reimbursement, state: AdvancesState, onClick: () -> Unit) {
    val content = reimbursement.content
    val reason = reimbursement.voidReason
    OperationRow(
        icon = R.drawable.ic_swap,
        tone = Tones.GREEN,
        title =
        pluralStringResource(
            R.plurals.reimbursement_advances,
            reimbursement.parts.size,
            reimbursement.parts.size
        ),
        details =
        listOfNotNull(
            stringResource(
                R.string.cash_line_meta,
                content.date.relativeTo(state.today),
                reimbursement.authorName
            ),
            reason?.let { stringResource(R.string.movement_voided, it) }
        ),
        amount = LocalMoney.current.short(reimbursement.money),
        onClick = onClick,
        voided = reason != null
    ) {
        SourceBadge(content.source)
        WaitingBadge(reimbursement.local)
    }
}
