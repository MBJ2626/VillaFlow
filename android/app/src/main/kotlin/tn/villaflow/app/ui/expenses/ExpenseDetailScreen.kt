package tn.villaflow.app.ui.expenses

import android.content.res.Resources
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.MoneyText
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.operations.Fact
import tn.villaflow.app.ui.operations.OperationDetailScreen
import tn.villaflow.app.ui.operations.VoidTexts
import tn.villaflow.app.ui.operations.Voided

@Composable
fun ExpenseDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    model: ExpenseDetailViewModel = hiltViewModel()
) {
    val resources = LocalResources.current
    val money = LocalMoney.current
    OperationDetailScreen(
        title = stringResource(R.string.detail_title),
        editLabel = stringResource(R.string.expense_edit),
        model = model,
        texts = { it.expense.voidTexts(resources, money) },
        isActive = { it.expense.voiding == null },
        onBack = onBack,
        onEdit = onEdit,
        rate = { it.expense.rate },
        categories = { it.categories }
    ) { details -> Summary(details.operation.expense, details.operation.categories) }
}

private fun Expense.voidTexts(resources: Resources, money: MoneyText) = VoidTexts(
    action = R.string.void_action,
    title = R.string.void_title,
    text =
    when (content.source) {
        FundingSource.CASHBOX -> resources.getString(R.string.void_text_cashbox, money.full(this.money))
        FundingSource.MANAGER_PERSONAL -> resources.getString(R.string.void_text_manager)
        FundingSource.OWNER_DIRECT -> resources.getString(R.string.void_text_owner)
    },
    keep = R.string.void_keep
)

@Composable
private fun Summary(expense: Expense, categories: List<Category>) {
    val (_, content) = expense
    val voiding = expense.voiding
    val money = LocalMoney.current
    val decoration = if (voiding == null) null else TextDecoration.LineThrough
    Text(
        content.title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textDecoration = decoration
    )
    Text(
        money.full(expense.money),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textDecoration = decoration
    )
    money.original(expense.money, expense.rate)?.let { Explanation(it) }
    SourceBadge(content.source)
    if (voiding != null) Voided(voiding)
    Fact(R.string.category_label, categories.firstOrNull { it.id == content.categoryId }?.name)
    Fact(R.string.date_label, content.date.label())
    Fact(R.string.supplier_label, content.supplier)
    Fact(R.string.payment_label, content.paymentMethod?.let { stringResource(it.label) })
    Fact(R.string.description_label, content.description)
    Fact(R.string.detail_added_by, expense.authorName)
}
