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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.message
import tn.villaflow.app.ui.operations.OperationTile
import tn.villaflow.app.ui.stocks.quantityText
import tn.villaflow.app.ui.stocks.visual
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

/** The check-out in the same words, or null when none was given. */
@Composable
fun PrepSession.checkoutText(): String? {
    val date = checkoutDate ?: return null
    return checkoutTime?.let { stringResource(R.string.prep_checkin_at, date.longDay(), it.hourText()) }
        ?: date.longDay()
}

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
    val title = when (change.action) {
        PrepChangeAction.CLOSE -> stringResource(R.string.journal_prep_ready, change.author)
        PrepChangeAction.REOPEN -> stringResource(R.string.journal_prep_reopened, change.author)
    }
    val detail = stringResource(
        R.string.journal_prep_detail,
        entry.session.title,
        entry.session.checkinDate.shortDay()
    )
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
            Explanation(detail)
        }
        Explanation(change.at.time())
    }
}

/**
 * "3 rouleaux · Stock faible": the quantity, then the level with its icon, never its colour alone. The
 * product's name comes first when the task's [title] does not already say it.
 */
@Composable
fun ProductLevelChip(product: TrackedItem, title: String, onClick: () -> Unit) {
    val visual = product.level.visual
    val tone = visual.tone.current
    val quantity = quantityText(product.quantity, product.item.content.unit)
    val level = stringResource(visual.label)
    val described = stringResource(R.string.prep_product_chip, product.item.name, quantity, level)
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                if (title.contains(product.item.name, ignoreCase = true)) {
                    quantity
                } else {
                    stringResource(R.string.prep_product_chip_text, product.item.name, quantity)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                painterResource(visual.icon),
                contentDescription = null,
                tint = tone.content,
                modifier = Modifier.size(16.dp)
            )
        },
        trailingIcon = {
            Text(
                level,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tone.content
            )
        },
        colors = AssistChipDefaults.assistChipColors(containerColor = tone.container),
        border = null,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = described }
    )
}
