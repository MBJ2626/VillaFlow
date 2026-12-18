package tn.villaflow.app.ui.preparation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.domain.levelOf
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.operations.ReceiptPicker
import tn.villaflow.app.ui.operations.ReceiptThumbnail
import tn.villaflow.app.ui.operations.ReceiptViewer
import tn.villaflow.app.ui.theme.Tones

/** What a row's menu is about to change. */
private enum class Editing { NOT_APPLICABLE, FLAG, NOTE, PHOTOS }

/**
 * One room: its tasks, ticked in one gesture by the manager. The owner sees the same list without boxes to
 * tick. [onZone] moves to the previous or next room.
 */
@Composable
fun PrepZoneScreen(
    onBack: () -> Unit,
    onZone: (sessionId: String, zone: String) -> Unit,
    onProduct: (itemId: String) -> Unit,
    /** Null opens the whole list. */
    onShoppingLine: (lineId: String?) -> Unit,
    model: PrepSessionViewModel = hiltViewModel(),
    photos: PrepPhotosViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val photoState by photos.state.collectAsStateWithLifecycle()
    var viewed by remember { mutableStateOf<Receipt?>(null) }
    val submit by model.submit.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<Editing?>(null) }
    LaunchedEffect(submit.done) { if (submit.done) adding = false }
    val name = model.zone.orEmpty()
    TitledScreen(name, onBack) {
        if (!state.loaded) return@TitledScreen LoadingRow()
        val session = state.session
            ?: return@TitledScreen EmptyState(
                R.drawable.ic_checklist,
                stringResource(R.string.error_prep_not_found)
            )
        val zones = state.zones
        val index = zones.indexOfFirst { it.name == name }
        val zone = zones.getOrNull(index)
        zone?.progress?.let { ProgressLine(it) }
        if (!state.canTick && session.isOpen) Explanation(stringResource(R.string.prep_owner_zone_help))
        PrepError(state.error)
        if (zone == null || zone.tasks.isEmpty()) {
            SectionCard { Explanation(stringResource(R.string.prep_no_tasks)) }
        } else {
            SectionCard(spacing = 0.dp) {
                zone.tasks.forEachIndexed { position, task ->
                    if (position > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TaskRow(
                        task = task,
                        product = state.stock.levelOf(task.stockItemId),
                        listed =
                        task.stockItemId?.let { id ->
                            state.stock.shopping.any {
                                it.itemId == id &&
                                    it.isOpen
                            }
                        } ==
                            true,
                        shopping = state.shopping == task.id,
                        onProduct = onProduct,
                        onShop = { model.addToShopping(task) },
                        photos = photoState.saved[task.id].orEmpty(),
                        pendingPhotos = photoState.pending[task.id].orEmpty().size,
                        openPhoto = photos::open,
                        onPhoto = { viewed = it },
                        canTick = state.canTick,
                        sending = task.id in state.sending,
                        onToggle = { model.toggle(task) },
                        onEdit = { what ->
                            model.forgetError()
                            if (what == Editing.PHOTOS) {
                                photos.start(task.id)
                            } else {
                                editingId = task.id
                                editing = what
                            }
                        },
                        onClearFlag = { model.flag(task, null) },
                        onBackToDo = { model.toggle(task) }
                    )
                }
            }
        }
        if (state.canAdd) {
            OutlinedButton(
                onClick = {
                    model.forgetError()
                    adding = true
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
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val previous = zones.getOrNull(index - 1)
            val next = zones.getOrNull(index + 1)
            if (previous != null && index > 0) {
                TextButton(onClick = { onZone(session.id, previous.name) }) {
                    Icon(painterResource(R.drawable.ic_chevron_start), contentDescription = null)
                    Text(previous.name)
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            if (next != null && index >= 0) {
                TextButton(onClick = { onZone(session.id, next.name) }) {
                    Text(next.name)
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
                }
            }
        }
    }
    val task = state.tasks.firstOrNull { it.id == editingId }
    val close = {
        editingId = null
        editing = null
    }
    when {
        task == null -> Unit
        editing == Editing.NOT_APPLICABLE -> TextDialog(
            title = stringResource(R.string.prep_na_title),
            label = stringResource(R.string.prep_na_reason),
            initial = task.naReason.orEmpty(),
            confirm = stringResource(R.string.prep_na_confirm),
            onConfirm = {
                model.notApplicable(task, it)
                close()
            },
            onDismiss = close
        )
        editing == Editing.FLAG -> FlagDialog(
            current = task.flag,
            onConfirm = {
                model.flag(task, it)
                close()
            },
            onDismiss = close
        )
        editing == Editing.NOTE -> TextDialog(
            title = stringResource(R.string.prep_note_title),
            label = stringResource(R.string.prep_note_label),
            initial = task.note.orEmpty(),
            confirm = stringResource(R.string.save),
            onConfirm = {
                model.note(task, it)
                close()
            },
            onDismiss = close
        )
    }
    photoState.taskId?.let { taskId ->
        PhotosDialog(
            title = state.tasks.firstOrNull { it.id == taskId }?.title.orEmpty(),
            chosen = photoState.drafts,
            model = photos
        )
    }
    viewed?.let { photo ->
        ReceiptViewer(stringResource(R.string.prep_photo), photo.mimeType, { photos.open(photo) }) {
            viewed =
                null
        }
    }
    state.shopped?.let { answer ->
        ShoppedDialog(
            answer = answer,
            name = state.stock.item(answer.itemId)?.name.orEmpty(),
            line = answer.lineId?.let { id -> state.stock.shopping.firstOrNull { it.id == id } },
            canFlag = state.canTick && state.tasks.firstOrNull { it.id == answer.taskId }?.flag == null,
            onDone = model::forgetShopped,
            onOpenList = { flag ->
                model.forgetShopped(flag)
                onShoppingLine(answer.lineId)
            }
        )
    }
    if (adding) {
        AddTaskDialog(
            zones = state.zones.map { it.name },
            fixedZone = name,
            busy = submit.busy,
            error = submit.error,
            onAdd = model::addTask,
            onDismiss = { adding = false }
        )
    }
}

@Composable
private fun TaskRow(
    task: PrepTask,
    product: TrackedItem?,
    listed: Boolean,
    shopping: Boolean,
    onProduct: (String) -> Unit,
    onShop: () -> Unit,
    photos: List<Receipt>,
    pendingPhotos: Int,
    openPhoto: suspend (Receipt) -> File?,
    onPhoto: (Receipt) -> Unit,
    canTick: Boolean,
    sending: Boolean,
    onToggle: () -> Unit,
    onEdit: (Editing) -> Unit,
    onClearFlag: () -> Unit,
    onBackToDo: () -> Unit
) {
    val toggleState = when (task.state) {
        TaskState.TODO -> ToggleableState.Off
        TaskState.DONE -> ToggleableState.On
        TaskState.NOT_APPLICABLE -> ToggleableState.Indeterminate
    }
    val stateWords = stringResource(task.state.label)
    val sendingWords = stringResource(R.string.prep_sending)
    val rowModifier = if (canTick) {
        Modifier.toggleable(
            value = task.state != TaskState.TODO,
            enabled = !sending,
            role = Role.Checkbox,
            onValueChange = { onToggle() }
        )
    } else {
        Modifier
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .semantics(mergeDescendants = true) {
                    stateDescription = if (sending) "$stateWords, $sendingWords" else stateWords
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                rowModifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    if (canTick) {
                        TriStateCheckbox(state = toggleState, onClick = null)
                    } else {
                        ReadOnlyState(task.state)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.LineThrough.takeIf {
                            task.state ==
                                TaskState.NOT_APPLICABLE
                        },
                        color = if (task.state == TaskState.TODO) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    task.help?.let { Explanation(it) }
                    Details(task, sending)
                }
            }
            if (canTick) {
                TaskMenu(
                    task,
                    enabled = !sending,
                    onEdit = onEdit,
                    onClearFlag = onClearFlag,
                    onBackToDo = onBackToDo
                )
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
        if (photos.isNotEmpty() || pendingPhotos > 0) {
            PhotoLine(photos, pendingPhotos, openPhoto, onPhoto)
        }
        if (product != null) {
            ProductLine(product, task.title, listed, shopping, { onProduct(product.item.id) }, onShop)
        }
    }
}

/**
 * The product a task is about, as the stock has it now: tapping the level opens its sheet. The button puts
 * it on the shopping list, or shows that it is there already.
 */
@Composable
private fun ProductLine(
    product: TrackedItem,
    title: String,
    listed: Boolean,
    shopping: Boolean,
    onProduct: () -> Unit,
    onShop: () -> Unit
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 60.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        ProductLevelChip(product, title, onProduct)
        TextButton(onClick = onShop, enabled = !shopping, modifier = Modifier.heightIn(min = 48.dp)) {
            if (shopping) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    painterResource(R.drawable.ic_cart),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (listed) R.string.prep_shop_listed else R.string.prep_shop_add))
        }
    }
}

/** The task's photos, small; touching one opens it full screen. */
@Composable
private fun PhotoLine(
    photos: List<Receipt>,
    pending: Int,
    open: suspend (Receipt) -> File?,
    onOpen: (Receipt) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 60.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        photos.forEach { photo ->
            val file by produceState<File?>(null, photo.id) { value = open(photo) }
            ReceiptThumbnail(
                file,
                photo.mimeType,
                stringResource(R.string.prep_photo),
                Modifier
                    .size(64.dp)
                    .clickable(onClickLabel = stringResource(R.string.prep_photo_open)) { onOpen(photo) }
            )
        }
        if (pending > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
                Text(
                    pluralStringResource(R.plurals.prep_photos_sending, pending, pending),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The manager chooses one or more photos, from the camera or the gallery. Never required. */
@Composable
private fun PhotosDialog(title: String, chosen: List<DraftReceipt>, model: PrepPhotosViewModel) {
    AlertDialog(
        onDismissRequest = model::cancel,
        title = { Text(stringResource(R.string.prep_photos_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Explanation(stringResource(R.string.prep_photos_help))
                ReceiptPicker(
                    chosen,
                    model.drafts,
                    prominent = false,
                    documents = false,
                    takeText = stringResource(R.string.prep_photo_take)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = model::send, enabled = chosen.isNotEmpty()) {
                Text(stringResource(R.string.prep_photos_send))
            }
        },
        dismissButton = { TextButton(onClick = model::cancel) { Text(stringResource(R.string.cancel)) } }
    )
}

/** What the manager reads before marking the task "à traiter", if the product is missing. */
@Composable
private fun ShoppedDialog(
    answer: Shopped,
    name: String,
    line: ShoppingItem?,
    canFlag: Boolean,
    onDone: (flagMissing: Boolean) -> Unit,
    onOpenList: (flagMissing: Boolean) -> Unit
) {
    var flag by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = {
            Text(
                stringResource(
                    if (answer.added) R.string.prep_shop_added_title else R.string.prep_shop_already_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when {
                        answer.added -> stringResource(R.string.prep_shop_added_text, name)
                        line?.state == ShoppingState.BOUGHT -> stringResource(
                            R.string.prep_shop_bought_text,
                            name
                        )
                        else -> stringResource(R.string.prep_shop_to_buy_text, name)
                    }
                )
                if (canFlag) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = flag, role = Role.Switch) { flag = it },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.prep_shop_flag), modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = flag, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDone(canFlag && flag)
            }) { Text(stringResource(R.string.prep_shop_done)) }
        },
        dismissButton = {
            TextButton(onClick = { onOpenList(canFlag && flag) }) {
                Text(
                    stringResource(
                        if (answer.lineId !=
                            null
                        ) {
                            R.string.prep_shop_open_line
                        } else {
                            R.string.prep_shop_open_list
                        }
                    )
                )
            }
        }
    )
}

@Composable
private fun Details(task: PrepTask, sending: Boolean) {
    val hasBadges = !task.isRequired || task.state == TaskState.NOT_APPLICABLE || task.isFlagged || sending
    if (hasBadges) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (sending) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.prep_sending),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (task.isFlagged) {
                PrepBadge(
                    stringResource(R.string.prep_flag_badge, stringResource(task.flag!!.label)),
                    R.drawable.ic_flag,
                    Tones.AMBER
                )
            }
            if (task.state == TaskState.NOT_APPLICABLE) {
                PrepBadge(stringResource(R.string.prep_task_na), R.drawable.ic_block, Tones.VIOLET)
            }
            if (!task.isRequired) {
                Text(
                    stringResource(R.string.prep_optional),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
    }
    task.naReason?.let { Explanation(stringResource(R.string.prep_na_because, it)) }
    task.note?.let { Explanation(stringResource(R.string.prep_note_shown, it)) }
}

/** The owner reads the state: an icon with its words, never a box that looks tickable. */
@Composable
private fun ReadOnlyState(state: TaskState) {
    val (icon, tint) = when (state) {
        TaskState.DONE -> R.drawable.ic_check to Tones.GREEN.current.content
        TaskState.NOT_APPLICABLE -> R.drawable.ic_block to Tones.VIOLET.current.content
        TaskState.TODO -> R.drawable.ic_clock to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
}

@Composable
private fun TaskMenu(
    task: PrepTask,
    enabled: Boolean,
    onEdit: (Editing) -> Unit,
    onClearFlag: () -> Unit,
    onBackToDo: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val described = stringResource(R.string.prep_task_menu, task.title)
    Box {
        IconButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription =
                    described
            }
        ) {
            Icon(painterResource(R.drawable.ic_more), contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (task.state == TaskState.NOT_APPLICABLE) {
                MenuItem(R.string.prep_menu_back_to_do, R.drawable.ic_undo) {
                    open = false
                    onBackToDo()
                }
            } else {
                MenuItem(R.string.prep_menu_na, R.drawable.ic_block) {
                    open = false
                    onEdit(Editing.NOT_APPLICABLE)
                }
            }
            MenuItem(
                if (task.isFlagged) R.string.prep_menu_flag_change else R.string.prep_menu_flag,
                R.drawable.ic_flag
            ) {
                open = false
                onEdit(Editing.FLAG)
            }
            if (task.isFlagged) {
                MenuItem(R.string.prep_menu_unflag, R.drawable.ic_close) {
                    open = false
                    onClearFlag()
                }
            }
            MenuItem(R.string.prep_menu_photos, R.drawable.ic_camera) {
                open = false
                onEdit(Editing.PHOTOS)
            }
            MenuItem(
                if (task.note ==
                    null
                ) {
                    R.string.prep_menu_note_add
                } else {
                    R.string.prep_menu_note_edit
                },
                R.drawable.ic_comment
            ) {
                open = false
                onEdit(Editing.NOTE)
            }
        }
    }
}

@Composable
private fun MenuItem(text: Int, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        },
        onClick = onClick
    )
}

@Composable
private fun TextDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FormField(
                text,
                { text = it },
                label,
                capitalization = KeyboardCapitalization.Sentences,
                singleLine = false
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun FlagDialog(current: FlagReason?, onConfirm: (FlagReason) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(current ?: FlagReason.MISSING_PRODUCT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.prep_flag_title)) },
        text = {
            Column {
                Explanation(stringResource(R.string.prep_flag_help))
                FlagReason.entries.forEach { reason ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = reason == chosen, role = Role.RadioButton) {
                                chosen =
                                    reason
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = reason == chosen, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(reason.label))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(chosen) }) { Text(stringResource(R.string.prep_flag_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** A task added to this preparation only. [fixedZone] is the room of the screen it was asked from. */
@Composable
fun AddTaskDialog(
    zones: List<String>,
    fixedZone: String?,
    busy: Boolean,
    error: AppError?,
    onAdd: (zone: String, title: String, isRequired: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var zone by rememberSaveable { mutableStateOf(fixedZone.orEmpty()) }
    var title by rememberSaveable { mutableStateOf("") }
    var required by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.prep_add_task)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    title,
                    { title = it },
                    stringResource(R.string.prep_field_task),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = error.takeIf { it == AppError.TITLE_REQUIRED }
                )
                if (fixedZone == null) {
                    FormField(
                        zone,
                        { zone = it },
                        stringResource(R.string.prep_field_zone),
                        capitalization = KeyboardCapitalization.Sentences,
                        error = error.takeIf { it == AppError.ZONE_REQUIRED }
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        zones.forEach { name ->
                            FilterChip(selected = name == zone, onClick = {
                                zone = name
                            }, label = { Text(name) })
                        }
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
                PrepError(error.takeUnless { it == AppError.TITLE_REQUIRED || it == AppError.ZONE_REQUIRED })
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(zone, title, required) }, enabled = !busy) {
                Text(stringResource(R.string.prep_add_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private val TaskState.label: Int
    get() = when (this) {
        TaskState.TODO -> R.string.prep_task_todo
        TaskState.DONE -> R.string.prep_task_done
        TaskState.NOT_APPLICABLE -> R.string.prep_task_na
    }
