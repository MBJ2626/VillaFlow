package tn.villaflow.app.ui.operations

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.FieldChange
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.LocalState
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.UploadState
import tn.villaflow.app.domain.Voiding
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.SubmitState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.expenses.label as labelRes
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.label

/** The whole screen of an operation: [summary] shows what is specific to its kind. */
@Composable
fun <T> OperationDetailScreen(
    title: String,
    editLabel: String,
    model: OperationDetailViewModel<T>,
    texts: (T) -> VoidTexts,
    isActive: (T) -> Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    /** Dinars for one euro. */
    rate: (T) -> BigDecimal?,
    categories: (T) -> List<Category> = { emptyList() },
    summary: @Composable ColumnScope.(OperationDetails<T>) -> Unit
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var voiding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var viewed by remember { mutableStateOf<Receipt?>(null) }
    val details = state.details
    val active = details != null && isActive(details.operation)
    // Both need the server, and an operation it already knows.
    val canChange = active && state.online && details.local == null
    LaunchedEffect(submit.done) {
        if (submit.done) {
            voiding = false
            editing = null
        }
    }
    TitledScreen(
        title,
        onBack,
        action = {
            if (active) {
                IconButton(onClick = onEdit, enabled = canChange) {
                    Icon(painterResource(R.drawable.ic_edit), editLabel)
                }
            }
        }
    ) {
        if (state.error != null) {
            ErrorMessage(state.error)
            TextButton(onClick = model::refresh) { Text(stringResource(R.string.retry)) }
        } else if (details == null) {
            LoadingRow()
        }
        if (details != null) {
            Unchangeable(details.local, state.online, active)
            SectionCard { summary(details) }
            Receipts(details.receipts, state.pending, !active, model, onOpen = { viewed = it })
            Comments(
                details.comments,
                submit.takeUnless { voiding || editing != null } ?: SubmitState(),
                enabled = state.online && details.local == null,
                canEdit = model::canEdit,
                onEdit = {
                    model.clearError()
                    editing = it.id
                },
                onSend = model::comment
            )
            History(details.history, categories(details.operation), rate(details.operation))
            if (active) {
                VillaOutlinedButton(
                    onClick = {
                        model.clearError()
                        voiding = true
                    },
                    enabled = canChange,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(texts(details.operation).action)) }
            }
        }
    }
    if (voiding && active) {
        VoidDialog(texts(details.operation), submit, model::void) {
            voiding = false
            model.clearError()
        }
    }
    details?.comments?.firstOrNull { it.id == editing }?.let { comment ->
        EditCommentDialog(comment, submit, { model.editComment(comment.id, it) }) {
            editing = null
            model.clearError()
        }
    }
    viewed?.let { receipt ->
        ReceiptViewer(receipt.fileName, receipt.mimeType, { model.open(receipt) }) { viewed = null }
    }
}

/** Why the buttons do nothing for now. */
@Composable
private fun Unchangeable(local: LocalState?, online: Boolean, active: Boolean) {
    val reason =
        when {
            local == LocalState.WAITING -> R.string.detail_waiting
            !online -> if (active) R.string.detail_offline else R.string.detail_offline_comment
            else -> return
        }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_clock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Text(stringResource(reason), style = MaterialTheme.typography.bodyMedium)
    }
}

/** [text] says what cancelling changes, [keep] is the way out. */
data class VoidTexts(
    @param:StringRes val action: Int,
    @param:StringRes val title: Int,
    val text: String,
    @param:StringRes val keep: Int
)

@Composable
fun Voided(voiding: Voiding) {
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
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

@Composable
fun Fact(@StringRes label: Int, value: String?) {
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
    receipts: List<Receipt>,
    pending: List<PendingReceipt>,
    voided: Boolean,
    model: OperationDetailViewModel<*>,
    onOpen: (Receipt) -> Unit
) {
    SectionCard {
        SectionTitle(stringResource(R.string.detail_receipts))
        if (receipts.isEmpty() && pending.isEmpty()) {
            Explanation(
                stringResource(if (voided) R.string.detail_no_receipt_voided else R.string.detail_no_receipt)
            )
        }
        if (receipts.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                receipts.forEach { receipt ->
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
private fun Comments(
    comments: List<Comment>,
    submit: SubmitState,
    enabled: Boolean,
    canEdit: (Comment) -> Boolean,
    onEdit: (Comment) -> Unit,
    onSend: (String, () -> Unit) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf("") }
    SectionCard {
        SectionTitle(stringResource(R.string.comments_title))
        comments.forEach { comment ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(comment.body, style = MaterialTheme.typography.bodyLarge)
                    Explanation(
                        stringResource(
                            if (comment.isEdited) R.string.comment_meta_edited else R.string.comment_meta,
                            comment.authorName,
                            comment.createdAt.label()
                        )
                    )
                }
                if (enabled && canEdit(comment)) {
                    TextButton(onClick = { onEdit(comment) }) {
                        Text(stringResource(R.string.comment_edit))
                    }
                }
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
                enabled = enabled && draft.isNotBlank() && !submit.busy
            ) { Icon(painterResource(R.drawable.ic_send), stringResource(R.string.comment_send)) }
        }
        ErrorMessage(submit.error)
    }
}

@Composable
private fun History(history: List<Change>, categories: List<Category>, rate: BigDecimal?) {
    // Arrives with the first reading after the operation.
    if (history.isEmpty()) return
    SectionCard {
        SectionTitle(stringResource(R.string.history_title))
        history.forEach { change ->
            Column {
                change.sentences(categories, rate).forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                Explanation(change.at.label())
            }
        }
    }
}

/** One sentence, or one line for each field when several changed together. */
@Composable
private fun Change.sentences(categories: List<Category>, rate: BigDecimal?): List<String> {
    val changes = fields.map { it.sentence(categories, rate) }
    return when {
        action == ChangeAction.CREATE -> listOf(stringResource(R.string.history_created, actorName))
        action == ChangeAction.VOID -> listOf(stringResource(R.string.history_voided, actorName))
        changes.size == 1 -> listOf(stringResource(R.string.history_updated, changes.single(), actorName))
        else -> listOf(stringResource(R.string.history_updated_many, actorName)) + changes
    }
}

@Composable
internal fun FieldChange.sentence(categories: List<Category>, rate: BigDecimal?): String {
    if (field == OperationField.AMOUNT && old != null && new != null) {
        val money = LocalMoney.current
        return stringResource(
            R.string.history_amount,
            money.full(Money.of(BigDecimal(old), rate)),
            money.full(Money.of(BigDecimal(new), rate))
        )
    }
    val label =
        when (field) {
            OperationField.AMOUNT -> R.string.amount
            OperationField.TITLE -> R.string.title_label
            OperationField.CATEGORY -> R.string.category_label
            OperationField.DATE -> R.string.date_label
            OperationField.SOURCE -> R.string.source_label
            OperationField.SUPPLIER -> R.string.supplier_label
            OperationField.PAYMENT_METHOD -> R.string.payment_label
            OperationField.DESCRIPTION -> R.string.description_label
            OperationField.NOTE -> R.string.note_label
            OperationField.STOCK -> R.string.purchase_section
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
        OperationField.CATEGORY -> categories.firstOrNull { it.id == value }?.name
        OperationField.DATE -> LocalDate.parse(value).label()
        OperationField.SOURCE ->
            FundingSource.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?.let { stringResource(it.visual.label) }
        OperationField.PAYMENT_METHOD ->
            PaymentMethod.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?.let { stringResource(it.labelRes) }
        else -> value
    } ?: value
}

@Composable
private fun EditCommentDialog(
    comment: Comment,
    submit: SubmitState,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var body by rememberSaveable(comment.id) { mutableStateOf(comment.body) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comment_edit_title)) },
        text = {
            FormField(
                body,
                { body = it },
                stringResource(R.string.comment_label),
                capitalization = KeyboardCapitalization.Sentences,
                singleLine = false,
                error = submit.error
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(body) }, enabled = !submit.busy && body.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun VoidDialog(
    texts: VoidTexts,
    submit: SubmitState,
    onVoid: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(texts.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(texts.text)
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
                Text(stringResource(texts.action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(texts.keep)) } }
    )
}
