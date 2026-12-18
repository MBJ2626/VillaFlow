package tn.villaflow.app.ui.stocks

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.StockReceptionField
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.operations.DateField

/** The products of an expense already entered. The money is already counted. */
@Composable
fun StockReceptionScreen(
    onClose: () -> Unit,
    onSaved: (sent: Boolean) -> Unit,
    model: StockReceptionViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    LaunchedEffect(submit.done) { if (submit.done) onSaved(state.sent) }
    val form = state.form
    TitledScreen(
        stringResource(R.string.reception_title),
        onClose,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.cancel
    ) {
        if (form == null) {
            if (state.loadError != null) ErrorMessage(state.loadError) else LoadingRow()
            return@TitledScreen
        }
        val errors = state.fieldErrors
        SectionCard(spacing = 4.dp) {
            Text(
                stringResource(R.string.reception_for, form.expenseTitle),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Explanation(stringResource(R.string.reception_help))
        }
        PurchaseLinesEditor(form.lines, state.stock, errors[StockReceptionField.LINES]) {
            model.edit { copy(lines = it) }
        }
        DateField(LocalDate.parse(form.date)) { model.edit { copy(date = it.toString()) } }
        ErrorMessage(errors[StockReceptionField.DATE])
        ErrorMessage(submit.error)
        PrimaryButton(stringResource(R.string.save), model::save, busy = submit.busy)
    }
}
