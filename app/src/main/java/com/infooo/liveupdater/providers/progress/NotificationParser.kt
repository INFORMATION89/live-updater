package com.infooo.liveupdater.providers.progress

import com.infooo.liveupdater.core.Outcome
import com.infooo.liveupdater.core.Reading
import com.infooo.liveupdater.providers.timers.isTimer
import com.infooo.liveupdater.providers.timers.parseTimer

const val MAX_FIELD_LENGTH = 512
private const val PERCENT_MAX = 100
private val ignoredCategories = setOf("alarm", "call", "missed_call", "msg", "email", "reminder", "event", "err", "sys", "recommendation", "promo", "social", "transport")
private val ignoredSubject = Regex("""\b(alarm|alarma|security alert|alerta de seguridad|verification code|código de verificación)\b""")
private val operation = Regex(
    """\b(download(?:ing|s)?|upload(?:ing|s)?|transferr?ing|transfer|back(?:ing)? up|backup|install(?:ing|ation)?|export(?:ing)?|descarg(?:a|ando)|sub(?:ida|iendo)|transf(?:erencia|iriendo)|copia de seguridad|instal(?:ación|ando)|export(?:ación|ando))\b""",
)
private val pause = Regex("""\b(paused|on hold|pausad[oa]|en pausa)\b""")
private val cancel = Regex("""\b(cancel(?:l)?ed|cancelad[oa])\b""")
private val complete = Regex("""\b(complete[d]?|finished|completad[oa]|finalizad[oa])\b""")
private val reset = Regex("""\b(timer reset|temporizador reiniciado)\b""")
private val percent = Regex("""(?<![\p{N}.,+-])(100|[1-9]?\d)\s*%(?!\p{N})""")

data class Snapshot(
    val packageName: String,
    val title: String = "",
    val text: String = "",
    val category: String? = null,
    val ongoing: Boolean = false,
    val native: Boolean = false,
    val groupSummary: Boolean = false,
    val privateSource: Boolean = false,
    val value: Int? = null,
    val max: Int? = null,
    val indeterminate: Boolean = false,
    val countdown: Boolean = false,
    val whenMs: Long = 0,
    val postedAtWall: Long? = null,
)

sealed interface Parsed {
    data class Active(val reading: Reading, val reset: Boolean = false) : Parsed
    data class Finished(val outcome: Outcome) : Parsed
    data object Reject : Parsed
}

class NotificationParser(private val ownPackage: String) {
    fun parse(source: Snapshot, wall: Long, elapsed: Long, excluded: Boolean = false): Parsed {
        if (source.packageName == ownPackage || source.groupSummary || source.native || excluded ||
            source.privateSource || source.category in ignoredCategories
        ) return Parsed.Reject
        val title = source.title.take(MAX_FIELD_LENGTH).lowercase()
        val message = source.text.take(MAX_FIELD_LENGTH).lowercase()
        val text = "$title $message"
        if (ignoredSubject.containsMatchIn(text)) return Parsed.Reject
        val paused = pause.containsMatchIn(title) || pause.containsMatchIn(message)
        if (isTimer(text)) {
            if (cancel.containsMatchIn(title) || cancel.matches(message.trim())) return Parsed.Finished(Outcome.CANCELED)
            if (complete.containsMatchIn(title) || complete.matches(message.trim())) return Parsed.Finished(Outcome.COMPLETED)
            val timer = parseTimer(text, wall, elapsed, source.countdown, source.whenMs, paused, source.postedAtWall)
            return if (timer != null && source.ongoing) Parsed.Active(timer, reset.containsMatchIn(title)) else Parsed.Reject
        }
        val structured = source.indeterminate || (source.value != null && source.max != null)
        if (!operation.containsMatchIn(text) && !(structured && source.category == "progress")) return Parsed.Reject
        if (cancel.containsMatchIn(title) || cancel.matches(message.trim())) return Parsed.Finished(Outcome.CANCELED)
        if (complete.containsMatchIn(title) || complete.matches(message.trim())) return Parsed.Finished(Outcome.COMPLETED)
        if (!source.ongoing) return Parsed.Reject
        if (source.indeterminate) return Parsed.Active(Reading.Progress(null, paused))
        if (source.max != null || source.value != null) {
            val max = source.max ?: return Parsed.Reject
            val value = source.value ?: return Parsed.Reject
            if (max <= 0 || value !in 0..max) return Parsed.Reject
            return Parsed.Active(Reading.Progress((value.toLong() * PERCENT_MAX / max).toInt(), paused))
        }
        val values = percent.findAll(text).map { it.groupValues[1].toInt() }.distinct().take(2).toList()
        val value = values.singleOrNull() ?: return Parsed.Reject
        return Parsed.Active(Reading.Progress(value, paused))
    }
}
