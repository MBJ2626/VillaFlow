package tn.villaflow.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.domain.Dashboard
import tn.villaflow.app.domain.cashGauge
import tn.villaflow.app.domain.reimbursedShare
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.RateNote
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.monthName
import tn.villaflow.app.ui.theme.ArchShape
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.theme.boldFrame

/** « Aujourd'hui »: the balances, what to handle first, four quick actions, then the month. */
@Composable
fun ManagerHome(board: Dashboard, state: HomeState, actions: HomeActions) {
    Balances(board, state, actions)
    SectionTitle(stringResource(R.string.home_to_handle))
    val open = state.prep.open
    if (open != null) PrepHero(open, state, actions.onPreparation)
    RestockCard(state.restock, actions.onStocks)
    if (open == null && state.restock.isEmpty()) {
        Explanation(stringResource(R.string.home_nothing_urgent), Modifier.padding(horizontal = 4.dp))
    }
    QuickActions(state, actions)
    MonthArch(board, actions.onReports)
    RateNote(Modifier.padding(horizontal = 4.dp))
}

/** « Propriétaire »: what is due to the manager, the cashbox against its threshold, what was paid. */
@Composable
fun OwnerHome(board: Dashboard, state: HomeState, actions: HomeActions) {
    OwedArch(board, actions.onReimburse, actions.onAdvances)
    CashCard(board, state, actions)
    PaidCard(board, actions.onReports)
    RateNote(Modifier.padding(horizontal = 4.dp))
    val open = state.prep.open
    if (open != null) {
        PrepRow(open, state, actions.onPreparation)
    } else {
        LinkCard(
            R.drawable.ic_checklist,
            Tones.BLUE,
            stringResource(R.string.home_new_prep),
            stringResource(R.string.prep_card_none),
            actions.onNewPreparation
        )
    }
    RestockCard(state.restock, actions.onStocks)
}

@Composable
private fun Balances(board: Dashboard, state: HomeState, actions: HomeActions) {
    val money = LocalMoney.current
    val cash: @Composable (Modifier) -> Unit = { modifier ->
        StatTile(
            stringResource(R.string.home_cash),
            money.full(money.today(board.cashBalance)),
            actions.onCash,
            modifier
        ) {
            val threshold = state.lowThreshold
            if (state.isCashLow && threshold != null) LowCash(money.full(money.today(threshold)))
        }
    }
    val due: @Composable (Modifier) -> Unit = { modifier ->
        StatTile(
            board.creditor?.let { stringResource(R.string.advances_due_to, it) }
                ?: stringResource(R.string.home_advances),
            money.full(money.today(board.advances.remaining)),
            actions.onAdvances,
            modifier
        )
    }
    if (isLargeText()) {
        cash(Modifier.fillMaxWidth())
        due(Modifier.fillMaxWidth())
    } else {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            cash(Modifier.weight(1f).fillMaxHeight())
            due(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** The yellow arch: what is still due, how much is reimbursed, and the way to reimburse. */
@Composable
private fun OwedArch(board: Dashboard, onReimburse: () -> Unit, onAdvances: () -> Unit) {
    val villa = VillaTheme.colors
    val money = LocalMoney.current
    val totals = board.advances
    val arch = ArchShape()
    val due = totals.remaining.signum() > 0
    Column(
        Modifier
            .fillMaxWidth()
            .boldFrame(arch, InkOnSun, villa.shadow)
            .clip(arch)
            .background(villa.sun)
            .padding(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) {
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                when {
                    !due -> stringResource(R.string.home_nothing_due)
                    board.creditor != null -> stringResource(R.string.advances_due_to, board.creditor)
                    else -> stringResource(R.string.home_advances)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = InkOnSun
            )
            Text(
                money.full(money.today(totals.remaining)),
                style = MaterialTheme.typography.displaySmall,
                color = InkOnSun,
                textAlign = TextAlign.Center
            )
        }
        if (totals.advanced.signum() > 0) {
            Bar(
                totals.reimbursedShare(),
                fill = Color(0xFF0F4D26),
                track = Color.White,
                modifier = Modifier.boldFrame(MaterialTheme.shapes.small, InkOnSun, InkOnSun, 0.dp)
            )
            Row(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.home_reimbursed, money.short(money.today(totals.reimbursed))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkOnSun,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.home_advanced, money.short(money.today(totals.advanced))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkOnSun
                )
            }
        }
        if (due) {
            ArchButton(
                board.creditor?.let { stringResource(R.string.home_reimburse, it) }
                    ?: stringResource(R.string.home_reimburse_any),
                R.drawable.ic_swap,
                onReimburse
            )
        } else {
            TextButton(onAdvances) { Text(stringResource(R.string.tab_advances), color = InkOnSun) }
        }
    }
}

/** The cashbox, its threshold on a bar, and the way to top it up. */
@Composable
private fun CashCard(board: Dashboard, state: HomeState, actions: HomeActions) {
    val money = LocalMoney.current
    val gauge = cashGauge(board.cashBalance, state.lowThreshold)
    BoldCard(actions.onCash, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Explanation(stringResource(R.string.home_cash_villa))
                    Text(
                        money.full(money.today(board.cashBalance)),
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                VillaOutlinedButton(onClick = actions.onTopUp, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_add), null, Modifier.size(18.dp))
                    Box(Modifier.size(6.dp))
                    Text(stringResource(R.string.home_top_up), style = MaterialTheme.typography.labelLarge)
                }
            }
            val threshold = state.lowThreshold
            if (gauge != null && threshold != null) {
                val tone = if (gauge.isLow) Tones.AMBER else Tones.GREEN
                ThresholdBar(gauge.filled, gauge.threshold, tone.current.content)
                Row(Modifier.fillMaxWidth()) {
                    Explanation(
                        stringResource(R.string.home_threshold, money.short(money.today(threshold))),
                        Modifier.weight(1f)
                    )
                    if (gauge.isLow) LowCash(money.full(money.today(threshold)))
                }
            }
        }
    }
}

/** What was paid this month, source by source. */
@Composable
private fun PaidCard(board: Dashboard, onReports: () -> Unit) {
    val money = LocalMoney.current
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SectionTitle(stringResource(R.string.home_paid, board.month.monthName()))
            }
            Text(money.full(board.spent), style = MaterialTheme.typography.titleMedium)
        }
        if (board.sources.isEmpty()) {
            Explanation(stringResource(R.string.home_month_empty))
        } else {
            val tiles = board.sources
            val rows = if (isLargeText()) tiles.map { listOf(it) } else listOf(tiles)
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { share ->
                        val tone = share.source.visual.tone.current
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .boldFrame(
                                    MaterialTheme.shapes.medium,
                                    VillaTheme.colors.ink,
                                    Color.Transparent,
                                    0.dp
                                )
                                .clip(MaterialTheme.shapes.medium)
                                .background(tone.container)
                                .padding(10.dp)
                                .semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painterResource(share.source.visual.icon),
                                null,
                                Modifier.size(18.dp),
                                tone.content
                            )
                            Text(
                                stringResource(share.source.visual.label),
                                style = MaterialTheme.typography.labelMedium,
                                color = tone.content
                            )
                            Text(
                                money.short(share.amount),
                                style = MaterialTheme.typography.titleMedium,
                                color = tone.content
                            )
                        }
                    }
                }
            }
        }
        val before = board.month.minusMonths(1).monthName().replaceFirstChar(Char::uppercase)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Explanation(
                pluralStringResource(R.plurals.home_count, board.count, board.count) + " · " +
                    stringResource(R.string.home_previous, before, money.full(board.previous)),
                Modifier.weight(1f)
            )
            TextButton(onReports) { Text(stringResource(R.string.reports_title)) }
        }
    }
}
