package tn.villaflow.app.ui.reports

import android.content.res.Resources
import androidx.annotation.StringRes
import tn.villaflow.app.R
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.Period
import tn.villaflow.app.domain.ReportFilter
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.authors
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.label

/** "Novembre 2026", or "1 oct. 2026 au 31 déc. 2026". */
fun Period.label(resources: Resources): String = month?.label()?.replaceFirstChar(Char::uppercase)
    ?: resources.getString(R.string.report_from_to, from.label(), to.label())

@get:StringRes
val OperationType.label: Int
    get() =
        when (this) {
            OperationType.EXPENSE -> R.string.report_type_expenses
            OperationType.CASHBOX_TRANSACTION -> R.string.report_type_movements
            OperationType.REIMBURSEMENT -> R.string.report_type_reimbursements
        }

/** What the report leaves out, for someone who only sees the file. */
fun ReportFilter.words(resources: Resources, data: VillaData): List<String> = listOfNotNull(
    categoryId?.let { id -> data.categories.firstOrNull { it.id == id }?.name },
    source?.let { resources.getString(it.visual.label) },
    authorId?.let { id -> data.authors().firstOrNull { it.first == id }?.second },
    type?.let { resources.getString(it.label) },
    resources.getString(R.string.report_with_voided).takeIf { includeVoided }
)
