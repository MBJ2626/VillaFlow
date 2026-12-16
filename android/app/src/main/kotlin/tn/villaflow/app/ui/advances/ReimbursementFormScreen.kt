package tn.villaflow.app.ui.advances

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Advance
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.ZERO_AMOUNT
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.parsePositiveAmount
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.operations.AmountField
import tn.villaflow.app.ui.operations.DateField
import tn.villaflow.app.ui.operations.Notice
import tn.villaflow.app.ui.operations.OperationFormScreen
import tn.villaflow.app.ui.operations.PaymentField
import tn.villaflow.app.ui.operations.ReceiptPicker
import tn.villaflow.app.ui.operations.SourceCard
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.villaToday

@Composable
fun ReimbursementFormScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    model: ReimbursementFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    val creditor = state.dues?.advances?.creditor()
    val nothingDue = state.dues?.advances?.isEmpty() == true
    OperationFormScreen(
        title =
        when {
            !state.isNew -> stringResource(R.string.reimbursement_edit)
            creditor != null -> stringResource(R.string.reimbursement_form_title_to, creditor)
            else -> stringResource(R.string.reimbursement_form_title)
        },
        submitLabel = stringResource(if (state.isNew) R.string.reimbursement_submit else R.string.save),
        ready = state.dues != null || state.original != null,
        touched = state.touched,
        loadError = state.loadError,
        submit = submit,
        onLoad = model::load,
        onSubmit = model::submit,
        onDiscard = model::discard,
        onClose = onClose,
        onSaved = onSaved,
        sent = state.sent,
        explained = submit.error == AppError.INSUFFICIENT_CASH && state.lacksCash,
        canSubmit = !nothingDue
    ) {
        if (nothingDue) {
            EmptyState(R.drawable.ic_check, stringResource(R.string.reimbursement_nothing))
        } else {
            Fields(state, model)
        }
    }
}

@Composable
private fun Fields(state: ReimbursementFormState, model: ReimbursementFormViewModel) {
    val form = state.form
    val dues = state.dues
    val original = state.original
    if (dues != null) {
        AmountField(
            form.amount,
            state.errors.amount,
            takeFocus = false,
            help = stringResource(R.string.reimbursement_due, formatAmount(dues.remaining)),
            onChange = model::changeAmount
        )
        SourceChoice(state, dues) { model.edit { copy(source = it) } }
    } else if (original != null) {
        Explanation(
            stringResource(R.string.reimbursement_amount_fixed, formatAmount(original.content.amount))
        )
    }
    DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
    PaymentField(form.paymentMethod) { model.edit { copy(paymentMethod = it) } }
    if (dues != null) Sharing(state, dues.advances, model)
    FormField(
        value = form.note,
        onValueChange = { model.edit { copy(note = it) } },
        label = stringResource(R.string.note_optional),
        capitalization = KeyboardCapitalization.Sentences,
        singleLine = false
    )
    ReceiptPicker(form.receipts, model.drafts, prominent = false)
}

@Composable
private fun SourceChoice(state: ReimbursementFormState, dues: Dues, onSelect: (FundingSource) -> Unit) {
    val balance = formatAmount(dues.cashBalance)
    val selected = state.form.source
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.reimbursement_source),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                FundingSource.CASHBOX to stringResource(R.string.source_cashbox_hint, balance),
                FundingSource.OWNER_DIRECT to stringResource(R.string.source_owner_hint)
            ).forEach { (source, hint) ->
                SourceCard(source, hint, source == selected, true, Modifier.weight(1f)) { onSelect(source) }
            }
        }
        if (state.lacksCash && selected == FundingSource.CASHBOX) {
            Notice(
                stringResource(R.string.reimbursement_cash_short, balance),
                stringResource(R.string.reimbursement_switch)
            ) { onSelect(FundingSource.OWNER_DIRECT) }
        } else if (state.lacksCash && !state.touched) {
            Notice(stringResource(R.string.reimbursement_owner_suggested, balance))
        }
    }
}

@Composable
private fun Sharing(
    state: ReimbursementFormState,
    advances: List<Advance>,
    model: ReimbursementFormViewModel
) {
    val form = state.form
    SectionCard {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle(stringResource(R.string.reimbursement_sharing))
            TextButton(onClick = model::shareAutomatically) {
                Text(stringResource(R.string.reimbursement_automatic))
            }
        }
        val severalManagers = advances.creditor() == null
        advances.forEach { advance ->
            Part(
                advance,
                form.parts[advance.id],
                state.errors.parts[advance.id],
                severalManagers,
                onToggle = { model.edit { toggled(advance) } }
            ) { model.edit { withPart(advance.id, it) } }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        val amount = parsePositiveAmount(form.amount) ?: ZERO_AMOUNT
        val shared = form.shared()
        val matches = shared.compareTo(amount) == 0 && amount.signum() > 0
        val color =
            if (matches) Tones.GREEN.current.content else MaterialTheme.colorScheme.onSurface
        FlowRow(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Explanation(stringResource(R.string.reimbursement_shared))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    stringResource(
                        R.string.reimbursement_shared_of,
                        formatAmount(shared),
                        formatAmount(amount)
                    ),
                    fontWeight = FontWeight.Bold,
                    color = color
                )
                if (matches) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), color)
            }
        }
        ErrorMessage(state.errors.total)
    }
}

/** An advance, whether it is reimbursed now, and for how much. */
@Composable
private fun Part(
    advance: Advance,
    amount: String?,
    error: AppError?,
    showManager: Boolean,
    onToggle: () -> Unit,
    onChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .toggleable(amount != null, role = Role.Checkbox, onValueChange = { onToggle() })
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Checkbox(checked = amount != null, onCheckedChange = null)
                Column {
                    Text(
                        advance.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Explanation(
                        stringResource(
                            R.string.reimbursement_remaining,
                            advance.date.relativeTo(villaToday()),
                            formatAmount(advance.remaining)
                        )
                    )
                    if (showManager) Explanation(advance.managerName)
                }
            }
            if (amount != null && !isLargeText()) {
                PartField(advance, amount, error, Modifier.width(136.dp), onChange)
            }
        }
        if (amount != null && isLargeText()) {
            PartField(advance, amount, error, Modifier.fillMaxWidth(), onChange)
        }
        ErrorMessage(error)
    }
}

@Composable
private fun PartField(
    advance: Advance,
    amount: String,
    error: AppError?,
    modifier: Modifier,
    onChange: (String) -> Unit
) {
    val description = stringResource(R.string.reimbursement_part, advance.title)
    OutlinedTextField(
        value = amount,
        onValueChange = onChange,
        isError = error != null,
        singleLine = true,
        textStyle =
        MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.semantics { contentDescription = description }
    )
}
