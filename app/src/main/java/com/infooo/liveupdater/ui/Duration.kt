package com.infooo.liveupdater.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale

/** Localized hours, minutes and seconds, without zero units. */
internal fun formatDuration(durationMs: Long, locale: Locale): String {
    val seconds = durationMs / 1_000
    val parts = listOf(
        Measure(seconds / 3_600, MeasureUnit.HOUR),
        Measure(seconds / 60 % 60, MeasureUnit.MINUTE),
        Measure(seconds % 60, MeasureUnit.SECOND),
    ).filter { it.number.toLong() != 0L }.ifEmpty { listOf(Measure(0, MeasureUnit.SECOND)) }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(*parts.toTypedArray())
}
