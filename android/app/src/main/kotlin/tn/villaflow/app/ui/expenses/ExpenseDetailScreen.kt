package tn.villaflow.app.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseField
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.UploadState
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.ui.SubmitState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.label

@Composable
fun ExpenseDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    model: ExpenseDetailViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var voiding by rememberSaveable { mutableStateOf(false) }
    var viewed by remember { mutableStateOf<Receipt?>(null) }
    LifecycleResumeEffect(Unit) {
        model.load()
        onPauseOrDispose {}
    }
    val details = state.details
    val active = details != null && details.expense.voiding == null
    TitledScreen(
        stringResource(R.string.detail_title),
        onBack,
        action = {
            if (active) {
                IconButton(onClick = onEdit) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.expense_edit))
                }
            }
        }
    ) {
        if (state.error != null) {
            ErrorMessage(state.error)
            TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
        } else if (details == null) {
            LoadingRow()
        }
        if (details != null) {
            Summary(details.expense, details.categories)
            Receipts(details, state.pending, model, onOpen = { viewed = it })
            Comments(details.comments, submit, model::comment)
            History(details.history, details.categories)
            if (active) {
                OutlinedButton(onClick = { voiding = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.void_action))
                }
            }
        }
    }
    if (voiding && active) VoidDialog(details.expense, submit, model::void) { voiding = false }
    viewed?.let { receipt ->
        ReceiptViewer(receipt.fileName, receipt.mimeType, { model.open(receipt) }) { viewed = null }
    }
}

@Composable
private fun Summary(expense: Expense, categories: List<Category>) {
    val (_, content) = expense
    val voiding = expense.voiding
    val decoration = if (voiding == null) null else TextDecoration.LineThrough
    SectionCard {
        Text(
            content.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textDecoration = decoration
        )
        Text(
            stringResource(R.string.amount_with_currency, formatAmount(content.amount)),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textDecoration = decoration
        )
        SourceBadge(content.source)
        if (voiding != null) {
            Card(
                shape = MaterialTheme.shapes.small,
                colors =
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        stringResource(R.string.voided_by, voiding.byName, voiding.at.label()),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(stringResource(R.string.void_reason_shown, voiding.reason))
                }
            }
        }
        Fact(R.string.category_label, categories.firstOrNull { it.id == content.categoryId }?.name)
        Fact(R.string.date_label, content.date.label())
        Fact(R.string.supplier_label, content.supplier)
        Fact(R.string.payment_label, content.paymentMethod?.let { stringResource(it.label) })
        Fact(R.string.description_label, content.description)
        Fact(R.string.detail_added_by, expense.authorName)
    }
}

@Composable
private fun Fact(label: Int, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Explanation(stringResource(label), Modifier.widthIn(max = 160.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun Receipts(
    details: ExpenseDetails,
    pending: List<PendingReceipt>,
    model: ExpenseDetailViewModel,
    onOpen: (Receipt) -> Unit
) {
    SectionCard {
        SectionTitle(stringResource(R.string.detail_receipts))
        if (details.receipts.isEmpty() && pending.isEmpty()) {
            val voided = details.expense.voiding != null
            Explanation(
                stringResource(if (voided) R.string.detail_no_receipt_voided else R.string.detail_no_receipt)
            )
        }
        if (details.receipts.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                details.receipts.forEach { receipt ->
                    val file by produceState<File?>(null, receipt.id) { value = model.open(receipt) }
                    ReceiptThumbnail(
                        file,
                        receipt.mimeType,
                        receipt.fileName,
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.receipt_open, receipt.fileName)
                        ) { onOpen(receipt) }
                    )
                }
            }
        }
        pending.forEach { PendingRow(it) }
        if (pending.any { it.state == UploadState.FAILED }) {
            TextButton(onClick = model::retryUploads) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
private fun PendingRow(pending: PendingReceipt) {
    val label =
        when (pending.state) {
            UploadState.WAITING -> R.string.upload_waiting
            UploadState.SENDING -> R.string.upload_sending
            UploadState.FAILED -> R.string.upload_failed
        }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            painterResource(
                if (pending.state == UploadState.FAILED) R.drawable.ic_warning else R.drawable.ic_clock
            ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column {
            Text(pending.receipt.fileName, style = MaterialTheme.typography.bodyMedium)
            Explanation(stringResource(label))
        }
    }
}

@Composable
private fun Comments(comments: List<Comment>, submit: SubmitState, onSend: (String, () -> Unit) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    SectionCard {
        SectionTitle(stringResource(R.string.comments_title))
        comments.forEach { comment ->
            Column {
                Text(comment.body, style = MaterialTheme.typography.bodyLarge)
                Explanation(
                    stringResource(R.string.comment_meta, comment.authorName, comment.createdAt.label())
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FormField(
                draft,
                { draft = it },
                stringResource(R.string.comment_label),
                Modifier.weight(1f),
                capitalization = KeyboardCapitalization.Sentences,
                singleLine = false
            )
            IconButton(
                onClick = { onSend(draft) { draft = "" } },
                enabled = draft.isNotBlank() && !submit.busy
            ) { Icon(painterResource(R.drawable.ic_send), stringResource(R.string.comment_send)) }
        }
        ErrorMessage(submit.error)
    }
}

@Composable
private fun History(history: List<Change>, categories: List<Category>) {
    SectionCard {
        SectionTitle(stringResource(R.string.history_title))
        history.forEach { change ->
            Column {
                change.sentences(categories).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Explanation(change.at.label())
            }
        }
    }
}

/** One sentence, or one line for each field when several changed together. */
@Composable
private fun Change.sentences(categories: List<Category>): List<String> {
    val changes = fields.map { it.sentence(categories) }
    return when {
        action == ChangeAction.CREATE -> listOf(stringResource(R.string.history_created, actorName))
        action == ChangeAction.VOID -> listOf(stringResource(R.string.history_voided, actorName))
        changes.size == 1 -> listOf(stringResource(R.string.history_updated, changes.single(), actorName))
        else -> listOf(stringResource(R.string.history_updated_many, actorName)) + changes
    }
}

@Composable
private fun FieldChange.sentence(categories: List<Category>): String {
    if (field == ExpenseField.AMOUNT && old != null && new != null) {
        return stringResource(
            R.string.history_amount,
            formatAmount(BigDecimal(old)),
            formatAmount(BigDecimal(new))
        )
    }
    val label =
        when (field) {
            ExpenseField.AMOUNT -> R.string.amount
            ExpenseField.TITLE -> R.string.title_label
            ExpenseField.CATEGORY -> R.string.category_label
            ExpenseField.DATE -> R.string.date_label
            ExpenseField.SOURCE -> R.string.source_label
            ExpenseField.SUPPLIER -> R.string.supplier_label
            ExpenseField.PAYMENT_METHOD -> R.string.payment_label
            ExpenseField.DESCRIPTION -> R.string.description_label
        }
    return stringResource(
        R.string.history_changed,
        stringResource(label),
        shown(new, categories),
        shown(old, categories)
    )
}

@Composable
private fun FieldChange.shown(value: String?, categories: List<Category>): String {
    if (value == null) return stringResource(R.string.history_empty_value)
    return when (field) {
        ExpenseField.CATEGORY -> categories.firstOrNull { it.id == value }?.name
        ExpenseField.DATE -> LocalDate.parse(value).label()
        ExpenseField.SOURCE ->
            FundingSource.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?.let { stringResource(it.visual.label) }
        ExpenseField.PAYMENT_METHOD ->
            PaymentMethod.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?.let { stringResource(it.label) }
        else -> value
    } ?: value
}

@Composable
private fun VoidDialog(
    expense: Expense,
    submit: SubmitState,
    onVoid: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.void_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when (expense.content.source) {
                        FundingSource.CASHBOX ->
                            stringResource(R.string.void_text_cashbox, formatAmount(expense.content.amount))
                        FundingSource.MANAGER_PERSONAL -> stringResource(R.string.void_text_manager)
                        FundingSource.OWNER_DIRECT -> stringResource(R.string.void_text_owner)
                    }
                )
                FormField(
                    reason,
                    { reason = it },
                    stringResource(R.string.void_reason),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = submit.error
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onVoid(reason) }, enabled = !submit.busy) {
                Text(stringResource(R.string.void_action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.void_keep)) } }
    )
}
