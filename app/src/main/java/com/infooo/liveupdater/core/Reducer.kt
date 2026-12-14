package com.infooo.liveupdater.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Identity(
    val generation: String,
    val startedWall: Long,
    val suppressed: Boolean,
)

class Reducer(
    private val monotonic: () -> Long,
    private val wall: () -> Long,
    private val newGeneration: () -> String,
    private val onTerminal: (Terminal) -> Unit,
) {
    private val mutableSessions = MutableStateFlow<Map<String, Session>>(emptyMap())
    val sessions = mutableSessions.asStateFlow()

    fun accept(event: ProviderEvent, restored: Identity? = null) {
        when (event) {
            is ProviderEvent.Observed -> observe(event.value, restored)
            is ProviderEvent.Ended -> end(event.key, event.outcome, event.charging)
        }
    }

    private fun observe(next: Observation, restored: Identity?) {
        val existing = sessions.value[next.key]
        val before = existing?.observation?.reading
        val after = next.reading
        val phaseChanged = before is Reading.Timer && after is Reading.Timer && before.phase != after.phase
        val explicitReset = next.reset && existing?.observation?.reset != true
        val newActivity = explicitReset || phaseChanged || (before != null && before.kind != after.kind)
        if (newActivity) end(next.key, Outcome.ENDED_UNKNOWN)
        val identity = restored.takeUnless { newActivity }
        val session = sessions.value[next.key]?.resume(next) ?: Session(
            observation = next,
            generation = identity?.generation ?: newGeneration(),
            startedAt = monotonic(),
            startedWall = identity?.startedWall ?: wall(),
            suppressed = identity?.suppressed ?: false,
        )
        mutableSessions.value += next.key to session
    }

    // Time without observation is excluded from the duration instead of being assumed.
    private fun Session.resume(next: Observation) = copy(
        observation = next,
        held = false,
        lostAt = null,
        startedAt = startedAt + (lostAt?.let { monotonic() - it } ?: 0),
    )

    /** Withdraws presentation while keeping the session: the activity has not ended. */
    fun hold(key: String) {
        val session = sessions.value[key] ?: return
        mutableSessions.value += key to session.copy(held = true)
    }

    fun dismiss(generation: String) {
        val session = sessions.value.values.firstOrNull { it.generation == generation } ?: return
        mutableSessions.value += session.observation.key to session.copy(suppressed = true)
    }

    private fun end(key: String, outcome: Outcome, charging: Reading.Charging? = null) {
        val session = sessions.value[key] ?: return
        mutableSessions.value -= key
        val final = if (charging == null) session else session.copy(
            observation = session.observation.copy(reading = charging),
        )
        val observedUntil = session.lostAt ?: monotonic()
        // A countdown that ended during deep sleep is not credited with the time until wake.
        val deadline = (session.observation.reading as? Reading.Timer)?.deadline
        val endedAt = if (deadline == null) observedUntil else minOf(observedUntil, deadline)
        onTerminal(Terminal(final, outcome, (endedAt - session.startedAt).coerceAtLeast(0)))
    }

    fun endMatching(predicate: (Observation) -> Boolean) {
        sessions.value.values.filter { predicate(it.observation) }.forEach {
            end(it.observation.key, Outcome.ENDED_UNKNOWN)
        }
    }

    /** Observation was lost; keeps identity and measurements without claiming an outcome. */
    fun lose(predicate: (Observation) -> Boolean) {
        mutableSessions.value = sessions.value.mapValues { (_, session) ->
            if (predicate(session.observation) && session.lostAt == null) session.copy(lostAt = monotonic()) else session
        }
    }

    /** Forgets sessions the user opted out of, without writing a terminal outcome. */
    fun discard(predicate: (Observation) -> Boolean) {
        mutableSessions.value = sessions.value.filterValues { !predicate(it.observation) }
    }
}
