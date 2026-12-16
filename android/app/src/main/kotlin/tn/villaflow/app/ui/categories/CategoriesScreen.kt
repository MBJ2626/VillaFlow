package tn.villaflow.app.ui.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.ui.SubmitState
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.expenses.CategoryIcon
import tn.villaflow.app.ui.expenses.CategoryTile
import tn.villaflow.app.ui.expenses.visual
import tn.villaflow.app.ui.home.ActionRow

/** What the dialog is about: a category, or a new one. */
private data class Editing(val category: Category?)

@Composable
fun CategoriesScreen(
    session: SessionState.Ready,
    onBack: () -> Unit,
    model: CategoriesViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    val isOwner = session.me.role == Role.OWNER
    val canManage = isOwner || session.villa.managerCanManageCategories
    val open = { category: Category? ->
        model.forgetError()
        editing = Editing(category)
    }

    TitledScreen(stringResource(R.string.categories_title), onBack) {
        if (isOwner) {
            ManagerSwitch(session.villa.managerCanManageCategories, !submit.busy, model::letManagerChange)
        }
        if (!canManage) Explanation(stringResource(R.string.categories_read_only))
        if (editing == null) ErrorMessage(submit.error)
        if (state.error != null) {
            ErrorMessage(state.error)
            TextButton(onClick = model::load) { Text(stringResource(R.string.retry)) }
        }
        val all = state.categories
        if (all == null) {
            if (state.error == null) LoadingRow()
            return@TitledScreen
        }
        val (active, inactive) = all.partition { it.isActive }
        SectionCard(spacing = 4.dp) {
            active.forEachIndexed { index, category ->
                CategoryRow(category, onClick = { open(category) }.takeIf { canManage }) {
                    if (canManage) {
                        MoveButton(
                            R.drawable.ic_collapse,
                            R.string.categories_up,
                            category,
                            index > 0 && !submit.busy
                        ) {
                            model.move(category, -1)
                        }
                        MoveButton(
                            R.drawable.ic_expand,
                            R.string.categories_down,
                            category,
                            index < active.lastIndex && !submit.busy
                        ) { model.move(category, 1) }
                    }
                }
            }
            if (canManage) {
                ActionRow(R.drawable.ic_add, stringResource(R.string.categories_add)) {
                    open(null)
                }
            }
        }
        if (inactive.isNotEmpty()) {
            SectionCard(spacing = 4.dp) {
                SectionTitle(stringResource(R.string.categories_inactive))
                Explanation(stringResource(R.string.categories_inactive_text))
                inactive.forEach { category ->
                    CategoryRow(category, onClick = null) {
                        if (canManage) {
                            TextButton(onClick = {
                                model.setActive(category, true)
                            }, enabled = !submit.busy) {
                                Text(stringResource(R.string.categories_reactivate))
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { (category) ->
        CategoryDialog(
            category,
            submit,
            onSave = { name, icon -> model.save(category, name, icon) { editing = null } },
            onDeactivate = {
                editing = null
                if (category != null) model.setActive(category, false)
            },
            onDismiss = {
                model.forgetError()
                editing = null
            }
        )
    }
}

@Composable
private fun ManagerSwitch(allowed: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    SectionCard {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(allowed, enabled = enabled, role = SemanticsRole.Switch, onValueChange = onChange)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.categories_manager),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = allowed, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
private fun CategoryRow(category: Category, onClick: (() -> Unit)?, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .weight(1f)
                .then(
                    if (onClick == null) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.categories_edit),
                            role = SemanticsRole.Button,
                            onClick = onClick
                        )
                    }
                ).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryTile(category.visual, size = 36.dp)
            Text(category.name, style = MaterialTheme.typography.bodyLarge)
        }
        actions()
    }
}

@Composable
private fun MoveButton(icon: Int, label: Int, category: Category, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label, category.name))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    category: Category?,
    submit: SubmitState,
    onSave: (String, String) -> Unit,
    onDeactivate: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(category?.name.orEmpty()) }
    var icon by remember { mutableStateOf(category.visual) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (category == null) R.string.categories_new else R.string.categories_edit))
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FormField(
                    name,
                    { name = it },
                    stringResource(R.string.categories_name),
                    capitalization = KeyboardCapitalization.Sentences,
                    error = submit.error
                )
                Text(stringResource(R.string.categories_icon), style = MaterialTheme.typography.labelLarge)
                FlowRow {
                    CategoryIcon.entries.forEach { choice ->
                        IconToggleButton(
                            checked = choice == icon,
                            onCheckedChange = { icon = choice },
                            colors =
                            IconButtonDefaults.iconToggleButtonColors(
                                checkedContainerColor = MaterialTheme.colorScheme.primary,
                                checkedContentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) { Icon(painterResource(choice.icon), stringResource(choice.label)) }
                    }
                }
                if (category != null) {
                    TextButton(onClick = onDeactivate, enabled = !submit.busy) {
                        Text(stringResource(R.string.categories_deactivate))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, icon.key) }, enabled = !submit.busy) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
