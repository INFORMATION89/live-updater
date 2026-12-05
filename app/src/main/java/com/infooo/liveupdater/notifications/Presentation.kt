package com.infooo.liveupdater.notifications

import com.infooo.liveupdater.core.Pill
import com.infooo.liveupdater.core.Reading
import com.infooo.liveupdater.core.SECOND_MS
import com.infooo.liveupdater.core.Session
import com.infooo.liveupdater.providers.charging.INTERACTIVE_MS
import com.infooo.liveupdater.providers.charging.SLEEP_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class Presentation(
    private val scope: CoroutineScope,
    private val elapsed: () -> Long,
    private val publisher: Publisher,
) {
    private val pending = mutableMapOf<String, Job>()
    private val lastPost = mutableMapOf<String, Long>()
    private var latest = emptyMap<String, Session>()
    private var currentPill = Pill.WATTS
    private var enabled = true
    private var promote = true

    fun render(
        sessions: Collection<Session>,
        pill: Pill,
        canPost: Boolean = true,
        requestPromotion: Boolean = true,
        force: Boolean = false,
    ) {
        val before = latest
        latest = sessions.filterNot { it.suppressed }.associateBy { it.generation }
        val permissionsChanged = enabled != canPost || promote != requestPromotion
        val pillChanged = currentPill != pill
        currentPill = pill
        enabled = canPost
        promote = requestPromotion
        for (tag in before.keys - latest.keys) cancel(tag)
        if (!enabled) {
            latest.keys.forEach(::cancel)
            return
        }
        for ((tag, session) in latest) {
            val oldReading = before[tag]?.observation?.reading
            val reading = session.observation.reading
            val immediate = force || permissionsChanged || oldReading == null ||
                oldReading.paused != reading.paused || (pillChanged && reading is Reading.Charging) ||
                (reading is Reading.Timer && reading != oldReading)
            if (immediate) {
                pending.remove(tag)?.cancel()
                publish(session, force || permissionsChanged)
            } else if (reading != oldReading && tag !in pending) {
                val interval = when (reading) {
                    is Reading.Charging -> if (reading.interactive && !reading.paused) INTERACTIVE_MS else SLEEP_MS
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

    private fun publish(session: Session, force: Boolean = false) {
        if (publisher.post(session, currentPill, force, promote)) lastPost[session.generation] = elapsed()
    }

    private fun cancel(tag: String) {
        pending.remove(tag)?.cancel()
        lastPost.remove(tag)
        publisher.cancel(tag)
    }
}
