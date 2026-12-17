package tn.villaflow.app.ui.advances

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import tn.villaflow.app.R
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.Money
import tn.villaflow.app.domain.Reimbursement
import tn.villaflow.app.domain.ReimbursementPart
import tn.villaflow.app.domain.Voiding
import tn.villaflow.app.domain.voiding
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.expenses.SourceBadge
import tn.villaflow.app.ui.expenses.label
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.operations.Fact
import tn.villaflow.app.ui.operations.OperationDetailScreen
import tn.villaflow.app.ui.operations.VoidTexts
import tn.villaflow.app.ui.operations.Voided

@Composable
fun ReimbursementDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenExpense: (String) -> Unit,
    model: ReimbursementDetailViewModel = hiltViewModel()
) {
    val resources = LocalResources.current
    val money = LocalMoney.current
    OperationDetailScreen(
        title = stringResource(R.string.reimbursement_title),
        editLabel = stringResource(R.string.reimbursement_edit),
        model = model,
        texts = { reimbursement ->
            val content = reimbursement.content
            VoidTexts(
                R.string.reimbursement_void_action,
                R.string.reimbursement_void_title,
                if (content.source == FundingSource.CASHBOX) {
                    resources.getString(
                        R.string.reimbursement_void_cashbox,
                        money.full(reimbursement.money)
                    )
                } else {
                    resources.getString(R.string.reimbursement_void_owner)
                },
                R.string.reimbursement_void_keep
            )
        },
        isActive = { it.voidReason == null },
        onBack = onBack,
        onEdit = onEdit,
        rate = { it.rate }
    ) { details -> Summary(details.operation, details.history.voiding(), onOpenExpense) }
}

@Composable
private fun Summary(reimbursement: Reimbursement, voiding: Voiding?, onOpenExpense: (String) -> Unit) {
    val content = reimbursement.content
    val money = LocalMoney.current
    val decoration = if (reimbursement.voidReason == null) null else TextDecoration.LineThrough
    Text(
        money.full(reimbursement.money),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textDecoration = decoration
    )
    money.original(reimbursement.money, reimbursement.rate)?.let { Explanation(it) }
    SourceBadge(content.source)
    if (voiding != null) Voided(voiding)
    Fact(R.string.date_label, content.date.label())
    Fact(R.string.payment_label, content.paymentMethod?.let { stringResource(it.label) })
    Fact(R.string.note_label, content.note)
    Fact(R.string.entered_by, reimbursement.authorName)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle(stringResource(R.string.reimbursement_parts))
    reimbursement.parts.forEach { part ->
        Part(part, money.short(Money.of(part.amount, reimbursement.rate)), decoration) {
            onOpenExpense(part.expenseId)
        }
    }
}

@Composable
private fun Part(part: ReimbursementPart, amount: String, decoration: TextDecoration?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(part.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(amount, fontWeight = FontWeight.SemiBold, textDecoration = decoration)
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
