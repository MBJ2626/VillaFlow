package tn.villaflow.app.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.PurchaseLine
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.TitleSuggestion
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.titleSuggestions
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.message
import tn.villaflow.app.ui.operations.AmountField
import tn.villaflow.app.ui.operations.DateField
import tn.villaflow.app.ui.operations.Notice
import tn.villaflow.app.ui.operations.OperationFormScreen
import tn.villaflow.app.ui.operations.PaymentField
import tn.villaflow.app.ui.operations.ReceiptPicker
import tn.villaflow.app.ui.operations.SourceCard
import tn.villaflow.app.ui.stocks.PurchaseLinesEditor
import tn.villaflow.app.ui.stocks.quantityText

private const val SUGGESTIONS = 4

@Composable
fun ExpenseFormScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    model: ExpenseFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    OperationFormScreen(
        title = stringResource(if (state.isNew) R.string.expense_new else R.string.expense_edit),
        submitLabel = stringResource(if (state.isNew) R.string.expense_submit else R.string.save),
        // An edited expense must be read before it can be shown.
        ready = state.isNew || state.original != null,
        touched = state.touched,
        loadError = state.loadError,
        submit = submit,
        onLoad = model::load,
        onSubmit = model::submit,
        onDiscard = model::discard,
        onClose = onClose,
        onSaved = onSaved,
        sent = state.sent,
        explained = submit.error == AppError.INSUFFICIENT_CASH && state.lacksCash
    ) { Fields(state, model) }
}

@Composable
private fun Fields(state: ExpenseFormState, model: ExpenseFormViewModel) {
    val form = state.form
    val choices = state.choices
    ReceiptPicker(form.receipts, model.drafts)
    AmountField(
        form.amount,
        state.fieldErrors[OperationField.AMOUNT],
        takeFocus = state.isNew && !state.touched
    ) {
        model.edit { copy(amount = it) }
    }
    SourceChoice(form.source, choices) { model.edit { copy(source = it) } }
    if (state.lacksCash && choices != null) {
        Notice(
            stringResource(R.string.cash_short, formatAmount(choices.cashBalance)),
            stringResource(R.string.cash_short_switch).takeIf { choices.hasManager }
        ) { model.edit { copy(source = FundingSource.MANAGER_PERSONAL) } }
    }
    TitleField(
        value = form.title,
        titles = choices?.titles?.keys?.toList().orEmpty(),
        stock = choices?.stock,
        error = state.fieldErrors[OperationField.TITLE],
        onTitle = model::useTitle,
        onProduct = model::useProduct
    ) { model.edit { copy(title = it) } }
    CategoryField(
        choices?.categories.orEmpty(),
        form.categoryId,
        state.fieldErrors[OperationField.CATEGORY]
    ) { model.edit { copy(categoryId = it) } }
    DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
    val stock = choices?.stock
    if (state.isNew && stock != null && (form.stock.isNotEmpty() || stock.items.any { !it.isArchived })) {
        StockSection(form, stock, state.fieldErrors[OperationField.STOCK]) { model.edit { copy(stock = it) } }
    }
    OptionalFields(form, choices?.suppliers.orEmpty(), model::edit)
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

/**
 * The title, with a menu that completes it as soon as a letter is typed: stock products first, then
 * earlier titles. Before the first letter, recent titles stay one tap away below the field.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TitleField(
    value: String,
    titles: List<String>,
    stock: StockData?,
    error: AppError?,
    onTitle: (String) -> Unit,
    onProduct: (String) -> Unit,
    onChange: (String) -> Unit
) {
    // One field whatever is typed, so the keyboard stays open at the first letter.
    val offered = remember(value, titles, stock) { titleSuggestions(value, stock?.items.orEmpty(), titles) }
    var focused by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val expanded = focused && !dismissed && offered.isNotEmpty()
    Column {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { dismissed = !it }) {
            FormField(
                value,
                {
                    dismissed = false
                    onChange(it)
                },
                stringResource(R.string.title_label),
                modifier =
                Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    .onFocusChanged { focused = it.isFocused },
                capitalization = KeyboardCapitalization.Sentences,
                error = error
            )
            // Not focusable: the keyboard stays open while the menu shows.
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { dismissed = true },
                properties = PopupProperties(focusable = false),
                modifier = Modifier.exposedDropdownSize()
            ) {
                offered.forEach { suggestion ->
                    when (suggestion) {
                        is TitleSuggestion.Product -> {
                            val item = suggestion.item
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(item.name)
                                        Text(
                                            stringResource(
                                                R.string.stock_in_stock_now,
                                                quantityText(
                                                    stock?.quantity(item.id) ?: BigDecimal.ZERO,
                                                    item.content.unit
                                                )
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_cart), contentDescription = null)
                                },
                                onClick = {
                                    dismissed = true
                                    onProduct(item.id)
                                }
                            )
                        }
                        is TitleSuggestion.Past ->
                            DropdownMenuItem(
                                text = { Text(suggestion.title) },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_history), contentDescription = null)
                                },
                                onClick = {
                                    dismissed = true
                                    onTitle(suggestion.title)
                                }
                            )
                    }
                }
            }
        }
        if (value.isBlank() && titles.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                titles.take(SUGGESTIONS).forEach {
                    SuggestionChip(onClick = { onTitle(it) }, label = { Text(it) })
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

/** A purchase of consumables brings its products in; the expense alone counts the money. */
@Composable
private fun StockSection(
    form: ExpenseForm,
    stock: StockData,
    error: AppError?,
    onChange: (List<PurchaseLine>) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.purchase_section),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (form.stock.isEmpty()) Explanation(stringResource(R.string.purchase_section_help))
        PurchaseLinesEditor(form.stock, stock, error, onChange)
        if (form.settles.isNotEmpty()) {
            Explanation(
                stringResource(
                    R.string.shopping_settles,
                    form.settles.joinToString(", ") {
                        it.label
                    }
                )
            )
        }
    }
}
