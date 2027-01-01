package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.RestockSuggestion
import tn.villaflow.app.domain.ShoppingForm
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockLevel
import tn.villaflow.app.domain.StockUnit
import tn.villaflow.app.domain.name
import tn.villaflow.app.domain.parseQuantity
import tn.villaflow.app.domain.plain
import tn.villaflow.app.domain.searchable
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaButton
import tn.villaflow.app.ui.components.VillaOutlinedButton

private const val PRODUCTS_OFFERED = 5

/**
 * The shared shopping list: what to buy, what is in the basket, and products running short.
 * Ticking changes nothing in stock; [onRecord] opens the purchase that brings the basket in.
 */
@Composable
fun ShoppingListScreen(
    onBack: () -> Unit,
    onRecord: () -> Unit,
    /** A line to open at once: the one a preparation task found already listed. */
    openLine: String? = null,
    model: ShoppingListViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf(openLine) }
    TitledScreen(stringResource(R.string.shopping_title), onBack) {
        if (!state.loaded) return@TitledScreen LoadingRow()
        Explanation(stringResource(R.string.shopping_help))
        if (state.canRecord) {
            VillaButton(onClick = onRecord, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(
                    painterResource(R.drawable.ic_cart),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    pluralStringResource(R.plurals.shopping_record, state.bought.size, state.bought.size),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        VillaOutlinedButton(
            onClick = {
                model.forgetError()
                adding = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.shopping_add))
        }
        ErrorMessage(submit.error)
        if (state.toBuy.isEmpty() && state.bought.isEmpty()) {
            SectionCard { Explanation(stringResource(R.string.shopping_empty)) }
        }
        Lines(R.string.shopping_to_buy, state.toBuy, state.stock, model::toggle) { editingId = it.id }
        Lines(R.string.shopping_basket, state.bought, state.stock, model::toggle) { editingId = it.id }
        Suggestions(state.suggestions, model::addSuggestion, model::addAll)
    }
    if (adding) {
        AddDialog(
            stock = state.stock,
            onAdd = {
                model.add(it)
                adding = false
            },
            onDismiss = { adding = false }
        )
    }
    val editing = (state.toBuy + state.bought).firstOrNull { it.id == editingId }
    if (editing != null) {
        EditDialog(
            line = editing,
            name = editing.name(state.stock),
            onSave = { wanted, priority ->
                model.edit(editing, wanted, priority)
                editingId = null
            },
            onRemove = {
                model.remove(editing)
                editingId = null
            },
            onDismiss = { editingId = null }
        )
    }
}

@Composable
private fun Lines(
    title: Int,
    lines: List<ShoppingItem>,
    stock: StockData,
    onToggle: (ShoppingItem) -> Unit,
    onEdit: (ShoppingItem) -> Unit
) {
    if (lines.isEmpty()) return
    SectionCard(spacing = 4.dp) {
        SectionTitle(stringResource(title, lines.size))
        lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LineRow(line, stock, onToggle, onEdit)
        }
    }
}

@Composable
private fun LineRow(
    line: ShoppingItem,
    stock: StockData,
    onToggle: (ShoppingItem) -> Unit,
    onEdit: (ShoppingItem) -> Unit
) {
    val bought = line.state == ShoppingState.BOUGHT
    val details =
        listOfNotNull(
            line.wanted?.let { quantityText(it, line.unit) },
            stringResource(R.string.shopping_free_line).takeIf { line.itemId == null },
            stringResource(R.string.shopping_priority).takeIf { line.priority == ShoppingPriority.HIGH },
            stringResource(R.string.waiting).takeIf { line.local != null }
        )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = bought, role = Role.Checkbox, onValueChange = { onToggle(line) }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = bought, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                line.name(stock),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color =
                if (line.priority == ShoppingPriority.HIGH && !bought) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            if (details.isNotEmpty()) Explanation(details.joinToString(" · "))
        }
        IconButton(onClick = { onEdit(line) }) {
            Icon(
                painterResource(R.drawable.ic_edit),
                stringResource(R.string.shopping_edit, line.name(stock))
            )
        }
    }
}

@Composable
private fun Suggestions(
    suggestions: List<RestockSuggestion>,
    onAdd: (RestockSuggestion) -> Unit,
    onAddAll: () -> Unit
) {
    if (suggestions.isEmpty()) return
    SectionCard(spacing = 4.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.shopping_suggestions)) }
            if (suggestions.size > 1) {
                TextButton(onClick = onAddAll) { Text(stringResource(R.string.shopping_add_all)) }
            }
        }
        Explanation(stringResource(R.string.shopping_suggestions_help))
        suggestions.forEachIndexed { index, suggestion ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val tracked = suggestion.item
            val unit = tracked.item.content.unit
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(
                        tracked.item.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Explanation(
                        listOfNotNull(
                            stringResource(
                                when (tracked.level) {
                                    StockLevel.OUT -> R.string.stock_level_out
                                    StockLevel.LOW -> R.string.stock_level_low
                                    StockLevel.AVAILABLE -> R.string.shopping_under_target
                                }
                            ),
                            stringResource(R.string.stock_in_stock_now, quantityText(tracked.quantity, unit))
                                .takeIf { tracked.level != StockLevel.OUT },
                            suggestion.quantity?.let {
                                stringResource(R.string.shopping_to_get, quantityText(it, unit))
                            }
                        ).joinToString(" · ")
                    )
                }
                TextButton(onClick = {
                    onAdd(suggestion)
                }) { Text(stringResource(R.string.shopping_add_one)) }
            }
        }
    }
}

/** A product of the stock, found by typing, or a free line named as typed. */
@Composable
private fun AddDialog(stock: StockData, onAdd: (ShoppingForm) -> Unit, onDismiss: () -> Unit) {
    val listed = remember(stock) { stock.shopping.filter { it.isOpen }.mapNotNull { it.itemId }.toSet() }
    var text by rememberSaveable { mutableStateOf("") }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var wanted by rememberSaveable { mutableStateOf("") }
    var urgent by rememberSaveable { mutableStateOf(false) }
    val product = productId?.let(stock::item)
    val unit = product?.content?.unit ?: StockUnit.UNIT
    val typed = text.trim().searchable()
    val offered: List<StockItem> =
        if (product != null || typed.isEmpty()) {
            emptyList()
        } else {
            stock.items.filter { !it.isArchived && it.id !in listed && it.name.searchable().contains(typed) }
                .sortedBy { it.name.searchable() }
                .take(PRODUCTS_OFFERED)
        }
    val quantityValid = wanted.isBlank() || parseQuantity(wanted, unit, zeroAllowed = false) != null
    val alreadyListed = product == null &&
        stock.items.any { item ->
            !item.isArchived && item.id in listed && item.name.searchable() == typed
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (product == null) {
                    FormField(
                        text,
                        { text = it },
                        stringResource(R.string.shopping_article),
                        capitalization = KeyboardCapitalization.Sentences,
                        help = stringResource(
                            if (alreadyListed) {
                                R.string.shopping_already_listed
                            } else {
                                R.string.shopping_article_help
                            }
                        )
                    )
                    offered.forEach { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) {
                                    productId = item.id
                                    wanted = stock.tracked().firstOrNull { it.item.id == item.id }
                                        ?.suggested?.takeIf { it.signum() > 0 }?.plain().orEmpty()
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.ic_inventory), contentDescription = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                                Explanation(
                                    stringResource(
                                        R.string.stock_in_stock_now,
                                        quantityText(stock.quantity(item.id), item.content.unit)
                                    )
                                )
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_inventory), contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            product.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            productId = null
                            text = product.name
                        }) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                stringResource(R.string.shopping_other_article)
                            )
                        }
                    }
                }
                FormField(
                    wanted,
                    { wanted = it },
                    stringResource(R.string.shopping_wanted),
                    keyboardType = unit.keyboard(),
                    suffix = unit.symbolOrNull(),
                    help = stringResource(R.string.shopping_wanted_help),
                    error = AppError.QUANTITY_INVALID.takeIf { !quantityValid }
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = urgent, role = Role.Checkbox, onValueChange = { urgent = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = urgent, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.shopping_priority))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = quantityValid && !alreadyListed && (product != null || text.isNotBlank()),
                onClick = {
                    val id = ShoppingListViewModel.newId()
                    val priority = if (urgent) ShoppingPriority.HIGH else ShoppingPriority.NORMAL
                    onAdd(
                        if (product != null) {
                            ShoppingForm.of(product, id).copy(wanted = wanted.trim(), priority = priority)
                        } else {
                            ShoppingForm(id, label = text.trim(), wanted = wanted.trim(), priority = priority)
                        }
                    )
                }
            ) { Text(stringResource(R.string.shopping_add_one)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun EditDialog(
    line: ShoppingItem,
    name: String,
    onSave: (String, ShoppingPriority) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var wanted by rememberSaveable { mutableStateOf(line.wanted?.plain().orEmpty()) }
    var urgent by rememberSaveable { mutableStateOf(line.priority == ShoppingPriority.HIGH) }
    val valid = wanted.isBlank() || parseQuantity(wanted, line.unit, zeroAllowed = false) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    wanted,
                    { wanted = it },
                    stringResource(R.string.shopping_wanted),
                    keyboardType = line.unit.keyboard(),
                    suffix = line.unit.symbolOrNull(),
                    error = AppError.QUANTITY_INVALID.takeIf { !valid }
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = urgent, role = Role.Checkbox, onValueChange = { urgent = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = urgent, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.shopping_priority))
                }
                VillaOutlinedButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.shopping_remove))
                }
                Explanation(stringResource(R.string.shopping_remove_help))
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onSave(wanted.trim(), if (urgent) ShoppingPriority.HIGH else ShoppingPriority.NORMAL)
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private fun StockUnit.keyboard() = if (allowsDecimals) KeyboardType.Decimal else KeyboardType.Number
