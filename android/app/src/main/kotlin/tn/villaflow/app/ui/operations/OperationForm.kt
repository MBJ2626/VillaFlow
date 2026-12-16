package tn.villaflow.app.ui.operations

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.ui.SubmitState
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.TitledScreen

/**
 * The frame of a form: loading, refusals, the button, and a question before losing what was typed.
 * [explained] hides a refusal that the fields already explain.
 */
@Composable
fun OperationFormScreen(
    title: String,
    submitLabel: String,
    ready: Boolean,
    touched: Boolean,
    loadError: AppError?,
    submit: SubmitState,
    onLoad: () -> Unit,
    onSubmit: () -> Unit,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    sent: Boolean,
    explained: Boolean = false,
    canSubmit: Boolean = true,
    fields: @Composable ColumnScope.() -> Unit
) {
    var leaving by rememberSaveable { mutableStateOf(false) }
    val leave = {
        when {
            submit.busy || submit.done -> Unit
            touched -> leaving = true
            else -> onClose()
        }
    }
    BackHandler(enabled = touched || submit.busy, onBack = leave)
    LaunchedEffect(submit.done) { if (submit.done) onSaved(sent) }

    TitledScreen(title, onBack = leave, backIcon = R.drawable.ic_close, backLabel = R.string.close) {
        if (loadError != null) {
            ErrorMessage(loadError)
            if (loadError != AppError.ALREADY_VOIDED) {
                TextButton(onClick = onLoad) { Text(stringResource(R.string.retry)) }
            }
        }
        if (ready) {
            fields()
            if (!explained) ErrorMessage(submit.error)
            if (canSubmit) PrimaryButton(submitLabel, onClick = onSubmit, busy = submit.busy)
        } else if (loadError == null) {
            LoadingRow()
        }
    }
    if (leaving) {
        ConfirmDialog(
            title = stringResource(R.string.leave_title),
            text = stringResource(R.string.leave_text),
            confirm = stringResource(R.string.leave_confirm),
            dismiss = stringResource(R.string.leave_stay),
            onConfirm = {
                onDiscard()
                onClose()
            },
            onDismiss = { leaving = false }
        )
    }
}
