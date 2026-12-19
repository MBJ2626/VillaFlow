package tn.villaflow.app.ui.notifications

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.Notification
import tn.villaflow.app.domain.NotificationSubject
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.day
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.time

@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (NotificationSubject) -> Unit,
    model: NotificationsViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        model.onShown()
        onPauseOrDispose {}
    }
    val days = remember(state.notifications) { state.notifications.groupBy { it.createdAt.day() }.toList() }
    RefreshableScreen(
        stringResource(R.string.notifications_title),
        reading,
        model::refresh,
        onBack = onBack,
        actions = {
            IconButton(onClick = onSettings) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    stringResource(R.string.notification_settings_title)
                )
            }
        }
    ) {
        if (state.hasUnread) {
            item(key = "all") {
                TextButton(onClick = model::markAllRead) {
                    Text(stringResource(R.string.notifications_mark_all))
                }
                ErrorMessage(state.error)
            }
        }
        if (days.isEmpty()) {
            item(key = "empty") {
                EmptyState(R.drawable.ic_bell, stringResource(R.string.notifications_empty))
            }
        }
        days.forEach { (day, notifications) ->
            item(key = day.toString()) {
                Text(
                    day.relativeTo(state.today),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                    Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }
                )
            }
            cardRows(notifications, key = { it.id }) { notification ->
                NotificationRow(notification) {
                    model.onOpened(notification)
                    notification.subject?.let(onOpen)
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(notification: Notification, onClick: () -> Unit) {
    val (icon, tone) = notification.type.visual
    val unread = stringResource(R.string.notification_unread)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (!notification.isRead) stateDescription = unread }
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(icon, tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                notification.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (notification.isRead) FontWeight.Normal else FontWeight.Bold
            )
            Explanation(notification.body)
            Explanation(notification.createdAt.time())
        }
        if (!notification.isRead) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

data class NotificationVisual(@param:DrawableRes val icon: Int, val tone: Tones)

val NotificationType?.visual: NotificationVisual
    get() =
        when (this) {
            NotificationType.EXPENSE_CREATED -> NotificationVisual(R.drawable.ic_receipt, Tones.BLUE)
            NotificationType.ADVANCE_CREATED -> NotificationVisual(R.drawable.ic_person, Tones.ORANGE)
            NotificationType.REIMBURSEMENT_CREATED -> NotificationVisual(R.drawable.ic_swap, Tones.ORANGE)
            NotificationType.TOP_UP_CREATED -> NotificationVisual(R.drawable.ic_wallet, Tones.GREEN)
            NotificationType.CASH_LOW -> NotificationVisual(R.drawable.ic_warning, Tones.AMBER)
            NotificationType.COMMENT_ADDED -> NotificationVisual(R.drawable.ic_comment, Tones.TEAL)
            NotificationType.MONTHLY_REPORT -> NotificationVisual(R.drawable.ic_chart, Tones.VIOLET)
            NotificationType.STOCK_LOW -> NotificationVisual(R.drawable.ic_inventory, Tones.AMBER)
            NotificationType.PREP_READY -> NotificationVisual(R.drawable.ic_checklist, Tones.GREEN)
            NotificationType.PREP_FLAGGED -> NotificationVisual(R.drawable.ic_flag, Tones.AMBER)
            null -> NotificationVisual(R.drawable.ic_bell, Tones.BLUE)
        }
