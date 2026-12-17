package tn.villaflow.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import tn.villaflow.app.R

private val villaZone = ZoneId.of("Africa/Tunis")
private val day = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private val dayAndYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRENCH)
private val dayAndTime = DateTimeFormatter.ofPattern("d MMM yyyy 'à' HH:mm", Locale.FRENCH)
private val hour = DateTimeFormatter.ofPattern("HH:mm", Locale.FRENCH)
private val monthAlone = DateTimeFormatter.ofPattern("MMMM", Locale.FRENCH)
private val monthShort = DateTimeFormatter.ofPattern("MMM", Locale.FRENCH)
private val monthAndYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH)

fun YearMonth.label(): String = format(monthAndYear)

fun YearMonth.monthName(): String = format(monthAlone)

fun YearMonth.shortName(): String = format(monthShort)

fun Instant.day(): LocalDate = atZone(villaZone).toLocalDate()

fun Instant.time(): String = atZone(villaZone).format(hour)

fun LocalDate.label(): String = format(dayAndYear)

fun Instant.label(): String = atZone(villaZone).format(dayAndTime)

/** "Aujourd'hui, 16 déc.", "Hier, 15 déc.", "12 déc.", and the year once it is not this one. */
@Composable
fun LocalDate.relativeTo(today: LocalDate): String = when {
    this == today -> stringResource(R.string.day_today, format(day))
    this == today.minusDays(1) -> stringResource(R.string.day_yesterday, format(day))
    year == today.year -> format(day)
    else -> format(dayAndYear)
}

fun villaToday(): LocalDate = LocalDate.now(villaZone)
