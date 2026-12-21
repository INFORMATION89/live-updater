package com.infooo.liveupdater.notifications

import com.infooo.liveupdater.core.Pill
import com.infooo.liveupdater.core.Reading
import com.infooo.liveupdater.core.SECOND_MS
import com.infooo.liveupdater.core.Session
import com.infooo.liveupdater.core.timerExpired
import com.infooo.liveupdater.providers.charging.INTERACTIVE_MS
import com.infooo.liveupdater.providers.charging.SLEEP_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// notify() is asynchronous, so a just-posted update may not be listed yet.
private const val LISTING_DELAY_MS = 2 * SECOND_MS

internal class Presentation(
    private val scope: CoroutineScope,
    private val elapsed: () -> Long,
    private val publisher: Publisher,
) {
    private val pending = mutableMapOf<String, Job>()
    private val lastPost = mutableMapOf<String, Long>()
    private var latest = emptyMap<String, Session>()
    private var currentPill = Pill.WATTS
    private var cardPercent = false
    private var enabled = true

    /** [canPublish] is false when Android would not show a Live Update; nothing else is ever posted. */
    fun render(
        sessions: Collection<Session>,
        pill: Pill,
        showPercent: Boolean = false,
        canPublish: Boolean = true,
        force: Boolean = false,
    ) {
        val before = latest
        latest = sessions.filter { it.presentable }.associateBy { it.generation }
        val permissionsChanged = enabled != canPublish
        val preferencesChanged = currentPill != pill || cardPercent != showPercent
        currentPill = pill
        cardPercent = showPercent
        enabled = canPublish
        for (tag in before.keys - latest.keys) cancel(tag)
        if (!enabled) {
            latest.keys.forEach(::cancel)
            return
        }
        for ((tag, session) in latest) {
            val oldReading = before[tag]?.observation?.reading
            val reading = session.observation.reading
            val immediate = force || permissionsChanged || oldReading == null ||
                (preferencesChanged && reading is Reading.Charging) ||
                (reading is Reading.Timer && reading != oldReading)
            if (immediate) {
                pending.remove(tag)?.cancel()
                publish(session, force || permissionsChanged)
            } else if (reading != oldReading && tag !in pending) {
                val interval = when (reading) {
                    is Reading.Charging -> if (reading.interactive) INTERACTIVE_MS else SLEEP_MS
                    else -> 2 * SECOND_MS
                }
                val wait = interval - (elapsed() - (lastPost[tag] ?: 0))
                if (wait <= 0) publish(session)
                else pending[tag] = scope.launch {
                    delay(wait)
                    pending.remove(tag)
                    latest[tag]?.let { publish(it) }
                }
            }
        }
    }

    /** Reposts only what Android no longer lists. Called from lifecycle events, never on a timer. */
    fun restoreMissing() {
        if (!enabled) return
        latest.filter { (tag, session) ->
            val deadline = (session.observation.reading as? Reading.Timer)?.deadline
            (deadline == null || !timerExpired(deadline, elapsed())) && tag !in pending && elapsed() - (lastPost[tag] ?: -LISTING_DELAY_MS) >= LISTING_DELAY_MS &&
                !publisher.matching(tag)
        }.values.forEach { publish(it, force = true) }
    }

    private fun publish(session: Session, force: Boolean = false) {
        if (publisher.post(session, currentPill, cardPercent, force)) lastPost[session.generation] = elapsed()
    }

    private fun cancel(tag: String) {
        pending.remove(tag)?.cancel()
        lastPost.remove(tag)
        publisher.cancel(tag)
    }
}
