package com.infooo.liveupdater.providers.timers

import com.infooo.liveupdater.core.MINUTE_MS
import com.infooo.liveupdater.core.Phase
import com.infooo.liveupdater.core.Reading
import com.infooo.liveupdater.core.SECOND_MS

private const val MAX_DURATION_MS = 24 * 60 * MINUTE_MS
private val label = Regex("""\b(timer|temporizador|cuenta regresiva|pomodoro|remaining (?:focus|break) time)\b""")
private val focus = Regex("""\b(focus|concentración|enfoque)\b""")
private val rest = Regex("""\b(break|descanso)\b""")
private val countdown = Regex(
    // Rejects extra groups ("1:02:03:04") and clock times ("5:30 pm").
    """(?:time (?:remaining|left)|remaining time|tiempo restante)\s*:?\s*(?:(\d{1,2}):)?(\d{1,2}):([0-5]\d)(?![\d:])(?!\s*[ap]\.?\s?m(?!\p{L}))""",
)

internal fun isTimer(text: String) = label.containsMatchIn(text)

internal fun parseTimer(
    text: String,
    wallNow: Long,
    elapsedNow: Long,
    countsDown: Boolean,
    whenMs: Long,
    paused: Boolean,
    postedAtWall: Long?,
): Reading.Timer? {
    if (!isTimer(text)) return null
    val phase = when {
        rest.containsMatchIn(text) -> Phase.BREAK
        focus.containsMatchIn(text) -> Phase.FOCUS
        else -> Phase.TIMER
    }
    if (paused) return Reading.Timer(phase, null)
    val remainingMs = if (countsDown) whenMs - wallNow else {
        val match = countdown.find(text) ?: return null
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val minutes = match.groupValues[2].toInt()
        val seconds = match.groupValues[3].toInt()
        // With an hours field, minutes must be a two-digit value under one hour.
        if (match.groups[1] != null && (minutes >= 60 || match.groupValues[2].length != 2)) return null
        val offered = (hours * 60 + minutes) * MINUTE_MS + seconds * SECOND_MS
        val age = postedAtWall?.let { (wallNow - it).coerceAtLeast(0) } ?: 0
        offered - age
    }
    return if (remainingMs in 1..MAX_DURATION_MS) Reading.Timer(phase, elapsedNow + remainingMs) else null
}
