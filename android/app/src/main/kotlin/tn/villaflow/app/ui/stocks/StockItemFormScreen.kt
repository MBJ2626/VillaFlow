package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.StockField
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.message

/** Spec Stocks section 5. The quantity is typed only once, at creation: after that, movements move it. */
@Composable
fun StockItemFormScreen(
    onClose: () -> Unit,
    onSaved: (isNew: Boolean) -> Unit,
    model: StockItemFormViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onSaved(state.isNew) }
    TitledScreen(
        stringResource(if (state.isNew) R.string.stock_new else R.string.stock_edit),
        onClose,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.cancel
    ) {
        if (!state.loaded) {
            LoadingRow()
            return@TitledScreen
        }
        val form = state.form
        val errors = state.fieldErrors
        FormField(
            form.name,
            { model.edit { copy(name = it) } },
            stringResource(R.string.stock_name),
            capitalization = KeyboardCapitalization.Sentences,
            error = errors[StockField.NAME]
        )
        Choice(
            label = stringResource(R.string.stock_category),
            selected = state.categories.firstOrNull { it.id == form.categoryId }?.name.orEmpty(),
            options = state.categories.map { it.id to it.name },
            error = errors[StockField.CATEGORY]
        ) { id -> model.edit { copy(categoryId = id) } }
        Choice(
            label = stringResource(R.string.stock_unit),
            selected = stringResource(form.unit.label),
            options = StockUnit.entries.map { it.name to stringResource(it.label) },
            help = stringResource(R.string.stock_unit_locked).takeIf { state.unitLocked },
            enabled = !state.unitLocked
        ) { name -> model.edit { copy(unit = StockUnit.valueOf(name)) } }
        val keyboard = if (form.unit.allowsDecimals) KeyboardType.Decimal else KeyboardType.Number
        if (state.isNew) {
            FormField(
                form.quantity,
                { model.edit { copy(quantity = it) } },
                stringResource(R.string.stock_quantity_now),
                keyboardType = keyboard,
                help = stringResource(R.string.stock_quantity_help),
                error = errors[StockField.QUANTITY]
            )
        }
        FormField(
            form.minimum,
            { model.edit { copy(minimum = it) } },
            stringResource(R.string.stock_minimum),
            keyboardType = keyboard,
            help = stringResource(R.string.stock_minimum_help),
            error = errors[StockField.MINIMUM]
        )
        FormField(
            form.target,
            { model.edit { copy(target = it) } },
            stringResource(R.string.stock_target_optional),
            keyboardType = keyboard,
            help = stringResource(R.string.stock_target_help),
            error = errors[StockField.TARGET]
        )
        FormField(
            form.location,
            { model.edit { copy(location = it) } },
            stringResource(R.string.stock_location_optional),
            capitalization = KeyboardCapitalization.Sentences,
            help = stringResource(R.string.stock_location_help)
        )
        FormField(
            form.brand,
            { model.edit { copy(brand = it) } },
            stringResource(R.string.stock_brand_optional),
            capitalization = KeyboardCapitalization.Sentences
        )
        FormField(
            form.notes,
            { model.edit { copy(notes = it) } },
            stringResource(R.string.stock_notes_optional),
            capitalization = KeyboardCapitalization.Sentences,
            singleLine = false
        )
        ErrorMessage(submit.error)
        PrimaryButton(
            stringResource(if (state.isNew) R.string.stocks_add else R.string.save),
            model::save,
            busy = submit.busy
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    error: AppError? = null,
    help: String? = null,
    enabled: Boolean = true,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open && enabled, onExpandedChange = { if (enabled) open = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), contentDescription = null) },
            isError = error != null,
            supportingText = (error?.let { stringResource(it.message) } ?: help)?.let { { Text(it) } },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(key)
                        open = false
                    }
                )
            }
        }
    }
}
