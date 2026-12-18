package tn.villaflow.app.ui.preparation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.FlagReason
import tn.villaflow.app.domain.HistoryEntry
import tn.villaflow.app.domain.PrepChangeAction
import tn.villaflow.app.domain.PrepProgress
import tn.villaflow.app.domain.PrepSession
import tn.villaflow.app.domain.TaskState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.message
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.theme.Tones
import tn.villaflow.app.ui.time

private val longDayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)
private val shortDayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.FRENCH)

@get:StringRes
val FlagReason.label: Int
    get() = when (this) {
        FlagReason.MISSING_PRODUCT -> R.string.prep_flag_missing_product
        FlagReason.REPAIR -> R.string.prep_flag_repair
        FlagReason.INTERVENTION -> R.string.prep_flag_intervention
        FlagReason.OTHER -> R.string.prep_flag_other
    }

fun LocalDate.longDay(): String = format(longDayFormat).replaceFirstChar(Char::uppercase)

/** "mardi 22 décembre", inside a sentence. */
fun LocalDate.dayInSentence(): String = format(longDayFormat)

fun LocalDate.shortDay(): String = format(shortDayFormat)

fun LocalTime.hourText(): String = format(hourFormat)

/** "Lundi 22 décembre à 15:00", or without the time when none was given. */
@Composable
fun PrepSession.checkinText(): String = checkinTime?.let {
    stringResource(R.string.prep_checkin_at, checkinDate.longDay(), it.hourText())
} ?: checkinDate.longDay()

/** "Aujourd'hui", "Demain", "Dans 4 jours", "Passée depuis 2 jours". */
@Composable
fun PrepSession.countdown(today: LocalDate): String {
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, checkinDate).toInt()
    return when {
        days == 0 -> stringResource(R.string.prep_checkin_today)
        days == 1 -> stringResource(R.string.prep_checkin_tomorrow)
        days > 1 -> pluralStringResource(R.plurals.prep_checkin_in, days, days)
        else -> pluralStringResource(R.plurals.prep_checkin_past, -days, -days)
    }
}

/** The messages of this module say "tâche" or "préparation" where the general ones say "opération". */
@StringRes
fun prepMessage(error: AppError): Int = when (error) {
    AppError.VERSION_CONFLICT -> R.string.error_prep_conflict
    AppError.NOT_FOUND -> R.string.error_prep_not_found
    else -> error.message
}

/** A bar and its words: "12 sur 27 tâches obligatoires". The words carry it for screen readers. */
@Composable
fun ProgressLine(progress: PrepProgress, modifier: Modifier = Modifier) {
    val fraction = progress.fraction
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (fraction != null) {
            ProgressBar(fraction, if (progress.isComplete) Tones.GREEN else Tones.BLUE)
            Text(
                pluralStringResource(R.plurals.prep_progress, progress.total, progress.done, progress.total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Explanation(stringResource(R.string.prep_no_required))
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, tone: Tones, modifier: Modifier = Modifier) {
    val colors = tone.current
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics {}
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.content)
            )
        }
    }
}

/** A small label with an icon: never a colour alone. */
@Composable
fun PrepBadge(text: String, @DrawableRes icon: Int, tone: Tones) {
    val colors = tone.current
    Row(
        Modifier
            .background(colors.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = colors.content,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.content
        )
    }
}

@Composable
fun StateBadge(session: PrepSession) {
    if (session.isOpen) {
        PrepBadge(stringResource(R.string.prep_state_in_progress), R.drawable.ic_clock, Tones.BLUE)
    } else {
        PrepBadge(stringResource(R.string.prep_state_ready), R.drawable.ic_check, Tones.GREEN)
    }
}

/** One line of the general history, in a neutral tone: who did what, nothing more. */
@Composable
fun PrepHistoryRow(entry: HistoryEntry.OfPreparation, onClick: () -> Unit) {
    val change = entry.change
    val who = change.author
    val task = entry.task
    val after = change.after
    val title: String
    val detail: String?
    if (task == null) {
        title = when (change.action) {
            PrepChangeAction.CREATE -> stringResource(R.string.journal_prep_started, who)
            PrepChangeAction.CLOSE -> stringResource(R.string.journal_prep_closed, who)
            PrepChangeAction.REOPEN -> stringResource(R.string.journal_prep_reopened, who)
            PrepChangeAction.UPDATE -> stringResource(R.string.journal_prep_updated, who)
        }
        val before = change.before["checkin_date"]?.let(LocalDate::parse)
        val moved = after["checkin_date"]?.let(LocalDate::parse)
        detail = when {
            change.action == PrepChangeAction.CREATE ->
                stringResource(R.string.journal_prep_arrival, entry.session.checkinDate.shortDay())
            before != null && moved != null ->
                stringResource(R.string.journal_prep_moved, before.shortDay(), moved.shortDay())
            else -> null
        }
    } else {
        val state = TaskState.entries.firstOrNull { it.code == after["state"] }
        val flag = FlagReason.entries.firstOrNull { it.code == after["flag_reason"] }
        title = when {
            change.action == PrepChangeAction.CREATE ->
                stringResource(R.string.journal_prep_task_added, who, task.title)
            state == TaskState.DONE -> stringResource(R.string.journal_prep_task_done, who, task.title)
            state == TaskState.TODO -> stringResource(R.string.journal_prep_task_todo, who, task.title)
            state == TaskState.NOT_APPLICABLE -> stringResource(
                R.string.journal_prep_task_na,
                who,
                task.title
            )
            flag != null -> stringResource(R.string.journal_prep_task_flagged, who, task.title)
            "flag_reason" in after -> stringResource(R.string.journal_prep_task_unflagged, who, task.title)
            else -> stringResource(R.string.journal_prep_task_note, who, task.title)
        }
        detail = listOfNotNull(task.zone, flag?.let { stringResource(it.label) }).joinToString(" · ")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OperationTile(R.drawable.ic_checklist, Tones.TEAL)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (!detail.isNullOrEmpty()) Explanation(detail)
        }
        Explanation(change.at.time())
    }
}
