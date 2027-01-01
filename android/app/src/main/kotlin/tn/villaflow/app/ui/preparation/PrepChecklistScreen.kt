package tn.villaflow.app.ui.preparation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.ChecklistForm
import tn.villaflow.app.domain.ChecklistZone
import tn.villaflow.app.domain.MoveDirection
import tn.villaflow.app.domain.PrepChecklistItem
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.levelOf
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaFilterChip
import tn.villaflow.app.ui.components.VillaOutlinedButton

private const val NEW = "new"

/**
 * The villa's checklist, which each new preparation copies. Both members change it; the preparation in
 * progress keeps the list it started with.
 */
@Composable
fun PrepChecklistScreen(
    onBack: () -> Unit,
    onProduct: (itemId: String) -> Unit,
    model: PrepChecklistViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var editingZone by rememberSaveable { mutableStateOf<String?>(null) }
    var removingZone by rememberSaveable { mutableStateOf(false) }
    var addingZone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(submit.done) {
        if (submit.done) {
            editingId = null
            removing = false
            editingZone = null
            removingZone = false
            addingZone = false
        }
    }
    TitledScreen(stringResource(R.string.checklist_title), onBack) {
        if (!state.loaded) return@TitledScreen LoadingRow()
        NextTimeNote()
        if (editingId == null && editingZone == null && !addingZone) PrepError(submit.error)
        state.zones.forEachIndexed { index, zone ->
            ZoneCard(
                zone = zone,
                stock = state.stock,
                canGoUp = index > 0,
                canGoDown = index < state.zones.lastIndex,
                busy = submit.busy,
                onMoveZone = { model.moveZone(zone.name, it) },
                onEditZone = {
                    model.forgetError()
                    editingZone = zone.name
                },
                onMove = model::move,
                onEdit = {
                    model.forgetError()
                    editingId = it.id
                },
                onProduct = onProduct
            )
        }
        VillaOutlinedButton(
            onClick = {
                model.forgetError()
                editingId = NEW
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.prep_add_task))
        }
        VillaOutlinedButton(
            onClick = {
                model.forgetError()
                addingZone = true
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.checklist_zone_add))
        }
    }
    if (addingZone) {
        NewZoneDialog(
            busy = submit.busy,
            error = submit.error,
            onSave = model::addZone,
            onDismiss = { addingZone = false }
        )
    }
    val zone = state.zones.firstOrNull { it.name == editingZone }
    if (zone != null) {
        ZoneDialog(
            zone = zone.name,
            busy = submit.busy,
            error = submit.error,
            onSave = { name ->
                if (name.trim() == zone.name) editingZone = null else model.renameZone(zone.name, name)
            },
            onRemove = { removingZone = true },
            onDismiss = { editingZone = null }
        )
        if (removingZone) {
            ConfirmDialog(
                title = stringResource(R.string.checklist_zone_remove_title, zone.name),
                text = pluralStringResource(
                    R.plurals.checklist_zone_remove_text,
                    zone.items.size,
                    zone.items.size
                ),
                confirm = stringResource(R.string.checklist_zone_remove),
                onConfirm = { model.removeZone(zone.name) },
                onDismiss = { removingZone = false }
            )
        }
    }
    val items = state.zones.flatMap { it.items }
    val item = items.firstOrNull { it.id == editingId }
    if (editingId == NEW || item != null) {
        ChecklistDialog(
            item = item,
            zones = state.zones.map { it.name },
            products = state.products,
            busy = submit.busy,
            error = submit.error,
            onSave = { model.save(item, it) },
            onRemove = { removing = true },
            onDismiss = { editingId = null }
        )
    }
    if (removing && item != null) {
        ConfirmDialog(
            title = stringResource(R.string.checklist_remove_title),
            text = stringResource(R.string.checklist_remove_text, item.title),
            confirm = stringResource(R.string.checklist_remove),
            onConfirm = { model.deactivate(item) },
            onDismiss = { removing = false }
        )
    }
}

/** Said once, at the top: a change waits for the next preparation. */
@Composable
private fun NextTimeNote() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.ic_calendar),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp)
        )
        Text(
            stringResource(R.string.checklist_next_time),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

@Composable
private fun ZoneCard(
    zone: ChecklistZone,
    stock: StockData,
    canGoUp: Boolean,
    canGoDown: Boolean,
    busy: Boolean,
    onMoveZone: (MoveDirection) -> Unit,
    onEditZone: () -> Unit,
    onMove: (PrepChecklistItem, MoveDirection) -> Unit,
    onEdit: (PrepChecklistItem) -> Unit,
    onProduct: (String) -> Unit
) {
    SectionCard(padding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp), spacing = 0.dp) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                zone.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            val editLabel = stringResource(R.string.checklist_zone_edit, zone.name)
            IconButton(
                onClick = onEditZone,
                enabled = !busy,
                modifier = Modifier.semantics { contentDescription = editLabel }
            ) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = null)
            }
            MoveButtons(
                up = stringResource(R.string.checklist_zone_up, zone.name),
                down = stringResource(R.string.checklist_zone_down, zone.name),
                canGoUp = canGoUp && !busy,
                canGoDown = canGoDown && !busy,
                onMove = onMoveZone
            )
        }
        zone.items.forEachIndexed { index, item ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ItemRow(
                item = item,
                stock = stock,
                canGoUp = index > 0 && !busy,
                canGoDown = index < zone.items.lastIndex && !busy,
                onMove = { onMove(item, it) },
                onEdit = { onEdit(item) },
                onProduct = onProduct
            )
        }
    }
}

@Composable
private fun ItemRow(
    item: PrepChecklistItem,
    stock: StockData,
    canGoUp: Boolean,
    canGoDown: Boolean,
    onMove: (MoveDirection) -> Unit,
    onEdit: () -> Unit,
    onProduct: (String) -> Unit
) {
    val product = stock.levelOf(item.stockItemId)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = stringResource(R.string.checklist_edit), onClick = onEdit)
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            if (!item.isRequired || product != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (!item.isRequired) {
                        Text(
                            stringResource(R.string.prep_optional),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    product?.let { ProductLevelChip(it, item.title) { onProduct(it.item.id) } }
                }
            }
        }
        MoveButtons(
            up = stringResource(R.string.checklist_item_up, item.title),
            down = stringResource(R.string.checklist_item_down, item.title),
            canGoUp = canGoUp,
            canGoDown = canGoDown,
            onMove = onMove
        )
    }
}

@Composable
private fun MoveButtons(
    up: String,
    down: String,
    canGoUp: Boolean,
    canGoDown: Boolean,
    onMove: (MoveDirection) -> Unit
) {
    IconButton(
        onClick = { onMove(MoveDirection.UP) },
        enabled = canGoUp,
        modifier = Modifier.semantics {
            contentDescription =
                up
        }
    ) {
        Icon(painterResource(R.drawable.ic_collapse), contentDescription = null)
    }
    IconButton(
        onClick = { onMove(MoveDirection.DOWN) },
        enabled = canGoDown,
        modifier = Modifier.semantics { contentDescription = down }
    ) {
        Icon(painterResource(R.drawable.ic_expand), contentDescription = null)
    }
}

/** A new room, with its first task: a room without a task does not exist. */
@Composable
private fun NewZoneDialog(
    busy: Boolean,
    error: AppError?,
    onSave: (name: String, firstTask: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var task by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checklist_zone_new_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    name,
                    { name = it },
                    stringResource(R.string.checklist_zone_name),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = error.takeIf { it == AppError.ZONE_REQUIRED || it == AppError.ZONE_EXISTS }
                )
                FormField(
                    task,
                    { task = it },
                    stringResource(R.string.checklist_zone_first_task),
                    capitalization = KeyboardCapitalization.Sentences,
                    help = stringResource(R.string.checklist_zone_first_task_help),
                    error = error.takeIf { it == AppError.TITLE_REQUIRED }
                )
                PrepError(
                    error.takeUnless {
                        it == AppError.TITLE_REQUIRED ||
                            it == AppError.ZONE_REQUIRED ||
                            it == AppError.ZONE_EXISTS
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, task) }, enabled = !busy) {
                Text(stringResource(R.string.prep_add_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Renaming a room, or removing it from the checklist. */
@Composable
private fun ZoneDialog(
    zone: String,
    busy: Boolean,
    error: AppError?,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(zone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checklist_zone_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    name,
                    { name = it },
                    stringResource(R.string.checklist_zone_name),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = error.takeIf { it == AppError.ZONE_REQUIRED || it == AppError.ZONE_EXISTS }
                )
                PrepError(error.takeUnless { it == AppError.ZONE_REQUIRED || it == AppError.ZONE_EXISTS })
                TextButton(onClick = onRemove, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_remove),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.checklist_zone_remove),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = !busy) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Adding a task when [item] is null; changing it, or taking it off the list, otherwise. */
@Composable
private fun ChecklistDialog(
    item: PrepChecklistItem?,
    zones: List<String>,
    products: List<StockItem>,
    busy: Boolean,
    error: AppError?,
    onSave: (ChecklistForm) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val initial = item?.let(ChecklistForm::of) ?: ChecklistForm()
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var zone by rememberSaveable { mutableStateOf(initial.zone) }
    var required by rememberSaveable { mutableStateOf(initial.isRequired) }
    var productId by rememberSaveable { mutableStateOf(initial.stockItemId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (item ==
                        null
                    ) {
                        R.string.prep_add_task
                    } else {
                        R.string.checklist_edit_title
                    }
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    title,
                    { title = it },
                    stringResource(R.string.prep_field_task),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = error.takeIf { it == AppError.TITLE_REQUIRED }
                )
                FormField(
                    zone,
                    { zone = it },
                    stringResource(R.string.prep_field_zone),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = error.takeIf { it == AppError.ZONE_REQUIRED }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    zones.forEach { name ->
                        VillaFilterChip(selected = name == zone, onClick = {
                            zone = name
                        }, label = { Text(name) })
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = required, role = Role.Switch) { required = it },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.prep_field_required), modifier = Modifier.weight(1f))
                    Switch(checked = required, onCheckedChange = null)
                }
                ProductPicker(products, productId) { productId = it }
                PrepError(error.takeUnless { it == AppError.TITLE_REQUIRED || it == AppError.ZONE_REQUIRED })
                if (item != null) {
                    TextButton(
                        onClick = onRemove,
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_remove),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.checklist_remove),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(ChecklistForm(zone, title, required, productId))
            }, enabled = !busy) {
                Text(stringResource(if (item == null) R.string.prep_add_confirm else R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** The product of the stock the task is about, or none. */
@Composable
private fun ProductPicker(products: List<StockItem>, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.checklist_no_product)
    val name = products.firstOrNull { it.id == selected }?.name ?: none
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.checklist_product),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            VillaOutlinedButton(onClick = {
                open = true
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(
                    painterResource(R.drawable.ic_inventory),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(
                    painterResource(R.drawable.ic_expand),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(none) }, onClick = {
                    open = false
                    onSelect(null)
                })
                products.forEach { product ->
                    DropdownMenuItem(text = { Text(product.name) }, onClick = {
                        open = false
                        onSelect(product.id)
                    })
                }
            }
        }
        if (products.isEmpty()) Explanation(stringResource(R.string.checklist_no_products))
    }
}
