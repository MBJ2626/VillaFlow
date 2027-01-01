package tn.villaflow.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import tn.villaflow.app.R
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SyncState
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.push.AskForNotificationsOnce
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.AddExpenseButton
import tn.villaflow.app.ui.operations.ListedOperationRow
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.sync.AmountsNoteLine
import tn.villaflow.app.ui.sync.SyncPill

/** Where the home screen leads. */
data class HomeActions(
    val onNotifications: () -> Unit,
    val onReports: () -> Unit,
    val onSettings: () -> Unit,
    val onSync: () -> Unit,
    val onOpenCashbox: () -> Unit,
    val onInvite: () -> Unit,
    val onAddExpense: () -> Unit,
    val onCash: () -> Unit,
    val onAdvances: () -> Unit,
    val onHistory: () -> Unit,
    val onOpen: (ListedOperation) -> Unit,
    val onPreparation: (String) -> Unit,
    val onNewPreparation: () -> Unit,
    val onPastPreparations: () -> Unit,
    val onStocks: () -> Unit,
    val onShopping: () -> Unit,
    val onReimburse: () -> Unit,
    val onTopUp: () -> Unit
)

/**
 * The home screen depends on who opens it (choice of Benja, 20/12/2026): the manager sees « Aujourd'hui »,
 * what to handle and four quick actions; the owner sees what is due, the cashbox and what was paid.
 * Both end with the month and the latest operations.
 */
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
    AskForNotificationsOnce()
    val pillBelow = isLargeText()
    val isOwner = session.me.role == Role.OWNER
    RefreshableScreen(
        session.villa.name,
        reading,
        model::refresh,
        search = {
            Greeting(
                villa = session.villa.name,
                detail = if (isOwner) stringResource(R.string.home_owner_role) else state.today.dayTitle(),
                name = session.me.name
            )
        },
        actions = {
            if (!pillBelow) SyncPill(sync, actions.onSync)
            Bell(state.unread, actions.onNotifications)
            IconButton(onClick = actions.onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
            }
        },
        // The manager has the same button among the quick actions.
        floatingAction = if (isOwner) {
            { AddExpenseButton(actions.onAddExpense) }
        } else {
            null
        }
    ) {
        val board = state.board ?: return@RefreshableScreen
        // The card names the products to buy again: the tab opens on those same products.
        val cards = actions.copy(onStocks = {
            model.showRestock()
            actions.onStocks()
        })
        item(key = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (pillBelow) SyncPill(sync, actions.onSync)
                AmountsNoteLine(sync, actions.onSync)
                if (isOwner) {
                    state.overview?.let { SetupCard(it, actions) }
                    OwnerHome(board, state, cards)
                } else {
                    ManagerHome(board, state, cards)
                }
            }
        }
        item(key = "latest") {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 4.dp),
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
            ListedOperationRow(operation, state.categories, state.today) { actions.onOpen(operation) }
        }
    }
}

private val dayTitle = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

/** "dimanche 20 décembre". */
private fun LocalDate.dayTitle(): String = format(dayTitle)

/** In the place of the title: who is greeted, and above it the villa with the role or the day. */
@Composable
private fun Greeting(villa: String, detail: String, name: String) {
    Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
        Row {
            val style = MaterialTheme.typography.labelMedium
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text(villa, style = style, color = color, maxLines = 1)
            Text(
                " · $detail",
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            stringResource(R.string.home_hello, name),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Bell(unread: Int, onClick: () -> Unit) {
    val description =
        if (unread == 0) {
            stringResource(R.string.notifications_open)
        } else {
            pluralStringResource(R.plurals.notifications_open_unread, unread, unread)
        }
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (unread > 0) Badge() }) {
            Icon(painterResource(R.drawable.ic_bell), description)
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
