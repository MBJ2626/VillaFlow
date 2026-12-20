package tn.villaflow.app.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.ChangeAction
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.HistoryEntry
import tn.villaflow.app.domain.JournalEntry
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.StockChangeAction
import tn.villaflow.app.domain.StockJournalEntry
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.StockReason
import tn.villaflow.app.ui.LocalMoney
import tn.villaflow.app.ui.cash.title
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.day
import tn.villaflow.app.ui.expenses.SearchField
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.operations.sentence
import tn.villaflow.app.ui.preparation.PrepHistoryRow
import tn.villaflow.app.ui.relativeTo
import tn.villaflow.app.ui.signed
import tn.villaflow.app.ui.stocks.label
import tn.villaflow.app.ui.stocks.quantityText
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.time

private val actions =
    listOf(
        null to R.string.journal_all,
        ChangeAction.CREATE to R.string.journal_created,
        ChangeAction.UPDATE to R.string.journal_updated,
        ChangeAction.VOID to R.string.journal_voided
    )

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpen: (ListedOperation) -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenExpense: (String) -> Unit,
    onOpenShopping: () -> Unit,
    onOpenPreparation: (String) -> Unit,
    model: HistoryViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        model.onShown()
        onPauseOrDispose {}
    }
    val days = remember(state.entries) { state.entries.groupBy { it.at.day() }.toList() }
    val search: @Composable () -> Unit = { SearchField(state.query, model::search) }
    RefreshableScreen(
        stringResource(R.string.history_title),
        reading,
        model::refresh,
        search = search.takeIf { searching },
        onBack = onBack,
        actions = {
            IconButton(onClick = {
                if (searching) model.search("")
                searching = !searching
            }) {
                Icon(
                    painterResource(if (searching) R.drawable.ic_close else R.drawable.ic_search),
                    stringResource(if (searching) R.string.list_search_close else R.string.list_search)
                )
            }
        }
    ) {
        item(key = "filters") { Filters(state.action, model::show) }
        if (days.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    R.drawable.ic_history,
                    stringResource(
                        if (state.isFiltered) R.string.journal_no_match else R.string.journal_empty
                    )
                )
            }
        }
        days.forEach { (day, entries) ->
            item(key = day.toString()) {
                Text(
                    day.relativeTo(state.today),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                    Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }
                )
            }
            cardRows(entries, key = { it.id }) { entry ->
                when (entry) {
                    is HistoryEntry.OfOperation ->
                        EntryRow(entry.entry, state.categories) { onOpen(entry.entry.operation) }
                    is HistoryEntry.OfStock -> StockEntryRow(entry.entry) {
                        onOpenProduct(entry.entry.item.id)
                    }
                    is HistoryEntry.OfReception -> ReceptionRow(entry) {
                        entry.expenseId?.let(onOpenExpense) ?: onOpenProduct(entry.lines.first().first.id)
                    }
                    is HistoryEntry.OfShopping -> ShoppingRow(entry) {
                        entry.line.itemId?.let(onOpenProduct) ?: onOpenShopping()
                    }
                    is HistoryEntry.OfPreparation -> PrepHistoryRow(entry) {
                        onOpenPreparation(entry.session.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun Filters(selected: ChangeAction?, onShow: (ChangeAction?) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { (action, label) ->
            VillaFilterChip(
                selected = action == selected,
                onClick = { onShow(action) },
                label = { Text(stringResource(label)) }
            )
        }
    }
}

@Composable
private fun EntryRow(entry: JournalEntry, categories: List<Category>, onClick: () -> Unit) {
    val (icon, tone) =
        when (entry.change.action) {
            ChangeAction.CREATE ->
                if (entry.operation is ListedOperation.OfReimbursement) {
                    R.drawable.ic_swap to Tones.ORANGE
                } else {
                    R.drawable.ic_add to Tones.GREEN
                }
            ChangeAction.UPDATE -> R.drawable.ic_edit to Tones.BLUE
            ChangeAction.VOID -> R.drawable.ic_void to null
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(icon, tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            entry.details(categories).forEach { Explanation(it) }
        }
        Explanation(entry.change.at.time())
    }
}

/** Says what happened, never whether it was right. */
@Composable
private fun JournalEntry.title(): String {
    val who = change.actorName
    val name =
        when (val about = operation) {
            is ListedOperation.OfExpense -> about.expense.content.title
            is ListedOperation.OfMovement -> about.movement.title()
            is ListedOperation.OfReimbursement ->
                return stringResource(
                    when (change.action) {
                        ChangeAction.CREATE -> R.string.journal_reimbursement_created
                        ChangeAction.UPDATE -> R.string.journal_reimbursement_updated
                        ChangeAction.VOID -> R.string.journal_reimbursement_voided
                    },
                    who
                )
        }
    return stringResource(
        when (change.action) {
            ChangeAction.CREATE -> R.string.journal_entry_created
            ChangeAction.UPDATE -> R.string.journal_entry_updated
            ChangeAction.VOID -> R.string.journal_entry_voided
        },
        who,
        name
    )
}

@Composable
private fun JournalEntry.details(categories: List<Category>): List<String> {
    if (change.action ==
        ChangeAction.UPDATE
    ) {
        return change.fields.map { it.sentence(categories, operation.rate) }
    }
    val amount = LocalMoney.current.full(money)
    val facts =
        when (val about = operation) {
            is ListedOperation.OfExpense -> {
                val content = about.expense.content
                listOfNotNull(
                    amount,
                    stringResource(content.source.visual.label),
                    categories.firstOrNull { it.id == content.categoryId }?.name
                )
            }
            is ListedOperation.OfMovement ->
                listOf(
                    LocalResources.current.signed(about.movement.content.direction, amount)
                )
            is ListedOperation.OfReimbursement -> {
                val parts = about.reimbursement.parts.size
                listOf(
                    amount,
                    stringResource(about.reimbursement.content.source.visual.label),
                    pluralStringResource(R.plurals.journal_advances, parts, parts)
                )
            }
        }
    val reason = change.reason?.let { stringResource(R.string.void_reason_shown, it) }
    return listOfNotNull(facts.joinToString(" · "), reason)
}

/** "Karim a sorti 4 rouleaux : Papier toilette". Neutral: it says what happened, never whether it was right. */
@Composable
private fun StockEntryRow(entry: StockJournalEntry, onClick: () -> Unit) {
    val movement = entry.movement
    val who = entry.change.author
    val name = entry.item.name
    val title =
        when {
            movement?.reason == StockReason.REVERSAL -> stringResource(
                R.string.journal_stock_reversed,
                who,
                name
            )
            movement?.kind == StockMovementKind.ADJUSTMENT ->
                stringResource(R.string.journal_stock_adjusted, who, name)
            movement != null -> {
                val quantity = quantityText(movement.quantity, entry.item.content.unit)
                stringResource(
                    if (movement.direction ==
                        Direction.IN
                    ) {
                        R.string.journal_stock_in
                    } else {
                        R.string.journal_stock_out
                    },
                    who,
                    quantity,
                    name
                )
            }
            entry.change.action == StockChangeAction.ARCHIVE -> stringResource(
                R.string.journal_stock_archived,
                who,
                name
            )
            entry.change.action == StockChangeAction.UPDATE -> stringResource(
                R.string.journal_stock_updated,
                who,
                name
            )
            else -> stringResource(R.string.journal_stock_created, who, name)
        }
    val (icon, tone) =
        when (entry.action) {
            ChangeAction.VOID -> R.drawable.ic_void to null
            ChangeAction.UPDATE -> R.drawable.ic_edit to Tones.BLUE
            ChangeAction.CREATE -> R.drawable.ic_inventory to Tones.TEAL
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(icon, tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            val details =
                listOfNotNull(
                    movement?.takeIf {
                        it.kind == StockMovementKind.ADJUSTMENT ||
                            it.reason == StockReason.REVERSAL
                    }
                        ?.let {
                            (if (it.direction == Direction.IN) "+" else "−") +
                                quantityText(it.quantity, entry.item.content.unit)
                        },
                    movement?.let { stringResource(it.reason.label) },
                    movement?.comment
                )
            if (details.isNotEmpty()) Explanation(details.joinToString(" · "))
        }
        Explanation(entry.change.at.time())
    }
}

/** "Karim a ajouté à la liste d'achats : Chlore". Opens the product, or the list for a free line. */
@Composable
private fun ShoppingRow(entry: HistoryEntry.OfShopping, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(R.drawable.ic_check, Tones.TEAL)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(
                    if (entry.change.shoppingCancelled) {
                        R.string.journal_shopping_removed
                    } else {
                        R.string.journal_shopping_added
                    },
                    entry.change.author,
                    entry.name
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            entry.line.wanted?.let { Explanation(quantityText(it, entry.line.unit)) }
        }
        Explanation(entry.change.at.time())
    }
}

/** "Karim a reçu 2 produits", then each product with its quantity. Opens the expense that paid. */
@Composable
private fun ReceptionRow(entry: HistoryEntry.OfReception, onClick: () -> Unit) {
    val count = entry.lines.size
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(R.drawable.ic_cart, Tones.TEAL)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(
                    R.string.journal_stock_received,
                    entry.change.author,
                    pluralStringResource(R.plurals.products, count, count)
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Explanation(
                entry.lines.map { (item, movement) ->
                    item.name + " +" + quantityText(movement.quantity, item.content.unit)
                }.joinToString(" · ")
            )
        }
        Explanation(entry.change.at.time())
    }
}
