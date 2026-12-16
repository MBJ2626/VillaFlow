package tn.villaflow.app.ui.expenses

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.ExpenseField
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.message
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.villaToday

private const val SUGGESTIONS = 4

@Composable
fun ExpenseFormScreen(
    onClose: () -> Unit,
    onSaved: () -> Unit,
    model: ExpenseFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var leaving by rememberSaveable { mutableStateOf(false) }
    val leave = {
        when {
            submit.busy || submit.done -> Unit
            state.touched -> leaving = true
            else -> onClose()
        }
    }
    BackHandler(enabled = state.touched || submit.busy, onBack = leave)
    LaunchedEffect(submit.done) { if (submit.done) onSaved() }

    TitledScreen(
        title = stringResource(if (state.isNew) R.string.expense_new else R.string.expense_edit),
        onBack = leave,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.close
    ) {
        if (state.loadError != null) {
            ErrorMessage(state.loadError)
            if (state.loadError != AppError.ALREADY_VOIDED) {
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
            }
        }
        // An edited expense must be read before it can be shown.
        if (!state.isNew && state.original == null) {
            if (state.loadError == null) LoadingRow()
        } else {
            Fields(state, model)
            if (submit.error != AppError.INSUFFICIENT_CASH || !state.lacksCash) ErrorMessage(submit.error)
            PrimaryButton(
                stringResource(if (state.isNew) R.string.expense_submit else R.string.save),
                onClick = model::submit,
                busy = submit.busy
            )
        }
    }
    if (leaving) {
        ConfirmDialog(
            title = stringResource(R.string.leave_title),
            text = stringResource(R.string.leave_text),
            confirm = stringResource(R.string.leave_confirm),
            dismiss = stringResource(R.string.leave_stay),
            onConfirm = {
                model.discard()
                onClose()
            },
            onDismiss = { leaving = false }
        )
    }
}

@Composable
private fun Fields(state: ExpenseFormState, model: ExpenseFormViewModel) {
    val form = state.form
    val choices = state.choices
    ReceiptPicker(
        receipts = form.receipts,
        importing = state.importing,
        error = state.receiptError,
        fileOf = model::fileOf,
        newPhoto = model::newPhoto,
        onNoCamera = model::noCamera,
        onAdd = model::addReceipts,
        onRemove = model::removeReceipt
    )
    AmountField(
        form.amount,
        state.fieldErrors[ExpenseField.AMOUNT],
        takeFocus = state.isNew && !state.touched
    ) {
        model.edit { copy(amount = it) }
    }
    SourceChoice(form.source, choices) { model.edit { copy(source = it) } }
    if (state.lacksCash && choices != null) {
        CashShortage(
            formatAmount(choices.cashBalance),
            onSwitch =
            { model.edit { copy(source = FundingSource.MANAGER_PERSONAL) } }.takeIf { choices.hasManager }
        )
    }
    SuggestedField(
        value = form.title,
        label = stringResource(R.string.title_label),
        suggestions = choices?.titles?.keys?.toList().orEmpty(),
        error = state.fieldErrors[ExpenseField.TITLE],
        onSuggestion = model::useTitle
    ) { model.edit { copy(title = it) } }
    CategoryField(
        choices?.categories.orEmpty(),
        form.categoryId,
        state.fieldErrors[ExpenseField.CATEGORY]
    ) { model.edit { copy(categoryId = it) } }
    DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
    OptionalFields(form, choices?.suppliers.orEmpty(), model::edit)
}

/** The figure people look at first, so the largest thing on the screen. */
@Composable
private fun AmountField(value: String, error: AppError?, takeFocus: Boolean, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus) focus.requestFocus() }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.amount)) },
        suffix = {
            Text(
                stringResource(R.string.currency),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp)
            )
        },
        textStyle =
        MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it.message)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        shape = MaterialTheme.shapes.medium,
        colors =
        OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            errorContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

@Composable
private fun SourceChoice(selected: FundingSource, choices: FormChoices?, onSelect: (FundingSource) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.source_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FundingSource.entries.forEach { source ->
                val enabled = source != FundingSource.MANAGER_PERSONAL || choices?.hasManager != false
                val hint =
                    when (source) {
                        FundingSource.CASHBOX ->
                            choices?.let {
                                stringResource(R.string.source_cashbox_hint, formatAmount(it.cashBalance))
                            }.orEmpty()
                        FundingSource.MANAGER_PERSONAL ->
                            stringResource(
                                if (enabled) R.string.source_manager_hint else R.string.source_manager_none
                            )
                        FundingSource.OWNER_DIRECT -> stringResource(R.string.source_owner_hint)
                    }
                SourceCard(source, hint, source == selected, enabled, Modifier.weight(1f)) {
                    onSelect(source)
                }
            }
        }
    }
}

@Composable
private fun SourceCard(
    source: FundingSource,
    hint: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val tone = source.visual.tone.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier =
        modifier
            .fillMaxHeight()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) tone.container else colors.surfaceContainerLowest,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) tone.content else colors.outlineVariant
        )
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painterResource(source.visual.icon),
                contentDescription = null,
                tint = if (enabled) tone.content else colors.outline,
                modifier = Modifier.size(24.dp)
            )
            Text(
                stringResource(source.visual.label),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = if (enabled) colors.onSurface else colors.onSurfaceVariant
            )
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CashShortage(balance: String, onSwitch: (() -> Unit)?) {
    val tone = Tones.AMBER.current
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = tone.container, contentColor = tone.content)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.cash_short, balance), style = MaterialTheme.typography.bodyMedium)
            if (onSwitch != null) {
                TextButton(onClick = onSwitch) { Text(stringResource(R.string.cash_short_switch)) }
            }
        }
    }
}

/** A text field with past values one tap away. */
@Composable
private fun SuggestedField(
    value: String,
    label: String,
    suggestions: List<String>,
    error: AppError? = null,
    onSuggestion: ((String) -> Unit)? = null,
    onChange: (String) -> Unit
) {
    val offered =
        suggestions.filter { it.contains(value.trim(), ignoreCase = true) && it != value }.take(SUGGESTIONS)
    Column {
        FormField(value, onChange, label, capitalization = KeyboardCapitalization.Sentences, error = error)
        if (offered.isNotEmpty() && suggestions.none { it == value }) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                offered.forEach {
                    SuggestionChip(onClick = { (onSuggestion ?: onChange)(it) }, label = { Text(it) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryField(
    categories: List<Category>,
    selectedId: String?,
    error: AppError?,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val selected = categories.firstOrNull { it.id == selectedId }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = selected?.name.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.category_label)) },
            leadingIcon = selected?.let {
                { Icon(painterResource(it.visual.icon), contentDescription = null) }
            },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null) },
            isError = error != null,
            supportingText = error?.let { { Text(stringResource(it.message)) } },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.name) },
                    leadingIcon = { CategoryTile(category.visual, size = 32.dp) },
                    onClick = {
                        onSelect(category.id)
                        open = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(
        onClick = { choosing = true },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, Modifier.size(20.dp))
        Text(stringResource(R.string.date_label), modifier = Modifier.padding(start = 12.dp))
        Text(
            date.relativeTo(villaToday()),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
    if (choosing) {
        // The picker counts in UTC days.
        val picker =
            rememberDatePickerState(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { choosing = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    choosing = false
                }) { Text(stringResource(R.string.date_choose)) }
            },
            dismissButton = {
                TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) }
            }
        ) { DatePicker(picker) }
    }
}

@Composable
private fun OptionalFields(
    form: ExpenseForm,
    suppliers: List<String>,
    onEdit: (ExpenseForm.() -> ExpenseForm) -> Unit
) {
    val filled = form.supplier.isNotBlank() || form.paymentMethod != null || form.description.isNotBlank()
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open && !filled) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = true }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.details_label), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.details_optional),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null)
        }
        return
    }
    // Once open, clearing the last field must not fold the section under the keyboard.
    LaunchedEffect(Unit) { open = true }
    SuggestedField(form.supplier, stringResource(R.string.supplier_label), suppliers) {
        onEdit { copy(supplier = it) }
    }
    PaymentField(form.paymentMethod) { onEdit { copy(paymentMethod = it) } }
    FormField(
        value = form.description,
        onValueChange = { onEdit { copy(description = it) } },
        label = stringResource(R.string.description_label),
        capitalization = KeyboardCapitalization.Sentences,
        singleLine = false
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentField(selected: PaymentMethod?, onSelect: (PaymentMethod?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.payment_none)
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = selected?.let { stringResource(it.label) } ?: none,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.payment_label)) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(null) + PaymentMethod.entries).forEach { method ->
                DropdownMenuItem(
                    text = { Text(method?.let { stringResource(it.label) } ?: none) },
                    onClick = {
                        onSelect(method)
                        open = false
                    }
                )
            }
        }
    }
}
