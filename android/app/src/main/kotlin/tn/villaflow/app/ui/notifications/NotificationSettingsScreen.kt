package tn.villaflow.app.ui.notifications

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.push.canNotify
import tn.villaflow.app.push.openNotificationSettings
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.operations.OperationTile

@Composable
fun NotificationSettingsScreen(onBack: () -> Unit, model: NotificationSettingsViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canNotify(context)) }
    // The person may come back from the settings of Android.
    LifecycleResumeEffect(Unit) {
        allowed = canNotify(context)
        onPauseOrDispose {}
    }
    TitledScreen(stringResource(R.string.notification_settings_title), onBack) {
        if (!state.reachesPhone) {
            Explanation(stringResource(R.string.notification_settings_app_only))
        } else if (!allowed) {
            SectionCard {
                SectionTitle(stringResource(R.string.notification_settings_blocked))
                Explanation(stringResource(R.string.notification_settings_blocked_text))
                TextButton(onClick = { openNotificationSettings(context) }) {
                    Text(stringResource(R.string.notification_settings_allow))
                }
            }
        }
        val disabled = state.disabled
        ErrorMessage(state.error)
        if (disabled != null) {
            SectionCard(spacing = 4.dp) {
                state.types.forEach { type ->
                    TypeRow(type, type !in disabled) { model.setEnabled(type, it) }
                }
            }
            Explanation(stringResource(R.string.notification_settings_text))
        } else if (state.error == null) {
            LoadingRow()
        } else {
            TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
private fun TypeRow(type: NotificationType, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val (icon, tone) = type.visual
        OperationTile(icon, tone)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(type.label),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            type.detail?.let { Explanation(stringResource(it)) }
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@get:StringRes
private val NotificationType.label: Int
    get() =
        when (this) {
            NotificationType.EXPENSE_CREATED -> R.string.notification_type_expense
            NotificationType.ADVANCE_CREATED -> R.string.notification_type_advance
            NotificationType.REIMBURSEMENT_CREATED -> R.string.notification_type_reimbursement
            NotificationType.TOP_UP_CREATED -> R.string.notification_type_top_up
            NotificationType.CASH_LOW -> R.string.notification_type_cash_low
            NotificationType.COMMENT_ADDED -> R.string.notification_type_comment
            NotificationType.MONTHLY_REPORT -> R.string.notification_type_report
            NotificationType.STOCK_LOW -> R.string.notification_type_stock_low
            NotificationType.PREP_READY -> R.string.notification_type_prep_ready
            NotificationType.PREP_FLAGGED -> R.string.notification_type_prep_flagged
        }

@get:StringRes
private val NotificationType.detail: Int?
    get() =
        when (this) {
            NotificationType.CASH_LOW -> R.string.notification_type_cash_low_detail
            NotificationType.MONTHLY_REPORT -> R.string.notification_type_report_detail
            NotificationType.STOCK_LOW -> R.string.notification_type_stock_low_detail
            NotificationType.PREP_READY -> R.string.notification_type_prep_ready_detail
            NotificationType.PREP_FLAGGED -> R.string.notification_type_prep_flagged_detail
            else -> null
        }
