package com.infooo.liveupdater

import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.HistoryEntry
import com.infooo.liveupdater.data.mergeDetected
import com.infooo.liveupdater.data.retained
import com.infooo.liveupdater.ui.byDay
import com.infooo.liveupdater.providers.charging.Charging
import com.infooo.liveupdater.providers.charging.Sample
import com.infooo.liveupdater.providers.progress.NotificationParser
import com.infooo.liveupdater.providers.progress.Parsed
import com.infooo.liveupdater.providers.progress.Snapshot
import com.infooo.liveupdater.providers.timers.parseTimer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RegressionTest {
    private val parser = NotificationParser("com.infooo.liveupdater")
    private var clock = 0L
    private var generation = 0
    private val terminals = mutableListOf<Terminal>()
    private val reducer = Reducer({ clock }, { 1_000L }, { (++generation).toString() }, terminals::add)

    private fun parse(title: String, text: String = "", ongoing: Boolean = false, value: Int? = null, max: Int? = null) =
        parser.parse(Snapshot("example.x", title, text, ongoing = ongoing, value = value, max = max), 0, 0)

    private fun observe(key: String, reading: Reading) =
        reducer.accept(ProviderEvent.Observed(Observation(key, "example.x", "Example", reading)))

    private fun session(key: String) = reducer.sessions.value.getValue(key)

    @Test fun ambiguousCompletionIsNotAnOutcome() {
        listOf("Download not complete", "Backup complete in 5 minutes", "Download incomplete", "Download 50% complete",
            "Download: 3 of 5 complete", "Upload almost finished", "Descarga no completada", "Descarga casi completada",
            "La descarga se completará pronto", "Transfer not cancelled").forEach {
            assertEquals(it, Parsed.Reject, parse(it))
        }
    }

    @Test fun clearCompletionAndCancellationInBothLanguages() {
        listOf("Download complete", "Download completed successfully", "Backup finished.", "Descarga completa",
            "Descarga completada", "Transferencia finalizada correctamente", "Se completó la descarga").forEach {
            assertEquals(it, Parsed.Finished(Outcome.COMPLETED), parse(it))
        }
        assertEquals(Parsed.Finished(Outcome.COMPLETED), parse("report.pdf", "Download complete"))
        listOf("Upload cancelled", "Subida cancelada", "Se canceló la descarga").forEach {
            assertEquals(it, Parsed.Finished(Outcome.CANCELED), parse(it))
        }
    }

    @Test fun failuresAndInstructionsAreNeverCompletion() {
        listOf("Backup finished: failed", "Download finished, with errors", "Copia de seguridad finalizada, con errores",
            "Se completó la descarga con errores", "Backup failed. Last completed: yesterday",
            "Installation paused. Tap to complete.", "Instalación: toca para completar").forEach {
            assertEquals(it, Parsed.Reject, parse(it))
        }
        listOf("Descarga completada sin errores", "Backup completed without errors").forEach {
            assertEquals(it, Parsed.Finished(Outcome.COMPLETED), parse(it))
        }
    }

    @Test fun ongoingSourceBelowMaximumIsStillRunning() {
        val result = parse("Copia de seguridad completa", ongoing = true, value = 20, max = 100) as Parsed.Active
        assertEquals(20, (result.reading as Reading.Progress).percent)
    }

    @Test fun progressDirectionFollowsTheSource() {
        fun direction(title: String) =
            ((parse(title, ongoing = true, value = 1, max = 2) as Parsed.Active).reading as Reading.Progress).operation
        assertEquals(Operation.DOWNLOAD, direction("Descargando"))
        assertEquals(Operation.UPLOAD, direction("Uploading"))
        assertEquals(Operation.OTHER, direction("Backup"))
    }

    private fun storeShape(subText: String, title: String = "Orbit Garden", text: String = "4 seconds left") =
        parser.parse(Snapshot("example.store", title, text, ongoing = true, value = 4_100, max = 10_000, subText = subText), 0, 0)

    @Test fun subTextNamesTheOperation() {
        for (word in listOf("Downloading", "Descargando")) {
            val reading = (storeShape(word) as Parsed.Active).reading as Reading.Progress
            assertEquals(word, Operation.DOWNLOAD, reading.operation)
            assertEquals(word, 41, reading.percent)
            assertFalse(word, reading.paused)
        }
        assertTrue(((storeShape("Download paused") as Parsed.Active).reading as Reading.Progress).paused)
        assertEquals(Parsed.Reject, storeShape(""))
        assertEquals(Parsed.Reject, storeShape("Orbit Studio"))
    }

    @Test fun subTextNeverCreatesTimersOrOutcomes() {
        assertEquals(Parsed.Reject,
            parser.parse(Snapshot("example.x", "Orbit", "Time left: 00:30", ongoing = true, subText = "Timer"), 0, 0))
        assertEquals(Parsed.Reject,
            parser.parse(Snapshot("example.x", "Setup complete", subText = "Downloading"), 0, 0))
        assertEquals(Parsed.Reject,
            parser.parse(Snapshot("example.x", "Orbit", ongoing = false, subText = "Download complete"), 0, 0))
        assertEquals(Parsed.Reject, storeShape("Downloading", title = "Security alert"))
        assertEquals(Parsed.Reject, storeShape("Verification code"))
    }

    @Test fun nativeAndSecretSourcesYieldInsteadOfEnding() {
        val base = Snapshot("example.x", "Downloading", ongoing = true, value = 1, max = 2)
        assertEquals(Parsed.Yield, parser.parse(base.copy(native = true), 0, 0))
        assertEquals(Parsed.Yield, parser.parse(base.copy(privateSource = true), 0, 0))
    }

    @Test fun missingEvidenceTable() {
        assertEquals(Missing.KEEP, missingEvidence(tracked = false, sourcePresentsItself = false, ongoing = true))
        assertEquals(Missing.HOLD_NOW, missingEvidence(true, sourcePresentsItself = true, ongoing = true))
        assertEquals(Missing.HOLD_AFTER_GRACE, missingEvidence(true, false, ongoing = true))
        assertEquals(Missing.END, missingEvidence(true, false, ongoing = false))
    }

    @Test fun malformedCountdownsAreRejected() {
        fun remaining(value: String) =
            parseTimer("timer time remaining: $value", 0, 0, false, 0, false, null)?.deadline
        listOf("0:99:00", "1:5:00", "00:05:99", "1:02:03:04", "5:30 pm", "5:30 a.m.", "123:00").forEach {
            assertNull(it, remaining(it))
        }
        assertEquals(90 * MINUTE_MS, remaining("90:00"))
        assertEquals(65 * MINUTE_MS, remaining("1:05:00"))
        assertEquals(30 * SECOND_MS, remaining("00:30 pmax"))
    }

    @Test fun holdKeepsOneSessionAndWritesNoHistory() {
        observe("a", Reading.Progress(10))
        reducer.hold("a")
        assertFalse(session("a").presentable)
        observe("a", Reading.Progress(20))
        assertTrue(session("a").presentable)
        assertEquals("1", session("a").generation)
        assertTrue(terminals.isEmpty())
    }

    @Test fun dismissalSurvivesHoldAndObservationLoss() {
        observe("a", Reading.Progress(10))
        reducer.dismiss("1")
        reducer.hold("a")
        reducer.lose { true }
        observe("a", Reading.Progress(20))
        assertTrue(session("a").suppressed)
        assertFalse(session("a").presentable)
    }

    @Test fun durationExcludesUnobservedTime() {
        observe("charging", charging())
        clock = 100
        reducer.lose { true }
        assertFalse(session("charging").presentable)
        clock = 1_100
        observe("charging", charging())
        clock = 1_150
        reducer.accept(ProviderEvent.Ended("charging", Outcome.COMPLETED))
        assertEquals(150, terminals.single().durationMs)
    }

    @Test fun endingWhileUnobservedCountsOnlyObservedTime() {
        observe("a", Reading.Progress(1))
        clock = 40
        reducer.lose { true }
        clock = 900
        reducer.endMatching { true }
        assertEquals(40, terminals.single().durationMs)
    }

    @Test fun discardWritesNoOutcome() {
        observe("a", Reading.Progress(1))
        reducer.discard { true }
        assertTrue(reducer.sessions.value.isEmpty())
        assertTrue(terminals.isEmpty())
    }

    @Test fun concurrentActivitiesStayIndependent() {
        observe("charging", charging())
        observe("a", Reading.Progress(1))
        observe("t", Reading.Timer(Phase.FOCUS, 100))
        reducer.lose { it.reading.kind != Kind.CHARGING }
        assertTrue(session("charging").presentable)
        observe("a", Reading.Progress(2))
        assertNull(session("a").lostAt)
        assertNotNull(session("t").lostAt)
        reducer.accept(ProviderEvent.Ended("a", Outcome.COMPLETED))
        assertEquals(setOf("charging", "t"), reducer.sessions.value.keys)
        assertEquals("1", session("charging").generation)
    }

    @Test fun pausedReadingsHaveNoPresentation() {
        observe("charging", charging(paused = true))
        assertFalse(session("charging").presentable)
        observe("charging", charging())
        assertTrue(session("charging").presentable)
        assertEquals("1", session("charging").generation)
        assertTrue(terminals.isEmpty())
    }

    @Test fun singleDropoutKeepsTheLastValueOutOfTheAggregates() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        source.sample(sample(5_000))
        val held = reading(source.sample(sample(10_000, current = Int.MIN_VALUE)))
        assertEquals(8.0, held.watts)
        val after = reading(source.sample(sample(15_000, current = 1_000_000)))
        assertEquals(7.0, after.watts)
        assertEquals(8.0, after.averageWatts)
        assertEquals(8.0, after.peakWatts)
    }

    @Test fun sustainedDropoutBecomesUnavailable() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        assertEquals(8.0, reading(source.sample(sample(5_000, current = -5))).watts)
        assertEquals(8.0, reading(source.sample(sample(10_000, current = Int.MIN_VALUE))).watts)
        assertNull(reading(source.sample(sample(15_000, current = Int.MIN_VALUE))).watts)
        assertEquals(8.0, reading(source.sample(sample(20_000))).watts)
    }

    @Test fun heldValueExpiresFromItsMeasurement() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        source.sample(sample(5_000, current = Int.MIN_VALUE))
        assertNull(source.expire(10_000))
        assertNull(reading(source.expire(10_001)).watts)
    }

    @Test fun pauseFullAndUnplugDropTheHeldValue() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        assertNull(reading(source.sample(sample(1_000, charging = false))).watts)
        assertNull(reading(source.sample(sample(2_000, current = Int.MIN_VALUE))).watts)
        for (end in listOf(sample(4_000).copy(full = true), sample(4_000).copy(plug = null))) {
            source.sample(sample(3_000))
            source.sample(end)
            assertNull(reading(source.sample(sample(5_000, current = Int.MIN_VALUE))).watts)
        }
    }

    @Test fun unknownStatusNeitherStartsPausesNorResumes() {
        val source = Charging("example", "Example")
        assertNull(source.sample(sample(0, charging = null)))
        source.sample(sample(1_000, charging = false))
        assertTrue(reading(source.sample(sample(2_000, charging = null))).paused)
        source.sample(sample(3_000))
        assertFalse(reading(source.sample(sample(4_000, charging = null))).paused)
    }

    @Test fun observationGapIsNotIntegrated() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        source.sample(sample(5_000))
        val after = reading(source.sample(sample(600_000, current = 1_000_000)))
        assertEquals(8.0, after.averageWatts)
        assertEquals(4.0, after.watts)
        assertEquals(8.0, after.peakWatts)
    }

    @Test fun historyExpiresWhileItIsBeingWatched() = runBlocking {
        val start = System.currentTimeMillis()
        val entry = HistoryEntry("1", "p", "P", "PROGRESS", "COMPLETED", 0, start - RETENTION_MS + 100, null, null)
        val values = flowOf(listOf(entry)).retained(System::currentTimeMillis).take(2).toList()
        assertEquals(listOf(listOf(entry), emptyList()), values)
    }

    private fun charging(paused: Boolean = false) =
        Reading.Charging(50, 8.0, 4_000, 300, null, Plug.USB, true, null, null, paused)

    private fun sample(at: Long, current: Int = 2_000_000, charging: Boolean? = true) =
        Sample(at, 50, 100, 4_000, 300, current, -1, Plug.USB, charging, false, true)

    @Test fun variantsFollowTheReading() {
        assertEquals(Variant.DOWNLOAD, Reading.Progress(1, operation = Operation.DOWNLOAD).variant)
        assertEquals(Variant.UPLOAD, Reading.Progress(1, operation = Operation.UPLOAD).variant)
        assertNull(Reading.Progress(1).variant)
        assertEquals(Variant.FOCUS, Reading.Timer(Phase.FOCUS, null).variant)
        assertEquals(Variant.BREAK, Reading.Timer(Phase.BREAK, null).variant)
        assertNull(Reading.Timer(Phase.TIMER, null).variant)
        assertNull(charging().variant)
    }

    @Test fun finishedCountdownIsNotCreditedPastItsDeadline() {
        observe("t", Reading.Timer(Phase.FOCUS, 5_000))
        assertFalse(timerExpired(5_000, 4_000))
        assertTrue(timerExpired(5_000, 5_000))
        clock = 60_000
        reducer.endMatching { true }
        assertEquals(5_000, terminals.single().durationMs)
    }

    @Test fun measurementsOlderThanTwoIntervalsBecomeUnavailable() {
        val source = Charging("example", "Example")
        source.sample(sample(0))
        val interval = source.interval!!
        assertNull(source.expire(interval * 2))
        val stale = reading(source.expire(interval * 2 + 1))
        assertNull(stale.watts)
        assertNull(stale.etaMs)
        assertNull("reported once", source.expire(interval * 3))
    }

    @Test fun detectedListKeepsExcludedAppsUnderTheCap() {
        assertEquals(setOf("a", "b"), mergeDetected(setOf("a", "b", "c"), emptySet(), emptySet(), 2))
        assertEquals(setOf("excluded", "new"),
            mergeDetected(setOf("new", "old"), setOf("old"), setOf("excluded"), 2))
        assertEquals(setOf("excluded"), mergeDetected(setOf("new"), emptySet(), setOf("excluded"), 1))
        assertEquals(setOf("a", "b"), mergeDetected(setOf("a"), setOf("b", "a"), emptySet(), 5))
    }

    @Test fun historyIsGroupedByLocalDayNewestFirst() {
        val zone = java.time.ZoneId.of("Europe/Madrid")
        fun entry(id: String, at: String) = HistoryEntry(id, "p", "P", "TIMER", "COMPLETED", 1,
            java.time.Instant.parse(at).toEpochMilli(), null, null)
        val days = byDay(listOf(entry("c", "2026-03-02T09:00:00Z"), entry("b", "2026-03-01T23:30:00Z"),
            entry("a", "2026-03-01T12:00:00Z")), zone)
        assertEquals(listOf("2026-03-02", "2026-03-01"), days.keys.map { it.toString() })
        assertEquals(listOf("c", "b"), days.values.first().map { it.generation })
    }

    private fun reading(event: ProviderEvent?) = (event as ProviderEvent.Observed).value.reading as Reading.Charging
}
