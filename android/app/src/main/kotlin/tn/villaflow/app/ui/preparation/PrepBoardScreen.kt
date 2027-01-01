package tn.villaflow.app.ui.preparation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CloseSummary
import tn.villaflow.app.domain.PrepPoints
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.PrepTask
import tn.villaflow.app.domain.PrepZone
import tn.villaflow.app.ui.components.ConfirmDialog
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaOutlinedButton
import tn.villaflow.app.ui.day
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.theme.Tones

/** The board of one preparation: where it stands, what is flagged, and the rooms. */
@Composable
fun PrepBoardScreen(
    onBack: () -> Unit,
    onZone: (sessionId: String, zone: String) -> Unit,
    onEdit: (sessionId: String) -> Unit,
    model: PrepSessionViewModel = hiltViewModel()
) {
    val state by model.state.collectAsStateWithLifecycle()
    val submit by model.submit.collectAsStateWithLifecycle()
    var closing by rememberSaveable { mutableStateOf(false) }
    var reopening by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(submit.done) { if (submit.done) adding = false }
    TitledScreen(stringResource(R.string.prep_title), onBack) {
        if (!state.loaded) return@TitledScreen LoadingRow()
        val session = state.session
            ?: return@TitledScreen EmptyState(
                R.drawable.ic_checklist,
                stringResource(R.string.error_prep_not_found)
            )
        Header(session, state, onEdit = { onEdit(session.id) })
        PrepError(state.error ?: submit.error.takeUnless { adding })
        SectionCard {
            SectionTitle(stringResource(R.string.prep_progress_title))
            ProgressLine(state.progress)
        }
        Points(
            state.points,
            names = state.names,
            canResolve = state.canResolve,
            sending = state.sending,
            onResolve = model::resolve
        ) { onZone(session.id, it.zone) }
        Zones(state.zones) { onZone(session.id, it.name) }
        if (state.canAdd) {
            VillaOutlinedButton(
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
        Actions(session, state, submit.busy, onClose = { closing = true }, onReopen = { reopening = true })
    }
    if (state.session == null) return
    if (closing) {
        CloseDialog(state.summary, onConfirm = model::close, onDismiss = { closing = false })
    }
    if (reopening) {
        ConfirmDialog(
            title = stringResource(R.string.prep_reopen_title),
            text = stringResource(R.string.prep_reopen_text),
            confirm = stringResource(R.string.prep_reopen),
            onConfirm = model::reopen,
            onDismiss = { reopening = false }
        )
    }
    if (adding) {
        AddTaskDialog(
            zones = state.zones.map { it.name },
            fixedZone = null,
            busy = submit.busy,
            error = submit.error,
            onAdd = model::addTask,
            onDismiss = { adding = false }
        )
    }
}

@Composable
private fun Header(session: PrepSession, state: PrepScreenState, onEdit: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                session.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            StateBadge(session)
        }
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_calendar),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.prep_arrival), style = MaterialTheme.typography.labelLarge)
                Text(
                    session.checkinText(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (session.isOpen) Explanation(session.countdown(state.today))
                session.checkoutText()?.let { departure ->
                    Text(
                        stringResource(R.string.prep_departure),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        departure,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        session.note?.let { Explanation(it) }
        if (!session.isOpen) {
            session.closedAt?.let { Explanation(stringResource(R.string.prep_ready_since, it.label())) }
        }
        if (session.isOpen) {
            TextButton(onClick = onEdit, modifier = Modifier.align(Alignment.End)) {
                Icon(
                    painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.prep_edit_arrival))
            }
        }
    }
}

/** "À traiter", each with its "Correction traitée" button, then "Traités": nothing is erased. */
@Composable
private fun Points(
    points: PrepPoints,
    names: Map<String, String>,
    canResolve: Boolean,
    sending: Set<String>,
    onResolve: (PrepTask) -> Unit,
    onOpen: (PrepTask) -> Unit
) {
    Flagged(points.toDeal, canResolve, sending, onResolve, onOpen)
    Dealt(points.dealt, names, onOpen)
}

@Composable
private fun Dealt(tasks: List<PrepTask>, names: Map<String, String>, onOpen: (PrepTask) -> Unit) {
    if (tasks.isEmpty()) return
    SectionCard(spacing = 4.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = Tones.GREEN.current.content,
                modifier = Modifier.size(20.dp)
            )
            SectionTitle(stringResource(R.string.prep_dealt_title, tasks.size))
        }
        tasks.forEachIndexed { index, task ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(task) }
                    .heightIn(min = 56.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Explanation(
                        listOfNotNull(task.zone, task.resolved?.let { stringResource(it.label) })
                            .joinToString(" · ")
                    )
                    val at = task.resolvedAt?.day()?.shortDay()
                    val who = task.resolvedBy?.let(names::get)
                    if (at != null) {
                        Explanation(
                            if (who != null) {
                                stringResource(R.string.prep_dealt_by, who, at)
                            } else {
                                stringResource(R.string.prep_dealt_on, at)
                            }
                        )
                    }
                }
                Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
            }
        }
    }
}

@Composable
private fun Flagged(
    tasks: List<PrepTask>,
    canResolve: Boolean,
    sending: Set<String>,
    onResolve: (PrepTask) -> Unit,
    onOpen: (PrepTask) -> Unit
) {
    if (tasks.isEmpty()) return
    SectionCard(spacing = 4.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_flag),
                contentDescription = null,
                tint = Tones.AMBER.current.content,
                modifier = Modifier.size(20.dp)
            )
            SectionTitle(stringResource(R.string.prep_flagged_title, tasks.size))
        }
        tasks.forEachIndexed { index, task ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(task) }
                    .heightIn(min = 56.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Explanation(
                        listOfNotNull(
                            task.zone,
                            task.flag?.let {
                                stringResource(it.label)
                            }
                        ).joinToString(" · ")
                    )
                    task.note?.let { Explanation(it) }
                }
                Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
            }
            if (canResolve) {
                VillaOutlinedButton(
                    onClick = { onResolve(task) },
                    enabled = task.id !in sending,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(bottom = 8.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.prep_resolve), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Zones(zones: List<PrepZone>, onOpen: (PrepZone) -> Unit) {
    if (zones.isEmpty()) {
        SectionCard { Explanation(stringResource(R.string.prep_no_tasks)) }
        return
    }
    SectionCard(spacing = 4.dp) {
        SectionTitle(stringResource(R.string.prep_zones_title))
        zones.forEachIndexed { index, zone ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ZoneRow(zone) { onOpen(zone) }
        }
    }
}

@Composable
private fun ZoneRow(zone: PrepZone, onClick: () -> Unit) {
    val progress = zone.progress
    val done = zone.remaining == 0
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(zone.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            progress.fraction?.let { ProgressBar(it, if (done) Tones.GREEN else Tones.BLUE) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (done) {
                    PrepBadge(stringResource(R.string.prep_zone_done), R.drawable.ic_check, Tones.GREEN)
                } else {
                    Text(
                        pluralStringResource(R.plurals.prep_zone_remaining, zone.remaining, zone.remaining),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (zone.flagged > 0) {
                    PrepBadge(
                        pluralStringResource(R.plurals.prep_flagged_count, zone.flagged, zone.flagged),
                        R.drawable.ic_flag,
                        Tones.AMBER
                    )
                }
            }
        }
        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
    }
}

@Composable
private fun Actions(
    session: PrepSession,
    state: PrepScreenState,
    busy: Boolean,
    onClose: () -> Unit,
    onReopen: () -> Unit
) {
    when {
        session.isOpen ->
            PrimaryButton(stringResource(R.string.prep_close), onClose, busy = busy)
        else ->
            VillaOutlinedButton(
                onClick = onReopen,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.prep_reopen))
            }
    }
}

/** What a member reads before marking the villa ready. A flagged task never blocks. */
@Composable
private fun CloseDialog(summary: CloseSummary, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.prep_close_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    pluralStringResource(
                        R.plurals.prep_close_required_done,
                        summary.requiredDone,
                        summary.requiredDone
                    )
                )
                if (summary.requiredLeft > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.prep_close_required_left,
                            summary.requiredLeft,
                            summary.requiredLeft
                        ),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                if (summary.optionalLeft > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.prep_close_optional_left,
                            summary.optionalLeft,
                            summary.optionalLeft
                        )
                    )
                }
                if (summary.flagged > 0) {
                    Text(pluralStringResource(R.plurals.prep_close_flagged, summary.flagged, summary.flagged))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                enabled = summary.canClose
            ) { Text(stringResource(R.string.prep_close_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Announced by screen readers as soon as it appears, in the words of this module. */
@Composable
fun PrepError(error: AppError?, modifier: Modifier = Modifier) {
    if (error == null) return
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Text(
            stringResource(prepMessage(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error
        )
    }
}
