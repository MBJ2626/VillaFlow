package tn.villaflow.app.ui.preparation

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaOutlinedButton

/**
 * A short form: the check-in is the only thing required. [onSaved] gets the id of a preparation just
 * started, null after a change.
 */
@Composable
fun PrepFormScreen(
    onClose: () -> Unit,
    onSaved: (String?) -> Unit,
    model: PrepFormViewModel = hiltViewModel()
) {
    val form by model.form.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onSaved(model.startedId) }
    // The same title the server gives a preparation saved without one.
    val defaultTitle = stringResource(R.string.prep_default_title)
    LaunchedEffect(form != null) { if (form != null) model.prefill(defaultTitle) }
    TitledScreen(
        stringResource(if (model.isNew) R.string.prep_new_title else R.string.prep_edit_title),
        onClose,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.cancel
    ) {
        val current = form ?: return@TitledScreen LoadingRow()
        if (model.isNew) Explanation(stringResource(R.string.prep_new_help))
        DateField(
            R.string.prep_field_checkin,
            current.checkinDate,
            model.today,
            submit.error.takeIf { it.isDateError }
        ) { date -> model.edit { it.copy(checkinDate = date) } }
        TimeField(R.string.prep_field_time, R.string.prep_field_time_clear, current.checkinTime, 15) { time ->
            model.edit { it.copy(checkinTime = time) }
        }
        // Optional: it tells when the villa is free again, never a deadline for the tasks.
        DateField(
            R.string.prep_field_checkout,
            current.checkoutDate,
            current.checkinDate ?: model.today,
            submit.error.takeIf { it.isCheckoutError },
            clearLabel = R.string.prep_field_checkout_clear,
            onClear = { model.edit { it.copy(checkoutDate = null, checkoutTime = null) } }
        ) { date -> model.edit { it.copy(checkoutDate = date) } }
        TimeField(
            R.string.prep_field_checkout_time,
            R.string.prep_field_checkout_time_clear,
            current.checkoutTime,
            11
        ) { time -> model.edit { it.copy(checkoutTime = time) } }
        FormField(
            current.title,
            { text -> model.edit { it.copy(title = text) } },
            stringResource(R.string.prep_field_title),
            capitalization = KeyboardCapitalization.Sentences,
            help = stringResource(R.string.prep_field_title_help)
        )
        FormField(
            current.note,
            { text -> model.edit { it.copy(note = text) } },
            stringResource(R.string.prep_field_note),
            capitalization = KeyboardCapitalization.Sentences,
            singleLine = false
        )
        ErrorMessage(submit.error.takeUnless { it.isDateError || it.isCheckoutError })
        PrimaryButton(
            stringResource(if (model.isNew) R.string.prep_start else R.string.save),
            model::save,
            busy = submit.busy
        )
    }
}

private val AppError?.isDateError: Boolean
    get() = this == AppError.CHECKIN_DATE_REQUIRED || this == AppError.CHECKIN_DATE_PAST

private val AppError?.isCheckoutError: Boolean
    get() = this == AppError.CHECKOUT_DATE_REQUIRED || this == AppError.CHECKOUT_BEFORE_CHECKIN

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    @StringRes label: Int,
    date: LocalDate?,
    today: LocalDate,
    error: AppError?,
    @StringRes clearLabel: Int? = null,
    onClear: (() -> Unit)? = null,
    onChange: (LocalDate) -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PickerButton(
            R.drawable.ic_calendar,
            stringResource(label),
            date?.longDay()
                ?: stringResource(
                    if (onClear ==
                        null
                    ) {
                        R.string.prep_field_choose
                    } else {
                        R.string.prep_field_optional
                    }
                ),
            modifier = Modifier.weight(1f),
            isError = error != null
        ) { choosing = true }
        if (date != null && onClear != null && clearLabel != null) {
            IconButton(onClick = onClear) {
                Icon(painterResource(R.drawable.ic_close), stringResource(clearLabel))
            }
        }
    }
    ErrorMessage(error)
    if (choosing) {
        // The picker counts in UTC days. Past days cannot be picked.
        val first = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today).atStartOfDay(
                ZoneOffset.UTC
            ).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= first

                override fun isSelectableYear(year: Int) = year >= today.year
            }
        )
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
private fun TimeField(
    @StringRes label: Int,
    @StringRes clearLabel: Int,
    time: LocalTime?,
    defaultHour: Int,
    onChange: (LocalTime?) -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PickerButton(
            R.drawable.ic_clock,
            stringResource(label),
            time?.hourText() ?: stringResource(R.string.prep_field_optional),
            modifier = Modifier.weight(1f)
        ) { choosing = true }
        if (time != null) {
            IconButton(onClick = { onChange(null) }) {
                Icon(painterResource(R.drawable.ic_close), stringResource(clearLabel))
            }
        }
    }
    if (choosing) {
        val picker = rememberTimePickerState(time?.hour ?: defaultHour, time?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(label)) },
            text = { TimePicker(picker) },
            confirmButton = {
                TextButton(onClick = {
                    onChange(LocalTime.of(picker.hour, picker.minute))
                    choosing = false
                }) { Text(stringResource(R.string.date_choose)) }
            },
            dismissButton = {
                TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun PickerButton(
    icon: Int,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    VillaOutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        border = if (isError) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.error)
        } else {
            ButtonDefaults.outlinedButtonBorder(true)
        }
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
            Text(label)
            Text(
                value,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            )
        }
    }
}
