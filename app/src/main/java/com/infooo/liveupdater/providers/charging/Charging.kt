package com.infooo.liveupdater.providers.charging

import com.infooo.liveupdater.core.*

const val INTERACTIVE_MS = 5 * SECOND_MS
const val SLEEP_MS = 30 * SECOND_MS
private const val EMA_ALPHA = 0.25
private const val MICROWATTS_SCALE = 1_000_000_000.0
private const val MIN_MV = 2_000
private const val MAX_MV = 25_000
private const val MAX_CURRENT_UA = 30_000_000
private const val MIN_TEMP_TENTHS = -400
private const val MAX_TEMP_TENTHS = 1_000
private const val FULL_PERCENT = 100
private const val MAX_ETA_MS = 2 * 24 * 60 * MINUTE_MS

data class Sample(
    val at: Long,
    val level: Int,
    val scale: Int,
    val voltage: Int,
    val temperature: Int,
    val current: Int,
    val eta: Long,
    val plug: Plug?,
    /** Null when Android reports no usable battery status. */
    val charging: Boolean?,
    val full: Boolean,
    val interactive: Boolean,
) {
    val percent: Int? get() = if (scale > 0 && level in 0..scale) {
        (level.toLong() * FULL_PERCENT / scale).toInt()
    } else null
    val voltageMv: Int? get() = voltage.takeIf { it in MIN_MV..MAX_MV }
    val watts: Double? get() = voltageMv?.let { mv ->
        if (charging == true && current in 1..MAX_CURRENT_UA) current.toDouble() * mv / MICROWATTS_SCALE else null
    }
    val etaMs: Long? get() = eta.takeIf { charging == true && it in 1..MAX_ETA_MS }
    val interval: Long get() = if (interactive && charging != false) INTERACTIVE_MS else SLEEP_MS
}

class Charging(private val packageName: String, private val label: String) {
    private var lastSample: Sample? = null
    private var lastValidAt: Long? = null
    private var smoothed: Double? = null
    private var peak: Double? = null
    private var integrated = 0.0
    private var measuredMs = 0L
    private var lastReading: Reading.Charging? = null

    fun sample(sample: Sample): ProviderEvent? {
        val previous = lastSample
        val gap = previous?.let { sample.at - it.at }
        val previousWatts = previous?.watts
        val watts = sample.watts
        if (gap != null && gap in 1..(previous.interval * 2) &&
            previousWatts != null && watts != null && sample.plug != null && !sample.full
        ) {
            integrated += (previousWatts + watts) / 2.0 * gap
            measuredMs += gap
        }
        if (sample.plug == null || sample.full) {
            val result = lastReading?.let {
                ProviderEvent.Ended(KEY, if (sample.full) Outcome.COMPLETED else Outcome.ENDED_UNKNOWN, it)
            }
            reset()
            return result
        }
        // A dropout keeps the last smoothed value for two intervals; a known pause drops it at once.
        val lastAt = lastValidAt
        if (sample.charging == false ||
            (lastAt != null && sample.at - lastAt > (previous?.interval ?: sample.interval) * 2)
        ) smoothed = null
        if (watts != null) {
            smoothed = smoothed?.let { it + EMA_ALPHA * (watts - it) } ?: watts
            peak = maxOf(peak ?: watts, watts)
            lastValidAt = sample.at
        }
        lastSample = sample
        val reading = Reading.Charging(
            sample.percent, smoothed, sample.voltageMv,
            sample.temperature.takeIf { it in MIN_TEMP_TENTHS..MAX_TEMP_TENTHS },
            sample.etaMs, sample.plug, sample.interactive,
            if (measuredMs > 0) integrated / measuredMs else null, peak,
            // Unknown status neither pauses nor resumes; a session needs a first known status.
            sample.charging?.not() ?: lastReading?.paused ?: return null,
        )
        lastReading = reading
        return ProviderEvent.Observed(Observation(KEY, packageName, label, reading))
    }

    /** Sampling interval of the latest sample, if there is one. */
    val interval: Long? get() = lastSample?.interval

    /** A reading older than two sampling intervals is unavailable rather than current. */
    fun expire(now: Long): ProviderEvent? {
        val sample = lastSample ?: return null
        val reading = lastReading ?: return null
        val limit = sample.interval * 2
        // A held value ages from the sample that measured it.
        val stale = reading.copy(
            watts = reading.watts.takeIf { now - (lastValidAt ?: sample.at) <= limit },
            etaMs = reading.etaMs.takeIf { now - sample.at <= limit },
        )
        if (stale == reading) return null
        lastReading = stale
        return ProviderEvent.Observed(Observation(KEY, packageName, label, stale))
    }

    fun reset() {
        lastSample = null
        lastValidAt = null
        smoothed = null
        peak = null
        integrated = 0.0
        measuredMs = 0
        lastReading = null
    }

    companion object {
        const val KEY = "charging"
    }
}
