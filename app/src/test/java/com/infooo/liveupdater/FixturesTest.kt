package com.infooo.liveupdater

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.historyCutoff
import com.infooo.liveupdater.providers.charging.Charging
import com.infooo.liveupdater.providers.charging.INTERACTIVE_MS
import com.infooo.liveupdater.providers.charging.SLEEP_MS
import com.infooo.liveupdater.providers.charging.Sample
import com.infooo.liveupdater.providers.progress.NotificationParser
import com.infooo.liveupdater.providers.progress.Parsed
import com.infooo.liveupdater.providers.progress.Snapshot
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FixturesTest {
    private val ownPackage = "com.infooo.liveupdater"
    private val parser = NotificationParser(ownPackage)
    private val fixture = File(requireNotNull(System.getProperty("notificationFixtures"))).reader().use {
        JsonParser.parseReader(it).asJsonObject
    }
    private val wall = fixture.get("nowMs").asLong
    private val cases = fixture.getAsJsonArray("cases").map { it.asJsonObject }

    @Test fun notificationFixtures() {
        for (case in cases.filter { it.has("snapshot") }) {
            val id = case.string("id")
            val source = case.getAsJsonObject("snapshot")
            val expect = case.getAsJsonObject("expect")
            val snapshot = Snapshot(
                packageName = source.string("package").orEmpty(),
                title = source.string("title").orEmpty(),
                text = source.string("text").orEmpty(),
                category = source.string("category"),
                ongoing = source.bool("ongoing"),
                native = source.bool("promoted"),
                groupSummary = source.bool("groupSummary"),
                value = source.int("progress"),
                max = source.int("max"),
                indeterminate = source.bool("indeterminate"),
                countdown = source.bool("showChronometer") && source.bool("countDown"),
                whenMs = source.get("whenMs")?.asLong ?: 0,
            )
            val result = parser.parse(snapshot, wall, 0, source.bool("excluded"))
            when (expect.string("kind")) {
                "reject" -> assertEquals(id, Parsed.Reject, result)
                "yield" -> assertEquals(id, Parsed.Yield, result)
                "progress" -> {
                    val reading = (result as Parsed.Active).reading as Reading.Progress
                    assertEquals(id, expect.int("percent"), reading.percent)
                    assertEquals(id, expect.bool("indeterminate"), reading.percent == null)
                }
                "timer" -> {
                    val reading = (result as Parsed.Active).reading as Reading.Timer
                    assertEquals(id, expect.string("phase"), reading.phase.name.lowercase())
                    assertEquals(id, expect.int("remainingSeconds")!!.toLong() * SECOND_MS, reading.deadline)
                }
                else -> error("Unknown fixture $id")
            }
        }
    }

    @Test fun lifecycleFixtures() {
        for (case in cases.filter { it.has("events") }) {
            val state = Harness()
            for (line in case.getAsJsonArray("events")) {
                val parts = line.asString.split(':')
                val key = parts.getOrNull(1).orEmpty()
                when (parts.first()) {
                    "start" -> state.progress(key, 0)
                    "update" -> state.progress(key, parts[2].toInt())
                    "explicitComplete" -> state.end(key, Outcome.COMPLETED)
                    "sourceRemoved", "remove" -> state.end(key, Outcome.ENDED_UNKNOWN)
                    "explicitCancel" -> state.end(key, Outcome.CANCELED)
                    "userDismissDerived" -> state.reducer.dismiss(state.sessions.getValue(key).generation)
                    "reconcile" -> {
                        val old = state.sessions.getValue(key)
                        state.reducer.lose { it.key == key }
                        state.reducer.accept(ProviderEvent.Observed(old.observation),
                            Identity(old.generation, old.startedWall, old.suppressed))
                    }
                    "revokeAccess" -> state.reducer.endMatching { true }
                    else -> error("Unknown event $line")
                }
            }
            val expect = case.getAsJsonObject("expect")
            val id = case.string("id")
            expect.int("terminalWrites")?.let { assertEquals(id, it, state.terminals.size) }
            expect.string("outcome")?.let { assertEquals(id, it, state.terminals.single().outcome.name.lowercase()) }
            expect.string("outcomeNot")?.let { assertNotEquals(id, it, state.terminals.single().outcome.name.lowercase()) }
            if (expect.has("activeSource")) assertEquals(id, expect.bool("activeSource"), state.sessions.isNotEmpty())
            if (expect.has("derivedVisible")) assertEquals(id, expect.bool("derivedVisible"), state.sessions.values.any { !it.suppressed })
            expect.getAsJsonArray("activeKeys")?.let { keys ->
                assertEquals(id, keys.map { it.asString }.toSet(), state.sessions.keys)
            }
        }
    }

    @Test fun batteryFixtures() {
        for (case in cases.filter { it.has("battery") }) {
            val fields = case.getAsJsonObject("battery")
            val expected = case.getAsJsonObject("expect")
            val id = case.string("id")
            val sample = sample(
                current = fields.int("currentUa") ?: Int.MIN_VALUE,
                voltage = fields.int("voltageMv") ?: Int.MIN_VALUE,
                eta = fields.get("etaMs")?.asLong ?: -1,
                charging = fields.string("status") == "charging",
                full = fields.string("status") == "full",
            )
            if (expected.has("watts")) assertEquals(id, expected.get("watts").takeUnless { it.isJsonNull }?.asDouble, sample.watts)
            if (expected.has("chargingWatts")) assertNull(id, sample.watts)
            if (expected.has("etaMs")) assertNull(id, sample.etaMs)
            if (expected.has("derivedVisible")) assertNull(id, Charging(ownPackage, ownPackage).sample(sample))
        }
    }

    @Test fun chargingIntervalsSmoothingAndCompletion() {
        val charging = Charging(ownPackage, ownPackage)
        val start = charging.sample(sample()) as ProviderEvent.Observed
        assertEquals(8.0, (start.value.reading as Reading.Charging).watts)
        val next = sample(at = INTERACTIVE_MS, current = 1_000_000)
        assertEquals(INTERACTIVE_MS, next.interval)
        val update = charging.sample(next) as ProviderEvent.Observed
        val reading = update.value.reading as Reading.Charging
        assertEquals(7.0, reading.watts)
        assertEquals(6.0, reading.averageWatts)
        assertEquals(8.0, reading.peakWatts)
        val sleeping = sample(at = INTERACTIVE_MS + 3 * SLEEP_MS, current = Int.MIN_VALUE, interactive = false)
        assertEquals(SLEEP_MS, sleeping.interval)
        val stale = (charging.sample(sleeping) as ProviderEvent.Observed).value.reading as Reading.Charging
        assertNull(stale.watts)
        assertEquals(6.0, stale.averageWatts)
        val full = charging.sample(sleeping.copy(full = true)) as ProviderEvent.Ended
        assertEquals(Outcome.COMPLETED, full.outcome)
        assertNull(charging.sample(sleeping.copy(plug = null)))
        charging.sample(sample())
        val unplugged = charging.sample(sample(plug = null)) as ProviderEvent.Ended
        assertEquals(Outcome.ENDED_UNKNOWN, unplugged.outcome)
    }

    @Test fun phaseAndNewGenerationDoNotInheritSuppression() {
        val state = Harness()
        val original = Observation("timer", "example.timer", "Example", Reading.Timer(Phase.FOCUS, 10_000))
        state.reducer.accept(ProviderEvent.Observed(original))
        val first = state.sessions.getValue("timer").generation
        state.reducer.dismiss(first)
        state.reducer.accept(ProviderEvent.Observed(original.copy(reading = Reading.Timer(Phase.FOCUS, null))))
        assertEquals(first, state.sessions.getValue("timer").generation)
        state.reducer.accept(ProviderEvent.Observed(original.copy(reading = Reading.Timer(Phase.BREAK, 20_000))))
        assertNotEquals(first, state.sessions.getValue("timer").generation)
        assertFalse(state.sessions.getValue("timer").suppressed)
        assertEquals(Outcome.ENDED_UNKNOWN, state.terminals.single().outcome)
        state.end("timer", Outcome.ENDED_UNKNOWN)
        state.reducer.accept(ProviderEvent.Observed(original))
        assertEquals(3, state.sessions.getValue("timer").generation.toInt())
    }

    @Test fun matchesSafeTerminalAndPausedTimerEvidence() {
        assertEquals(Parsed.Finished(Outcome.CANCELED),
            parser.parse(Snapshot("example.x", "Download canceled"), wall, 100))
        val paused = parser.parse(Snapshot("example.x", "Temporizador en pausa", ongoing = true), wall, 100)
        assertEquals(Parsed.Active(Reading.Timer(Phase.TIMER, null)), paused)
        assertEquals(Parsed.Reject, parser.parse(
            Snapshot("example.x", "Alarm timer", ongoing = true, countdown = true, whenMs = wall + MINUTE_MS),
            wall, 100,
        ))
        assertEquals(Parsed.Reject, parser.parse(Snapshot("example.x", "Transfer -30%", ongoing = true), wall, 100))
        assertEquals(Parsed.Reject,
            parser.parse(Snapshot("example.x", "Transfer 10% of 60%", ongoing = true), wall, 100))
    }

    @Test fun fullProgressNeedsExplicitSuccess() {
        val backup = Snapshot("example.backup", "Backup", value = 10, max = 10, ongoing = true)
        assertEquals(Parsed.Active(Reading.Progress(100)), parser.parse(backup, wall, 100))
        assertEquals(Parsed.Finished(Outcome.COMPLETED),
            parser.parse(backup.copy(title = "Backup complete", ongoing = false), wall, 100))
        assertEquals(Parsed.Finished(Outcome.CANCELED),
            parser.parse(Snapshot("example.timer", "Timer canceled"), wall, 100))
    }

    @Test fun sevenDayHistoryBoundaryUsesWallTime() {
        val endedAt = wall
        val sevenDays = 604_800_000L
        assertTrue(endedAt > historyCutoff(wall + sevenDays - 1))
        assertFalse(endedAt > historyCutoff(wall + sevenDays))
    }

    @Test fun countdownTextUsesItsSourcePostTimeAndDuplicateResetKeepsGeneration() {
        val text = Snapshot("example.timer", "Timer", "Time remaining: 00:30", ongoing = true,
            postedAtWall = wall - 10 * SECOND_MS)
        val timer = parser.parse(text, wall, 0) as Parsed.Active
        assertEquals(20 * SECOND_MS, (timer.reading as Reading.Timer).deadline)
        assertEquals(Parsed.Reject, parser.parse(text, wall + 20 * SECOND_MS, 20 * SECOND_MS))

        val state = Harness()
        val first = Observation("timer", "example.timer", "Source", timer.reading)
        state.reducer.accept(ProviderEvent.Observed(first))
        val restarted = first.copy(reset = true)
        state.reducer.accept(ProviderEvent.Observed(restarted))
        val generation = state.sessions.getValue("timer").generation
        state.reducer.accept(ProviderEvent.Observed(restarted))
        assertEquals(generation, state.sessions.getValue("timer").generation)
        assertEquals(1, state.terminals.size)
    }

    private fun sample(
        at: Long = 0,
        current: Int = 2_000_000,
        voltage: Int = 4_000,
        eta: Long = 2 * MINUTE_MS,
        plug: Plug? = Plug.USB,
        charging: Boolean = true,
        full: Boolean = false,
        interactive: Boolean = true,
    ) = Sample(at, 48, 100, voltage, 290, current, eta, plug, charging, full, interactive)

    private class Harness {
        var clock = 1L
        var generation = 0
        val terminals = mutableListOf<Terminal>()
        val reducer = Reducer({ clock++ }, { 300L }, { (++generation).toString() }, terminals::add)
        val sessions get() = reducer.sessions.value
        fun progress(key: String, percent: Int) = reducer.accept(
            ProviderEvent.Observed(Observation(key, "example.source", "Source", Reading.Progress(percent))),
        )
        fun end(key: String, outcome: Outcome) = reducer.accept(ProviderEvent.Ended(key, outcome))
    }

    private fun JsonObject.string(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asString
    private fun JsonObject.int(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asInt
    private fun JsonObject.bool(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asBoolean == true
}
