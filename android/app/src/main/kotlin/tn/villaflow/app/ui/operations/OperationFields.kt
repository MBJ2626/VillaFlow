package tn.villaflow.app.ui.operations

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.expenses.label
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.message
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.villaToday

/** The figure people look at first, so the largest thing on the screen. */
@Composable
fun AmountField(
    value: String,
    error: AppError?,
    takeFocus: Boolean,
    help: String? = null,
    onChange: (String) -> Unit
) {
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
        supportingText = (error?.let { stringResource(it.message) } ?: help)?.let { { Text(it) } },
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
fun SourceCard(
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
            if (selected) OutlineWidth else 1.5.dp,
            if (selected) VillaTheme.colors.ink else colors.outlineVariant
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

/** Something to know before saving, with a way out when there is one. */
@Composable
fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val tone = Tones.AMBER.current
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = tone.container, contentColor = tone.content)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (action == null) 12.dp else 4.dp
                )
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    VillaOutlinedButton(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentField(selected: PaymentMethod?, onSelect: (PaymentMethod?) -> Unit) {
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
