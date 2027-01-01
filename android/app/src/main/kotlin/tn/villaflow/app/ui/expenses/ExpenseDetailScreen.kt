package tn.villaflow.app.ui.expenses

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.MoneyText
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.operations.Fact
import tn.villaflow.app.ui.operations.OperationDetailScreen
import tn.villaflow.app.ui.operations.VoidTexts
import tn.villaflow.app.ui.operations.Voided
import tn.villaflow.app.ui.stocks.quantityText

@Composable
fun ExpenseDetailScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onReceive: () -> Unit,
    model: ExpenseDetailViewModel = hiltViewModel()
) {
    val resources = LocalResources.current
    val money = LocalMoney.current
    OperationDetailScreen(
        title = stringResource(R.string.detail_title),
        editLabel = stringResource(R.string.expense_edit),
        model = model,
        texts = { it.expense.voidTexts(resources, money, withStock = it.received.isNotEmpty()) },
        isActive = { it.expense.voiding == null },
        onBack = onBack,
        onEdit = onEdit,
        rate = { it.expense.rate },
        categories = { it.categories }
    ) { details ->
        Summary(details.operation.expense, details.operation.categories)
        Received(details.operation, onReceive)
    }
}

private fun Expense.voidTexts(resources: Resources, money: MoneyText, withStock: Boolean) = VoidTexts(
    action = R.string.void_action,
    title = R.string.void_title,
    text =
    when (content.source) {
        FundingSource.CASHBOX -> resources.getString(R.string.void_text_cashbox, money.full(this.money))
        FundingSource.MANAGER_PERSONAL -> resources.getString(R.string.void_text_manager)
        FundingSource.OWNER_DIRECT -> resources.getString(R.string.void_text_owner)
    }.let { if (withStock) resources.getString(R.string.void_text_stock) + " " + it else it },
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

/** What this purchase brought into the stock, and a way to add the rest. */
@Composable
private fun Received(filed: FiledExpense, onReceive: () -> Unit) {
    if (filed.received.isEmpty() && !filed.canReceive) return
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (filed.received.isNotEmpty()) {
        Text(
            stringResource(R.string.received_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        filed.received.forEach { movement ->
            val item = filed.stock.item(movement.itemId)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    item?.name.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "+" + quantityText(movement.quantity, item?.content?.unit ?: StockUnit.UNIT),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (filed.stock.isReversed(
                            movement.id
                        )
                    ) {
                        TextDecoration.LineThrough
                    } else {
                        null
                    }
                )
            }
        }
        if (filed.received.any {
                filed.stock.isReversed(it.id)
            }
        ) {
            Explanation(stringResource(R.string.received_reversed))
        }
    }
    if (filed.canReceive) {
        VillaOutlinedButton(onClick = onReceive, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                stringResource(
                    if (filed.received.isEmpty()) R.string.received_add else R.string.received_more
                )
            )
        }
    }
}
