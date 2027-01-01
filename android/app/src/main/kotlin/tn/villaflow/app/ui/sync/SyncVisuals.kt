package tn.villaflow.app.ui.sync

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import tn.villaflow.app.R
import tn.villaflow.app.domain.AmountsNote
import tn.villaflow.app.domain.LocalState
import tn.villaflow.app.domain.SyncState
import tn.villaflow.app.domain.SyncStatus
import tn.villaflow.app.domain.amountsNote
import tn.villaflow.app.ui.label
import tn.villaflow.app.ui.theme.Tone
import tn.villaflow.app.ui.theme.Tones

private val neutral: Tone
    @Composable get() =
        Tone(
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceContainerHighest
        )

@get:DrawableRes
private val SyncStatus.icon: Int
    get() =
        when (this) {
            SyncStatus.REFUSED, SyncStatus.STALE -> R.drawable.ic_warning
            SyncStatus.OFFLINE -> R.drawable.ic_cloud_off
            SyncStatus.WAITING, SyncStatus.UPDATING -> R.drawable.ic_clock
            SyncStatus.UP_TO_DATE -> R.drawable.ic_check
        }

private val SyncStatus.tone: Tone
    @Composable get() =
        when (this) {
            SyncStatus.REFUSED, SyncStatus.STALE -> Tones.AMBER.current
            SyncStatus.UP_TO_DATE -> Tones.GREEN.current
            else -> neutral
        }

@Composable
fun SyncState.label(): String = when (status) {
    SyncStatus.REFUSED -> pluralStringResource(R.plurals.sync_refused, refused, refused)
    SyncStatus.OFFLINE -> stringResource(R.string.sync_offline)
    SyncStatus.STALE -> stringResource(R.string.sync_stale)
    SyncStatus.WAITING -> stringResource(R.string.sync_waiting, waiting)
    SyncStatus.UPDATING -> stringResource(R.string.sync_updating)
    SyncStatus.UP_TO_DATE -> stringResource(R.string.sync_up_to_date)
}

/** Next to the name of the villa. Always there: "up to date" is worth knowing too. */
@Composable
fun SyncPill(state: SyncState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tone = state.status.tone
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = tone.container,
        contentColor = tone.content,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(painterResource(state.status.icon), contentDescription = null, Modifier.size(16.dp))
            Text(
                state.label(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Above the tabs, only when there is something to know. */
@Composable
fun SyncStrip(state: SyncState, onClick: () -> Unit) {
    if (state.status == SyncStatus.UP_TO_DATE || state.status == SyncStatus.UPDATING) return
    val tone = state.status.tone
    val label = state.label()
    val withCount = state.status == SyncStatus.OFFLINE && state.waiting > 0
    Row(
        Modifier
            .fillMaxWidth()
            .background(tone.container)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(painterResource(state.status.icon), null, Modifier.size(18.dp), tone.content)
        Text(
            if (withCount) stringResource(R.string.sync_offline_waiting, state.waiting) else label,
            style = MaterialTheme.typography.labelLarge,
            color = tone.content,
            modifier = Modifier.weight(1f)
        )
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tone.content)
    }
}

/** Above the home amounts while they are not the server's: they count what is not sent, or date from the last reading. */
@Composable
fun AmountsNoteLine(state: SyncState, onClick: () -> Unit) {
    val note = state.amountsNote() ?: return
    val text = when (note) {
        is AmountsNote.NotSent -> pluralStringResource(
            R.plurals.home_amounts_not_sent,
            note.count,
            note.count
        )
        is AmountsNote.ReadAt -> stringResource(R.string.home_amounts_read_at, note.at.label())
        AmountsNote.NeverRead -> stringResource(R.string.home_amounts_never_read)
    }
    val tone = if (note is AmountsNote.NotSent) neutral else state.status.tone
    Row(
        Modifier
            .fillMaxWidth()
            .background(tone.container, MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(painterResource(R.drawable.ic_clock), null, Modifier.size(18.dp), tone.content)
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = tone.content,
            modifier = Modifier.weight(1f)
        )
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tone.content)
    }
}

/** On an operation this phone has not sent yet. Nothing once the server has accepted it. */
@Composable
fun WaitingBadge(local: LocalState?) {
    if (local != LocalState.WAITING) return
    val tone = neutral
    Row(
        Modifier
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(painterResource(R.drawable.ic_clock), null, Modifier.size(14.dp), tone.content)
        Text(
            stringResource(R.string.waiting),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tone.content
        )
    }
}
