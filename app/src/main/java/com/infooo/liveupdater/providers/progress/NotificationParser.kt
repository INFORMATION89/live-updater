package com.infooo.liveupdater.providers.progress

import com.infooo.liveupdater.core.Operation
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
private val reset = Regex("""\b(timer reset|temporizador reiniciado)\b""")
private val download = Regex("""\b(download(?:ing|s)?|descarg(?:a|ando))\b""")
private val upload = Regex("""\b(upload(?:ing|s)?|sub(?:ida|iendo))\b""")

// Terminal wording must close its clause: "complete in 5 minutes" or "not complete" are not outcomes.
private const val CLAUSE_END = """(?:\s+(?:successfully|correctamente|con éxito))?\s*(?=$|[.!✓✔:,]|\s[-–—·|])"""
private val completed = Regex(
    """(?<![\p{L}-])(?:complete|completed|finished|completad[oa]|completa|finalizad[oa]|terminad[oa])(?!\p{L})$CLAUSE_END""" +
        """|^se (?:completó|ha completado|finalizó)(?!\p{L})""",
)
private val canceled = Regex(
    """(?<![\p{L}-])(?:canceled|cancelled|cancelad[oa])(?!\p{L})$CLAUSE_END|^se (?:canceló|ha cancelado)(?!\p{L})""",
)
private val negation = Regex(
    """(?<!\p{L})(?:not|no|never|isn['’]t|hasn['’]t|wasn['’]t|couldn['’]t|almost|nearly|will|when|until|sin|casi|aún|todavía|cuando|nunca)(?!\p{L})""",
)
// "Completed without errors" is success; any other mention of failure makes the outcome unknown.
private val cleanFinish = Regex("""(?<!\p{L})(?:without(?: any)? errors?|with no errors?|no errors?|sin errores)(?!\p{L})""")
private val failure = Regex(
    """(?<!\p{L})(?:fail(?:ed|s|ure)?|errors?|errores|unable|unsuccessful(?:ly)?|falló|fallid[oa]|fallo)(?!\p{L})""",
)
private val instruction = Regex("""(?<!\p{L})(?:to|para)\s+(?:be\s+)?(?:complete|completar|finish|finalizar)""")
private val partialCount = Regex("""(?<!\d)(\d+)\s*(?:of|de|/)\s*(\d+)(?!\d)""")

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
    /** Evidence for the operation and pausing only; never stored, logged or displayed. */
    val subText: String = "",
)

sealed interface Parsed {
    data class Active(val reading: Reading, val reset: Boolean = false) : Parsed
    data class Finished(val outcome: Outcome) : Parsed
    /** The source presents itself or forbids mirroring; this is not the end of the activity. */
    data object Yield : Parsed
    /** No usable evidence in this update; says nothing about whether the activity ended. */
    data object Reject : Parsed
}

class NotificationParser(private val ownPackage: String) {
    fun parse(source: Snapshot, wall: Long, elapsed: Long, excluded: Boolean = false): Parsed {
        if (source.packageName == ownPackage || source.groupSummary || excluded) return Parsed.Reject
        if (source.native || source.privateSource) return Parsed.Yield
        if (source.category in ignoredCategories) return Parsed.Reject
        val title = source.title.take(MAX_FIELD_LENGTH).lowercase()
        val message = source.text.take(MAX_FIELD_LENGTH).lowercase()
        val detail = source.subText.take(MAX_FIELD_LENGTH).lowercase()
        // Timers, percentages and outcomes read only the title and message.
        val text = "$title $message"
        if (ignoredSubject.containsMatchIn(text) || ignoredSubject.containsMatchIn(detail)) return Parsed.Reject
        val paused = listOf(title, message, detail).any(pause::containsMatchIn)
        if (isTimer(text)) {
            terminal(source, title, message)?.let { return Parsed.Finished(it) }
            val timer = parseTimer(text, wall, elapsed, source.countdown, source.whenMs, paused, source.postedAtWall)
            return if (timer != null && source.ongoing) Parsed.Active(timer, reset.containsMatchIn(title)) else Parsed.Reject
        }
        val structured = source.indeterminate || (source.value != null && source.max != null)
        val described = operation.containsMatchIn(text) || (structured && source.category == "progress")
        if (!described && !operation.containsMatchIn(detail)) return Parsed.Reject
        if (described) terminal(source, title, message)?.let { return Parsed.Finished(it) }
        if (!source.ongoing) return Parsed.Reject
        // The title and message outrank the sub-text.
        val direction = direction(text) ?: direction(detail) ?: Operation.OTHER
        if (source.indeterminate) return Parsed.Active(Reading.Progress(null, paused, direction))
        if (source.max != null || source.value != null) {
            val max = source.max ?: return Parsed.Reject
            val value = source.value ?: return Parsed.Reject
            if (max <= 0 || value !in 0..max) return Parsed.Reject
            return Parsed.Active(Reading.Progress((value.toLong() * PERCENT_MAX / max).toInt(), paused, direction))
        }
        val values = percent.findAll(text).map { it.groupValues[1].toInt() }.distinct().take(2).toList()
        val value = values.singleOrNull() ?: return Parsed.Reject
        return Parsed.Active(Reading.Progress(value, paused, direction))
    }

    private fun terminal(source: Snapshot, title: String, message: String): Outcome? {
        val full = source.max != null && source.max > 0 && source.value == source.max
        // A source still reporting an ongoing operation has not finished it.
        if (source.ongoing && !full) return null
        val fields = listOf(title, message).map { cleanFinish.replace(it, "").trim() }
        if (fields.any { unfinished(it) || failure.containsMatchIn(it) || instruction.containsMatchIn(it) }) return null
        if (fields.any { pause.containsMatchIn(it) }) return null
        return when {
            fields.any { canceled.containsMatchIn(it) && !negation.containsMatchIn(it) } -> Outcome.CANCELED
            fields.any { completed.containsMatchIn(it) && !negation.containsMatchIn(it) } -> Outcome.COMPLETED
            else -> null
        }
    }

    private fun direction(field: String) = when {
        download.containsMatchIn(field) -> Operation.DOWNLOAD
        upload.containsMatchIn(field) -> Operation.UPLOAD
        else -> null
    }

    private fun unfinished(field: String): Boolean =
        percent.findAll(field).any { it.groupValues[1].toInt() < PERCENT_MAX } ||
            partialCount.findAll(field).any { it.groupValues[1] != it.groupValues[2] }
}
