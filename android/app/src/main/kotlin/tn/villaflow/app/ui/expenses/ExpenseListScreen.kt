package tn.villaflow.app.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.YearMonth
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseFilter
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.byDay
import tn.villaflow.app.domain.formatAmount
import tn.villaflow.app.domain.total
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.relativeTo

private const val MONTHS_OFFERED = 12L
private val listWidth = 560.dp

@Composable
fun AddExpenseButton(onClick: () -> Unit) {
    val description = stringResource(R.string.expense_add_description)
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        text = { Text(stringResource(R.string.expense_add), fontWeight = FontWeight.Bold) },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.semantics { contentDescription = description }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseListScreen(
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    model: ExpenseListViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        model.load()
        onPauseOrDispose {}
    }
    Scaffold(
        floatingActionButton = { AddExpenseButton(onAdd) },
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        SearchField(state.filter.query) { model.filter { copy(query = it) } }
                    } else {
                        Text(
                            stringResource(R.string.tab_expenses),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (searching) model.filter { copy(query = "") }
                        searching = !searching
                    }) {
                        if (searching) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                stringResource(R.string.list_search_close)
                            )
                        } else {
                            Icon(painterResource(R.drawable.ic_search), stringResource(R.string.list_search))
                        }
                    }
                    IconButton(onClick = { choosingCategory = true }) {
                        Icon(
                            painterResource(R.drawable.ic_filter),
                            stringResource(R.string.list_filter_category)
                        )
                    }
                }
            )
        }
    ) { insets ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.expenses != null,
            onRefresh = model::load,
            modifier = Modifier.padding(insets).fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            ExpenseList(state, model, onOpen)
        }
    }
    if (choosingCategory) {
        CategorySheet(
            state.categories,
            state.filter.categoryId,
            onChoose = { id ->
                model.filter { copy(categoryId = id) }
                choosingCategory = false
            },
            onDismiss = { choosingCategory = false }
        )
    }
}

@Composable
private fun ExpenseList(state: ExpenseListState, model: ExpenseListViewModel, onOpen: (String) -> Unit) {
    val days = remember(state.visible) { state.visible.byDay() }
    LazyColumn(
        modifier = Modifier.widthIn(max = listWidth).fillMaxSize(),
        // The last row must stay reachable above the button.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "filters") { Filters(state, model) }
        if (state.error != null) {
            item(key = "error") {
                ErrorMessage(state.error)
                TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
            }
        } else if (state.expenses == null) {
            item(key = "loading") { LoadingRow() }
        } else if (state.visible.isEmpty()) {
            item(key = "empty") { NothingToShow(state, model) }
        }
        items(days, key = { (day, _) -> day.toString() }) { (day, expenses) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    day.relativeTo(state.today),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() }
                )
                SectionCard(padding = PaddingValues(vertical = 4.dp), spacing = 0.dp) {
                    expenses.forEachIndexed { index, expense ->
                        if (index > 0) {
                            HorizontalDivider(
                                Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                        ExpenseRow(expense, state.categories) { onOpen(expense.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.list_search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        colors =
        TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

@Composable
private fun Filters(state: ExpenseListState, model: ExpenseListViewModel) {
    Column {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = state.filter.source == null,
                onClick = { model.filter { copy(source = null) } },
                label = { Text(stringResource(R.string.list_all_sources)) }
            )
            FundingSource.entries.forEach { source ->
                FilterChip(
                    selected = state.filter.source == source,
                    onClick = { model.filter { copy(source = if (this.source == source) null else source) } },
                    label = { Text(stringResource(source.visual.label)) },
                    leadingIcon = {
                        Icon(
                            painterResource(source.visual.icon),
                            contentDescription = null,
                            tint = source.visual.tone.current.content,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
        state.categories.firstOrNull { it.id == state.filter.categoryId }?.let { category ->
            val description = stringResource(R.string.list_remove_filter, category.name)
            InputChip(
                selected = true,
                onClick = { model.filter { copy(categoryId = null) } },
                label = { Text(category.name) },
                trailingIcon = {
                    Icon(painterResource(R.drawable.ic_close), null, Modifier.size(18.dp))
                },
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
        // With large text the total goes under the month.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            MonthMenu(state, model::show)
            if (state.expenses != null) {
                Row(
                    Modifier.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Explanation(stringResource(R.string.list_total))
                    Text(
                        stringResource(R.string.amount_with_currency, formatAmount(state.visible.total())),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthMenu(state: ExpenseListState, onShow: (YearMonth?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = stringResource(R.string.list_all_dates)
    Box {
        TextButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, Modifier.size(18.dp))
            Text(
                state.month?.label()?.replaceFirstChar(Char::uppercase) ?: all,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val current = YearMonth.from(state.today)
            val choices = listOf<YearMonth?>(null) + (0 until MONTHS_OFFERED).map(current::minusMonths)
            choices.forEach { month ->
                DropdownMenuItem(
                    text = {
                        Text(
                            month?.label()?.replaceFirstChar(Char::uppercase) ?: all,
                            fontWeight = if (month == state.month) FontWeight.Bold else null
                        )
                    },
                    onClick = {
                        open = false
                        onShow(month)
                    }
                )
            }
        }
    }
}

@Composable
private fun NothingToShow(state: ExpenseListState, model: ExpenseListViewModel) {
    val month = state.month
    val filtered = state.filter != ExpenseFilter()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(
            R.drawable.ic_receipt,
            when {
                filtered -> stringResource(R.string.list_no_match)
                month != null -> stringResource(R.string.list_empty_month, month.label())
                else -> stringResource(R.string.list_empty)
            }
        )
        if (filtered && month != null) {
            TextButton(onClick = {
                model.show(null)
            }) { Text(stringResource(R.string.list_search_everywhere)) }
        }
        if (state.filter.copy(query = "") != ExpenseFilter()) {
            TextButton(onClick = { model.filter { ExpenseFilter(query = query) } }) {
                Text(stringResource(R.string.list_clear_filters))
            }
        }
    }
}

@Composable
private fun ExpenseRow(expense: Expense, categories: List<Category>, onClick: () -> Unit) {
    val (_, content) = expense
    val category = categories.firstOrNull { it.id == content.categoryId }
    val voiding = expense.voiding
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (voiding == null) {
            CategoryTile(category.visual)
        } else {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_void), contentDescription = null, tint = muted)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                content.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (voiding == null) MaterialTheme.colorScheme.onSurface else muted,
                textDecoration = if (voiding == null) null else TextDecoration.LineThrough
            )
            if (voiding == null) {
                SourceBadge(content.source)
            } else {
                Explanation(stringResource(R.string.voided_reason, voiding.reason))
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                formatAmount(content.amount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (voiding == null) MaterialTheme.colorScheme.onSurface else muted,
                textDecoration = if (voiding == null) null else TextDecoration.LineThrough
            )
            if (expense.receiptCount > 0) {
                val receipts =
                    pluralStringResource(R.plurals.receipt_count, expense.receiptCount, expense.receiptCount)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_clip), null, Modifier.size(14.dp), tint = muted)
                    Text(receipts, style = MaterialTheme.typography.labelMedium, color = muted)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(
    categories: List<Category>,
    selected: String?,
    onChoose: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item { SectionTitle(stringResource(R.string.list_filter_category)) }
            item {
                CategoryChoice(stringResource(R.string.list_all_categories), null, selected == null) {
                    onChoose(null)
                }
            }
            items(categories, key = { it.id }) { category ->
                CategoryChoice(category.name, category.visual, category.id == selected) {
                    onChoose(category.id)
                }
            }
        }
    }
}

@Composable
private fun CategoryChoice(name: String, icon: CategoryIcon?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) CategoryTile(icon, size = 36.dp) else Box(Modifier.size(36.dp))
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.Bold else null,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
