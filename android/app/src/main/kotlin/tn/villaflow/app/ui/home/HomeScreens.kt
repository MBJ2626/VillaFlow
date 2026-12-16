package tn.villaflow.app.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.VillaOverview
import tn.villaflow.app.domain.loginOf
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.expenses.AddExpenseButton

@Composable
fun HomeScreen(
    session: SessionState.Ready,
    onSettings: () -> Unit,
    onOpenCashbox: () -> Unit,
    onInvite: () -> Unit,
    onAddExpense: () -> Unit,
    model: VillaViewModel = hiltViewModel()
) {
    val state by model.overview.collectAsStateWithLifecycle()
    LifecycleResumeEffect(session.villa.id) {
        model.load()
        onPauseOrDispose {}
    }
    TitledScreen(
        session.villa.name,
        action = {
            IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
            }
        },
        floatingAction = { AddExpenseButton(onAddExpense) }
    ) {
        val overview = state.overview
        if (state.error != null) {
            ErrorMessage(state.error)
            TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
        } else if (overview == null) {
            LoadingRow()
        }
        if (overview != null) {
            if (session.me.role == Role.OWNER) SetupCard(overview, onOpenCashbox, onInvite)
            MembersCard(overview, session.me)
        }
        EmptyState(R.drawable.ic_home, stringResource(R.string.soon_home))
    }
}

/** What the owner has not done yet. Disappears once everything is in place. */
@Composable
private fun SetupCard(overview: VillaOverview, onOpenCashbox: () -> Unit, onInvite: () -> Unit) {
    val needsInvitation = overview.manager == null && overview.pendingInvitation == null
    if (overview.hasOpeningBalance && !needsInvitation) return
    SectionCard {
        SectionTitle(stringResource(R.string.setup_title))
        if (!overview.hasOpeningBalance) {
            ActionRow(R.drawable.ic_wallet, stringResource(R.string.setup_cash), onOpenCashbox)
        }
        if (needsInvitation) ActionRow(R.drawable.ic_person, stringResource(R.string.setup_invite), onInvite)
    }
}

@Composable
private fun MembersCard(overview: VillaOverview, me: Member) {
    SectionCard {
        SectionTitle(stringResource(R.string.members_title))
        overview.members.forEach { MemberRow(it, isMe = it.userId == me.userId) }
        overview.pendingInvitation?.let { PendingInvitationRow(loginOf(it.email)) }
    }
}

@Composable
fun MemberRow(member: Member, isMe: Boolean, action: (@Composable () -> Unit)? = null) {
    PersonRow(
        if (isMe) stringResource(R.string.member_you, member.name) else member.name,
        stringResource(if (member.role == Role.OWNER) R.string.role_owner else R.string.role_manager),
        action
    )
}

@Composable
fun PendingInvitationRow(login: String, action: (@Composable () -> Unit)? = null) {
    PersonRow(login, stringResource(R.string.invitation_pending), action)
}

@Composable
private fun PersonRow(name: String, detail: String, action: (@Composable () -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_person),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Explanation(detail)
        }
        action?.invoke()
    }
}

@Composable
fun ActionRow(@DrawableRes icon: Int, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = SemanticsRole.Button, onClick = onClick)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The tabs whose content arrives with phases 4 and 5. */
@Composable
fun UpcomingScreen(title: String, @DrawableRes icon: Int, text: String) {
    TitledScreen(title) { EmptyState(icon, text) }
}
