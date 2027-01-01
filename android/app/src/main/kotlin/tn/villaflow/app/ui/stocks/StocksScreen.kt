package tn.villaflow.app.ui.stocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.StockLevel
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.SunFab
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.components.isLargeText
import tn.villaflow.app.ui.expenses.SearchField
import tn.villaflow.app.ui.operations.RefreshableScreen
import tn.villaflow.app.ui.operations.cardRows
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.VillaTheme

/** The stock tab: four counts that filter, search, categories, then the products (spec Stocks section 3). */
@Composable
fun StocksScreen(
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onPurchase: () -> Unit,
    onShopping: () -> Unit,
    onCount: () -> Unit,
    model: StocksViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val search: @Composable () -> Unit = {
        SearchField(state.filter.query) { q -> model.filter { copy(query = q) } }
    }
    RefreshableScreen(
        stringResource(R.string.stocks_title),
        reading,
        model::refresh,
        search = search.takeIf { searching },
        actions = {
            IconButton(onClick = {
                if (searching) model.filter { copy(query = "") }
                searching = !searching
            }) {
                Icon(
                    painterResource(if (searching) R.drawable.ic_close else R.drawable.ic_search),
                    stringResource(if (searching) R.string.list_search_close else R.string.stocks_search)
                )
            }
        },
        floatingAction = { AddProductButton(onAdd) }
    ) {
        val items = state.items.orEmpty()
        if (items.isEmpty()) {
            item(key = "empty") {
                EmptyState(R.drawable.ic_inventory, stringResource(R.string.stocks_empty))
            }
            return@RefreshableScreen
        }
        item(key = "summary") {
            Summary(state) { level -> model.filter { copy(level = level, restock = false) } }
        }
        item(key = "purchase") {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VillaOutlinedButton(
                    onClick = onShopping,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        stringResource(R.string.shopping_open, state.shopping),
                        Modifier.padding(start = 8.dp),
                        maxLines = 1
                    )
                }
                VillaOutlinedButton(
                    onClick = onPurchase,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_cart),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        stringResource(R.string.purchase_record),
                        Modifier.padding(start = 8.dp),
                        maxLines = 1
                    )
                }
                VillaOutlinedButton(
                    onClick = onCount,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_checklist),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        stringResource(R.string.stock_count_open),
                        Modifier.padding(start = 8.dp),
                        maxLines = 1
                    )
                }
            }
        }
        if (state.usedCategories.size > 1) {
            item(key = "categories") {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VillaFilterChip(
                        selected = state.filter.categoryId == null,
                        onClick = { model.filter { copy(categoryId = null) } },
                        label = { Text(stringResource(R.string.stocks_all_categories)) }
                    )
                    state.usedCategories.forEach { category ->
                        VillaFilterChip(
                            selected = state.filter.categoryId == category.id,
                            onClick = {
                                model.filter {
                                    copy(categoryId = category.id.takeUnless { it == categoryId })
                                }
                            },
                            label = { Text(category.name) }
                        )
                    }
                }
            }
        }
        item(key = "spacing") { Column(Modifier.padding(top = 12.dp)) {} }
        if (state.visible.isEmpty()) {
            item(key = "no-match") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EmptyState(R.drawable.ic_search, stringResource(R.string.stocks_no_match))
                    TextButton(onClick = { model.filter { tn.villaflow.app.domain.StockFilter() } }) {
                        Text(stringResource(R.string.stocks_show_all))
                    }
                }
            }
        }
        cardRows(state.visible, key = { it.item.id }) { tracked ->
            ProductRow(
                tracked,
                state.categories.firstOrNull {
                    it.id == tracked.item.content.categoryId
                }?.name
            ) {
                onOpen(tracked.item.id)
            }
        }
    }
}

@Composable
private fun AddProductButton(onClick: () -> Unit) {
    SunFab(onClick, stringResource(R.string.stocks_add))
}

/** Tracked, available, low, out: each count is also the filter that shows those products. */
@Composable
private fun Summary(state: StocksState, onSelect: (StockLevel?) -> Unit) {
    val summary = state.summary
    val tiles =
        listOf(
            Triple(null, R.string.stocks_tracked, summary.tracked),
            Triple(StockLevel.AVAILABLE, R.string.stocks_available, summary.available),
            Triple(StockLevel.LOW, R.string.stocks_low, summary.low),
            Triple(StockLevel.OUT, R.string.stocks_out, summary.out)
        )
    val rows = if (isLargeText()) tiles.chunked(1) else tiles.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (level, label, count) ->
                    SummaryTile(
                        label = stringResource(label),
                        count = count,
                        level = level,
                        selected = state.filter.isShowing(level),
                        onClick = { onSelect(level) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Both the low and the run-out tiles stay lit while the list shows what the home card named. */
private fun tn.villaflow.app.domain.StockFilter.isShowing(tile: StockLevel?): Boolean =
    if (restock) tile == StockLevel.LOW || tile == StockLevel.OUT else level == tile

@Composable
private fun SummaryTile(
    label: String,
    count: Int,
    level: StockLevel?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tone = level?.visual?.tone?.current
    val accent = tone?.content ?: MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.large,
        color =
        if (selected) {
            tone?.container ?: MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(if (selected) OutlineWidth else 1.5.dp, VillaTheme.colors.ink),
        modifier =
        modifier
            .heightIn(min = 72.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (level != null) {
                    Icon(
                        painterResource(level.visual.icon),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (level == null) MaterialTheme.colorScheme.onSurface else accent
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProductRow(tracked: TrackedItem, category: String?, onClick: () -> Unit) {
    val content = tracked.item.content
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(content.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Explanation(listOfNotNull(category, content.location).joinToString(" · "))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                quantityText(tracked.quantity, content.unit),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            LevelBadge(tracked.level)
        }
    }
}
