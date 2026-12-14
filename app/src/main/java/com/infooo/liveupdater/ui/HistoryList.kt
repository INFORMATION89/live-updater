package com.infooo.liveupdater.ui

import android.text.format.DateFormat
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.infooo.liveupdater.R
import com.infooo.liveupdater.core.Kind
import com.infooo.liveupdater.core.Outcome
import com.infooo.liveupdater.core.Variant
import com.infooo.liveupdater.data.HistoryEntry
import com.infooo.liveupdater.notifications.activityIcon
import com.infooo.liveupdater.notifications.activityTitle
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** Keeps the newest-first order of [entries] while splitting them by local calendar day. */
internal fun byDay(entries: List<HistoryEntry>, zone: ZoneId): Map<LocalDate, List<HistoryEntry>> =
    entries.groupBy { Instant.ofEpochMilli(it.endedAtMs).atZone(zone).toLocalDate() }

internal fun LazyListScope.historyDays(entries: List<HistoryEntry>) {
    byDay(entries, ZoneId.systemDefault()).forEach { (day, items) ->
        item("day-$day") { Heading(dayLabel(day)) }
        items(items, key = { it.generation }) { HistoryCard(it) }
    }
}

@Composable
private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
            .withLocale(LocalConfiguration.current.locales[0]).format(day)
    }
}

@Composable
private fun HistoryCard(entry: HistoryEntry) {
    val kind = Kind.entries.first { it.name == entry.kind }
    val variant = Variant.entries.firstOrNull { it.name == entry.variant }
    val outcome = when (Outcome.entries.first { it.name == entry.outcome }) {
        Outcome.COMPLETED -> R.string.completed
        Outcome.CANCELED -> R.string.canceled
        Outcome.ENDED_UNKNOWN -> R.string.unknown
    }
    val separator = stringResource(R.string.reading_separator)
    val locale = LocalConfiguration.current.locales[0]
    val watts = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(entry.endedAtMs))
    val average = entry.averageWatts?.let { stringResource(R.string.average, watts.format(it)) }
    val peak = entry.peakWatts?.let {
        stringResource(if (average == null) R.string.peak_only else R.string.peak, watts.format(it))
    }
    ActivityCard(activityIcon(kind, variant), stringResource(activityTitle(kind, variant)), merge = true) {
        Text(listOf(entry.appLabel, time).joinToString(separator))
        Text(listOf(stringResource(outcome), formatDuration(entry.durationMs, locale)).joinToString(separator))
        listOfNotNull(average, peak).takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(separator)) }
    }
}
