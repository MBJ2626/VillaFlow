package tn.villaflow.app.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryShare
import tn.villaflow.app.domain.Dashboard
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SourceShare
import tn.villaflow.app.domain.SyncState
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.cash.icon
import tn.villaflow.app.ui.cash.signedAmount
import tn.villaflow.app.ui.cash.title
import tn.villaflow.app.ui.cash.tone
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.AddExpenseButton
import tn.villaflow.app.ui.expenses.SourceBadge
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.monthName
import tn.villaflow.app.ui.operations.OperationRow
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.sync.SyncPill
import tn.villaflow.app.ui.sync.WaitingBadge
import tn.villaflow.app.ui.theme.ChartColors
import tn.villaflow.app.ui.theme.Tones

/** Where the home screen leads. */
data class HomeActions(
    val onSettings: () -> Unit,
    val onSync: () -> Unit,
    val onOpenCashbox: () -> Unit,
    val onInvite: () -> Unit,
    val onAddExpense: () -> Unit,
    val onCash: () -> Unit,
    val onAdvances: () -> Unit,
    val onHistory: () -> Unit,
    val onOpen: (ListedOperation) -> Unit
)

@Composable
fun HomeScreen(
    session: SessionState.Ready,
    sync: SyncState,
    actions: HomeActions,
    model: HomeViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    LifecycleResumeEffect(session.villa) {
        model.onShown()
        onPauseOrDispose {}
    }
    val pillBelow = isLargeText()
    RefreshableScreen(
        session.villa.name,
        reading,
        model::refresh,
        actions = {
            if (!pillBelow) SyncPill(sync, actions.onSync)
            IconButton(onClick = actions.onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
            }
        },
        floatingAction = { AddExpenseButton(actions.onAddExpense) }
    ) {
        val board = state.board ?: return@RefreshableScreen
        item(key = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pillBelow) SyncPill(sync, actions.onSync)
                val overview = state.overview
                if (session.me.role == Role.OWNER && overview != null) SetupCard(overview, actions)
                Month(board)
                Balances(board, state, actions)
                Breakdown(board.categories)
            }
        }
        item(key = "latest") {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.home_latest)) }
                TextButton(actions.onHistory) { Text(stringResource(R.string.home_see_all)) }
            }
        }
        if (board.latest.isEmpty()) {
            item(key = "empty") { EmptyState(R.drawable.ic_receipt, stringResource(R.string.home_empty)) }
        }
        cardRows(board.latest, key = { it.id }) { operation ->
            LatestRow(operation, state) { actions.onOpen(operation) }
        }
    }
}

/** What the owner has not done yet. Disappears once everything is in place. */
@Composable
private fun SetupCard(overview: VillaOverview, actions: HomeActions) {
    val needsInvitation = overview.manager == null && overview.pendingInvitation == null
    if (overview.hasOpeningBalance && !needsInvitation) return
    SectionCard {
        SectionTitle(stringResource(R.string.setup_title))
        if (!overview.hasOpeningBalance) {
            ActionRow(R.drawable.ic_wallet, stringResource(R.string.setup_cash), actions.onOpenCashbox)
        }
        if (needsInvitation) {
            ActionRow(R.drawable.ic_person, stringResource(R.string.setup_invite), actions.onInvite)
        }
    }
}

// The same navy card in both themes, as in docs/mockups. Its texts have a contrast of at least 5:1.
private val navy = Brush.linearGradient(listOf(Color(0xFF0E2A6B), Color(0xFF1453D6)))
private val onNavyMuted = Color(0xFFD5E0FB)
private val track = Color(0x33FFFFFF)

private val FundingSource.onNavy: Color
    get() =
        when (this) {
            FundingSource.CASHBOX -> Color(0xFF4ADE80)
            FundingSource.MANAGER_PERSONAL -> Color(0xFFFFB46B)
            FundingSource.OWNER_DIRECT -> Color(0xFFC9B0FF)
        }

@Composable
private fun Month(board: Dashboard) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(navy)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                stringResource(R.string.home_month, board.month.monthName()),
                style = MaterialTheme.typography.bodyLarge,
                color = onNavyMuted
            )
            Text(
                stringResource(R.string.amount_with_currency, formatAmount(board.spent)),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            val before = board.month.minusMonths(1).monthName().replaceFirstChar(Char::uppercase)
            Text(
                pluralStringResource(R.plurals.home_count, board.count, board.count) + " · " +
                    stringResource(R.string.home_previous, before, formatAmount(board.previous)),
                style = MaterialTheme.typography.bodyMedium,
                color = onNavyMuted
            )
        }
        if (board.sources.isNotEmpty()) Sources(board.sources)
    }
}

@Composable
private fun Sources(sources: List<SourceShare>) {
    Row(
        Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(track).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        sources.forEach { share ->
            // Under one percent, still visible.
            val weight = share.percent.coerceAtLeast(1).toFloat()
            Box(Modifier.weight(weight).fillMaxHeight().background(share.source.onNavy))
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        sources.forEach { share ->
            Row(
                Modifier.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painterResource(share.source.visual.icon),
                    null,
                    Modifier.size(16.dp),
                    share.source.onNavy
                )
                Text(
                    stringResource(
                        R.string.home_share,
                        stringResource(share.source.visual.label),
                        share.percent
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun Balances(board: Dashboard, state: HomeState, actions: HomeActions) {
    val cash: @Composable (Modifier) -> Unit = { modifier ->
        BalanceCard(
            R.drawable.ic_wallet,
            Tones.GREEN,
            stringResource(R.string.home_cash),
            formatAmount(board.cashBalance),
            modifier,
            actions.onCash
        ) {
            val threshold = state.lowThreshold
            if (state.isCashLow && threshold != null) LowCash(formatAmount(threshold))
        }
    }
    val advances: @Composable (Modifier) -> Unit = { modifier ->
        val totals = board.advances
        BalanceCard(
            R.drawable.ic_person,
            Tones.ORANGE,
            board.creditor?.let { stringResource(R.string.advances_due_to, it) }
                ?: stringResource(R.string.home_advances),
            formatAmount(totals.remaining),
            modifier,
            actions.onAdvances
        ) {
            Explanation(stringResource(R.string.home_advanced, formatAmount(totals.advanced)))
            Explanation(stringResource(R.string.home_reimbursed, formatAmount(totals.reimbursed)))
        }
    }
    if (isLargeText()) {
        cash(Modifier.fillMaxWidth())
        advances(Modifier.fillMaxWidth())
    } else {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            cash(Modifier.weight(1f).fillMaxHeight())
            advances(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun BalanceCard(
    @DrawableRes icon: Int,
    tone: Tones,
    label: String,
    amount: String,
    modifier: Modifier,
    onClick: () -> Unit,
    detail: @Composable () -> Unit
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = modifier
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OperationTile(icon, tone)
            Explanation(label, Modifier.padding(top = 4.dp))
            Text(
                stringResource(R.string.amount_with_currency, amount),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            detail()
        }
    }
}

@Composable
private fun LowCash(threshold: String) {
    val tone = Tones.AMBER.current
    Row(
        Modifier
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(painterResource(R.drawable.ic_warning), null, Modifier.size(16.dp), tone.content)
        Text(
            stringResource(R.string.home_cash_low, threshold),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tone.content
        )
    }
}

@Composable
private fun Breakdown(shares: List<CategoryShare>) {
    if (shares.isEmpty()) return
    SectionCard {
        SectionTitle(stringResource(R.string.home_breakdown))
        if (isLargeText()) {
            Ring(shares, Modifier.align(Alignment.CenterHorizontally))
            Legend(shares)
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Ring(shares)
                Legend(shares, Modifier.weight(1f))
            }
        }
    }
}

/** Only a drawing: the legend says the same with names and figures. */
@Composable
private fun Ring(shares: List<CategoryShare>, modifier: Modifier = Modifier) {
    val colors = shares.indices.map { ChartColors.of(it) }
    Canvas(modifier.size(112.dp).clearAndSetSemantics {}) {
        val thickness = 24.dp.toPx()
        val radius = (size.minDimension - thickness) / 2
        val total = shares.sumOf { it.amount }
        // Two pixels of card between neighbours, unless there is only one.
        val gap = if (shares.size > 1) Math.toDegrees(2.dp.toPx() / radius.toDouble()).toFloat() else 0f
        var start = -90f
        shares.forEachIndexed { index, share ->
            // An angle, not an amount: the rounding of a Float does not matter here.
            val sweep = share.amount.toFloat() / total.toFloat() * 360f
            drawArc(
                color = colors[index],
                startAngle = start + gap / 2,
                sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                useCenter = false,
                topLeft = Offset(thickness / 2, thickness / 2),
                size = Size(radius * 2, radius * 2),
                style = Stroke(thickness)
            )
            start += sweep
        }
    }
}

@Composable
private fun Legend(shares: List<CategoryShare>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shares.forEachIndexed { index, share ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(10.dp).background(ChartColors.of(index), CircleShape))
                Text(
                    share.category?.name ?: stringResource(R.string.home_other_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.percent, share.percent),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LatestRow(operation: ListedOperation, state: HomeState, onClick: () -> Unit) {
    when (operation) {
        is ListedOperation.OfExpense -> {
            val expense = operation.expense
            val visual = expense.category(state.categories).visual
            OperationRow(
                icon = visual.icon,
                tone = visual.tone,
                title = expense.content.title,
                details = listOf(meta(expense.content.date, expense.authorName, state)),
                amount = formatAmount(expense.content.amount),
                onClick = onClick,
                voided = expense.voiding != null
            ) {
                if (expense.local ==
                    null
                ) {
                    SourceBadge(expense.content.source)
                } else {
                    WaitingBadge(expense.local)
                }
            }
        }
        is ListedOperation.OfMovement -> {
            val movement = operation.movement
            OperationRow(
                icon = movement.icon,
                tone = movement.tone,
                title = movement.title(),
                details = listOf(meta(movement.content.date, movement.authorName, state)),
                amount = signedAmount(movement.content.direction, movement.content.amount),
                onClick = onClick,
                voided = movement.isVoided
            ) { WaitingBadge(movement.local) }
        }
        is ListedOperation.OfReimbursement -> {
            val reimbursement = operation.reimbursement
            OperationRow(
                icon = R.drawable.ic_swap,
                tone = Tones.ORANGE,
                title = stringResource(R.string.reimbursement_title),
                details = listOf(meta(reimbursement.content.date, reimbursement.authorName, state)),
                amount = formatAmount(reimbursement.content.amount),
                onClick = onClick,
                voided = reimbursement.voidReason != null
            ) { WaitingBadge(reimbursement.local) }
        }
    }
}

@Composable
private fun meta(date: LocalDate, author: String, state: HomeState) =
    stringResource(R.string.cash_line_meta, date.relativeTo(state.today), author)

private fun Expense.category(categories: List<Category>) =
    categories.firstOrNull { it.id == content.categoryId }
