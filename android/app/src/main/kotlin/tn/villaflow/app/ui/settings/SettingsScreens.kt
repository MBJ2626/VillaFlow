package tn.villaflow.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.BuildConfig
import tn.villaflow.app.R
import tn.villaflow.app.domain.Currency
import tn.villaflow.app.domain.Member
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.ThemeChoice
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.loginOf
import tn.villaflow.app.ui.MoneyViewModel
import tn.villaflow.app.ui.SubmitState
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.formatRate
import tn.villaflow.app.ui.home.ActionRow
import tn.villaflow.app.ui.home.MemberRow
import tn.villaflow.app.ui.home.OverviewState
import tn.villaflow.app.ui.home.PendingInvitationRow
import tn.villaflow.app.ui.home.VillaViewModel
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.update.UpdateViewModel

@Composable
fun SettingsScreen(
    session: SessionState.Ready,
    onBack: () -> Unit,
    onEditVilla: () -> Unit,
    onInvite: () -> Unit,
    onCategories: () -> Unit,
    onNotifications: () -> Unit,
    onHistory: () -> Unit,
    onPrepChecklist: () -> Unit,
    model: VillaViewModel = hiltViewModel()
) {
    val state by model.overview.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var signingOut by rememberSaveable { mutableStateOf(false) }
    val isOwner = session.me.role == Role.OWNER
    TitledScreen(stringResource(R.string.settings_title), onBack) {
        VillaCard(session.villa, onEditVilla.takeIf { isOwner })
        MembersCard(session.me, state, submit, model::load, onInvite, model::removeManager)
        SectionCard {
            ActionRow(R.drawable.ic_label, stringResource(R.string.categories_title), onCategories)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ActionRow(
                R.drawable.ic_checklist,
                stringResource(R.string.checklist_title),
                stringResource(R.string.checklist_settings_detail),
                onPrepChecklist
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ActionRow(R.drawable.ic_bell, stringResource(R.string.notifications_title), onNotifications)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ActionRow(
                R.drawable.ic_history,
                stringResource(R.string.settings_history),
                stringResource(R.string.settings_history_detail),
                onHistory
            )
        }
        ThemeCard()
        CurrencyCard()
        UpdateCard()
        SectionCard {
            ActionRow(R.drawable.ic_logout, stringResource(R.string.sign_out), onClick = {
                signingOut = true
            })
        }
        Explanation(stringResource(R.string.version, BuildConfig.VERSION_NAME))
    }
    if (signingOut) {
        ConfirmDialog(
            title = stringResource(R.string.sign_out_title),
            text =
            if (state.unsent == 0) {
                stringResource(R.string.sign_out_text)
            } else {
                pluralStringResource(R.plurals.sign_out_unsent, state.unsent, state.unsent)
            },
            confirm = stringResource(R.string.sign_out),
            onConfirm = model::signOut,
            onDismiss = { signingOut = false }
        )
    }
}

@Composable
private fun VillaCard(villa: Villa, onEdit: (() -> Unit)?) {
    SectionCard {
        SectionTitle(stringResource(R.string.settings_villa))
        Text(villa.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        villa.address?.let { Explanation(it) }
        Explanation(
            stringResource(R.string.settings_threshold) + " : " +
                stringResource(R.string.amount_with_currency, formatAmount(villa.lowCashThreshold))
        )
        if (onEdit != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ActionRow(R.drawable.ic_home, stringResource(R.string.settings_edit_villa), onEdit)
        }
    }
}

/** Nothing when the app is up to date. */
@Composable
private fun UpdateCard(model: UpdateViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.check(now = true) }
    val release = state?.update?.release ?: return
    SectionCard {
        ActionRow(
            R.drawable.ic_download,
            stringResource(R.string.update_row, release.versionName),
            model::open
        )
    }
}

/** For this phone. Automatic follows the dark mode of the phone, even when it changes in the evening. */
@Composable
private fun ThemeCard(model: ThemeViewModel = hiltViewModel()) {
    val chosen by model.choice.collectAsStateWithLifecycle()
    SectionCard {
        SectionTitle(stringResource(R.string.theme_title))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeChoice.entries.forEach { choice ->
                SegmentedButton(
                    selected = choice == chosen,
                    onClick = { model.choose(choice) },
                    shape = SegmentedButtonDefaults.itemShape(choice.ordinal, ThemeChoice.entries.size),
                    colors = villaSegmentedColors(),
                    border = villaSegmentedBorder(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    // Three words side by side: the yellow says which one is chosen.
                    icon = {},
                    label = {
                        Text(
                            stringResource(
                                when (choice) {
                                    ThemeChoice.LIGHT -> R.string.theme_light
                                    ThemeChoice.DARK -> R.string.theme_dark
                                    ThemeChoice.SYSTEM -> R.string.theme_system
                                }
                            ),
                            maxLines = 1
                        )
                    }
                )
            }
        }
        Explanation(stringResource(R.string.theme_text))
    }
}

@Composable
private fun villaSegmentedColors() = SegmentedButtonDefaults.colors(
    activeContainerColor = VillaTheme.colors.sun,
    activeContentColor = VillaTheme.colors.onSun,
    activeBorderColor = VillaTheme.colors.ink,
    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
    inactiveBorderColor = VillaTheme.colors.ink
)

@Composable
private fun villaSegmentedBorder() = BorderStroke(1.5.dp, VillaTheme.colors.ink)

/** Only for the person who chooses, on this phone. */
@Composable
private fun CurrencyCard(model: MoneyViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val rate = state.rate
    SectionCard {
        SectionTitle(stringResource(R.string.currency_title))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Currency.entries.forEach { currency ->
                SegmentedButton(
                    selected = currency == state.currency,
                    onClick = { model.choose(currency) },
                    shape = SegmentedButtonDefaults.itemShape(currency.ordinal, Currency.entries.size),
                    colors = villaSegmentedColors(),
                    border = villaSegmentedBorder(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    label = {
                        Text(
                            stringResource(
                                when (currency) {
                                    Currency.TND -> R.string.currency_dinars
                                    Currency.EUR -> R.string.currency_euros
                                }
                            )
                        )
                    }
                )
            }
        }
        Explanation(
            if (rate == null) {
                stringResource(R.string.currency_no_rate)
            } else {
                stringResource(R.string.currency_rate, formatRate(rate.dinars), rate.date.label())
            }
        )
        if (rate != null && state.currency == Currency.EUR) {
            Explanation(stringResource(R.string.currency_euros_text))
        }
    }
}

@Composable
private fun MembersCard(
    me: Member,
    state: OverviewState,
    submit: SubmitState,
    onRetry: () -> Unit,
    onInvite: () -> Unit,
    onRemove: (String) -> Unit
) {
    var removing by rememberSaveable { mutableStateOf(false) }
    val overview = state.overview
    val isOwner = me.role == Role.OWNER
    SectionCard {
        SectionTitle(stringResource(R.string.members_title))
        if (overview == null && state.error == null) LoadingRow()
        if (state.error != null) {
            ErrorMessage(state.error)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        ErrorMessage(submit.error)
        overview?.members?.forEach { member ->
            val description = stringResource(R.string.remove_manager_description, member.name)
            val remove: @Composable () -> Unit = {
                TextButton(
                    onClick = { removing = true },
                    enabled = !submit.busy,
                    modifier = Modifier.semantics { contentDescription = description }
                ) { Text(stringResource(R.string.remove_manager)) }
            }
            MemberRow(
                member,
                isMe = member.userId == me.userId,
                action = remove.takeIf { isOwner && member.role == Role.MANAGER }
            )
        }
        overview?.pendingInvitation?.let { invitation ->
            val change: @Composable () -> Unit = {
                TextButton(onClick = onInvite) { Text(stringResource(R.string.settings_invite_again)) }
            }
            PendingInvitationRow(loginOf(invitation.email), change.takeIf { isOwner })
        }
        if (isOwner && overview != null && overview.manager == null && overview.pendingInvitation == null) {
            ActionRow(R.drawable.ic_add, stringResource(R.string.setup_invite), onInvite)
        }
    }
    val manager = overview?.manager
    if (removing && manager != null) {
        ConfirmDialog(
            title = stringResource(R.string.remove_manager_title, manager.name),
            text = stringResource(R.string.remove_manager_text),
            confirm = stringResource(R.string.remove_manager),
            onConfirm = { onRemove(manager.userId) },
            onDismiss = { removing = false }
        )
    }
}

@Composable
fun OpeningBalanceScreen(onClose: () -> Unit, model: VillaFormViewModel = hiltViewModel()) {
    var amount by rememberSaveable { mutableStateOf("") }
    FormScreen(
        title = stringResource(R.string.opening_title),
        submitLabel = stringResource(R.string.save),
        model = model,
        onClose = onClose,
        onSubmit = { model.openCashbox(amount) }
    ) { onDone ->
        Explanation(stringResource(R.string.opening_explanation))
        FormField(
            value = amount,
            onValueChange = { amount = it },
            label = stringResource(R.string.amount_label),
            keyboardType = KeyboardType.Decimal,
            suffix = stringResource(R.string.currency),
            onDone = onDone
        )
    }
}

@Composable
fun InviteScreen(onClose: () -> Unit, model: VillaFormViewModel = hiltViewModel()) {
    var login by rememberSaveable { mutableStateOf("") }
    FormScreen(
        title = stringResource(R.string.invite_title),
        submitLabel = stringResource(R.string.invite_submit),
        model = model,
        onClose = onClose,
        onSubmit = { model.invite(login) }
    ) { onDone ->
        Explanation(stringResource(R.string.invite_explanation))
        FormField(
            value = login,
            onValueChange = { login = it },
            label = stringResource(R.string.invite_login_label),
            keyboardType = KeyboardType.Email,
            onDone = onDone
        )
    }
}

@Composable
fun EditVillaScreen(villa: Villa, onClose: () -> Unit, model: VillaFormViewModel = hiltViewModel()) {
    var name by rememberSaveable { mutableStateOf(villa.name) }
    var address by rememberSaveable { mutableStateOf(villa.address.orEmpty()) }
    var threshold by rememberSaveable { mutableStateOf(formatAmount(villa.lowCashThreshold)) }
    FormScreen(
        title = stringResource(R.string.settings_edit_villa),
        submitLabel = stringResource(R.string.save),
        model = model,
        onClose = onClose,
        onSubmit = { model.updateVilla(name, address, threshold) }
    ) { onDone ->
        FormField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.villa_name_label),
            capitalization = KeyboardCapitalization.Words
        )
        FormField(
            value = address,
            onValueChange = { address = it },
            label = stringResource(R.string.villa_address_label),
            capitalization = KeyboardCapitalization.Words
        )
        FormField(
            value = threshold,
            onValueChange = { threshold = it },
            label = stringResource(R.string.settings_threshold),
            keyboardType = KeyboardType.Decimal,
            suffix = stringResource(R.string.currency),
            help = stringResource(R.string.settings_threshold_help),
            onDone = onDone
        )
    }
}

/** One form, one button. Closes itself once the server has accepted. */
@Composable
private fun FormScreen(
    title: String,
    submitLabel: String,
    model: VillaFormViewModel,
    onClose: () -> Unit,
    onSubmit: () -> Unit,
    fields: @Composable (onDone: () -> Unit) -> Unit
) {
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onClose() }
    TitledScreen(title, onClose) {
        fields(onSubmit)
        ErrorMessage(submit.error)
        PrimaryButton(submitLabel, onSubmit, busy = submit.busy)
    }
}
