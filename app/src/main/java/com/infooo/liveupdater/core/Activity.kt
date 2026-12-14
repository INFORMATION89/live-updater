package com.infooo.liveupdater.core

enum class Kind { CHARGING, PROGRESS, TIMER }
enum class Outcome { COMPLETED, CANCELED, ENDED_UNKNOWN }
enum class Phase { TIMER, FOCUS, BREAK }
enum class Pill { WATTS, PERCENT, TIME }
enum class Operation { DOWNLOAD, UPLOAD, OTHER }
enum class Plug { AC, USB, WIRELESS, DOCK, OTHER }
/** What distinguishes one activity of a kind from another, for its icon and title. */
enum class Variant { DOWNLOAD, UPLOAD, FOCUS, BREAK }

sealed interface Reading {
    val kind: Kind
    val paused: Boolean

    data class Progress(
        val percent: Int?,
        override val paused: Boolean = false,
        val operation: Operation = Operation.OTHER,
    ) : Reading {
        override val kind = Kind.PROGRESS
    }

    data class Timer(
        val phase: Phase,
        val deadline: Long?,
    ) : Reading {
        override val kind = Kind.TIMER
        override val paused = deadline == null
    }

    data class Charging(
        val percent: Int?,
        val watts: Double?,
        val voltageMv: Int?,
        val temperatureTenths: Int?,
        val etaMs: Long?,
        val plug: Plug,
        val interactive: Boolean,
        val averageWatts: Double?,
        val peakWatts: Double?,
        override val paused: Boolean,
    ) : Reading {
        override val kind = Kind.CHARGING
    }
}

val Reading.variant: Variant?
    get() = when (this) {
        is Reading.Progress -> when (operation) {
            Operation.DOWNLOAD -> Variant.DOWNLOAD
            Operation.UPLOAD -> Variant.UPLOAD
            Operation.OTHER -> null
        }
        is Reading.Timer -> when (phase) {
            Phase.FOCUS -> Variant.FOCUS
            Phase.BREAK -> Variant.BREAK
            Phase.TIMER -> null
        }
        is Reading.Charging -> null
    }

/** Android removes a timer update at its deadline on its own clock, so "about now" counts as past. */
fun timerExpired(deadline: Long, now: Long) = now >= deadline - TIMER_TOLERANCE_MS

data class Observation(
    val key: String,
    val packageName: String,
    val label: String,
    val reading: Reading,
    val reset: Boolean = false,
)

data class Session(
    val observation: Observation,
    val generation: String,
    val startedAt: Long,
    val startedWall: Long,
    /** The user dismissed this generation; it stays dismissed until a new activity starts. */
    val suppressed: Boolean = false,
    /** The source still exists but currently offers nothing this app should present. */
    val held: Boolean = false,
    /** Monotonic time at which observation was lost, or null while the source is observed. */
    val lostAt: Long? = null,
) {
    /** Live Updates only: anything not presentable has no notification at all. */
    val presentable: Boolean
        get() = !suppressed && !held && lostAt == null && !observation.reading.paused
}

data class Terminal(val session: Session, val outcome: Outcome, val durationMs: Long)

sealed interface ProviderEvent {
    data class Observed(val value: Observation) : ProviderEvent
    data class Ended(val key: String, val outcome: Outcome, val charging: Reading.Charging? = null) : ProviderEvent
}

fun interface ActivityProvider {
    fun emit(event: ProviderEvent)
}

const val SECOND_MS = 1_000L
private const val TIMER_TOLERANCE_MS = 500L
const val MINUTE_MS = 60 * SECOND_MS
const val RETENTION_MS = 7 * 24 * 60 * MINUTE_MS
