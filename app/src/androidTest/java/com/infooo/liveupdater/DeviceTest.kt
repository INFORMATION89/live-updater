package com.infooo.liveupdater

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.HistoryDatabase
import com.infooo.liveupdater.data.HistoryEntry
import com.infooo.liveupdater.data.MIGRATION_1_2
import com.infooo.liveupdater.data.PreferenceStore
import com.infooo.liveupdater.notifications.Publisher
import com.infooo.liveupdater.notifications.Source
import com.infooo.liveupdater.providers.progress.Snapshot
import com.infooo.liveupdater.ui.formatDuration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

private const val UNOBSERVED_MS = 1_500L

/** Real framework behaviour on an emulator or device. It does not show what a chip looks like. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before fun allowNotifications() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        manager.cancelAll()
    }

    @Test fun onlyPromotableUpdatesArePostedAndPauseWithdrawsThem() {
        val publisher = Publisher(context, "test", R.string.app_name)
        assertTrue("Live Updates must be allowed for this test", publisher.canPromote())
        val readings = listOf(
            Reading.Progress(40),
            Reading.Progress(null),
            Reading.Timer(Phase.FOCUS, android.os.SystemClock.elapsedRealtime() + MINUTE_MS),
            charging(),
        )
        readings.forEachIndexed { index, reading ->
            val tag = "s$index"
            assertTrue("$reading", publisher.post(session(tag, reading), Pill.WATTS))
            waitUntil { publisher.matching(tag) }
            assertTrue("$reading promoted", publisher.promoted(tag))
            assertNotNull("$reading large icon", manager.activeNotifications.first { it.tag == tag }.notification.getLargeIcon())
        }
        assertFalse(publisher.post(session("s3", charging(paused = true)), Pill.WATTS))
        waitUntil { !publisher.matching("s3") }
        assertFalse(publisher.post(session("s0", Reading.Progress(41)).copy(suppressed = true), Pill.WATTS))
        waitUntil { !publisher.matching("s0") }
    }

    @Test fun chargingCardShowsPercentOnlyWhenChosen() {
        val publisher = Publisher(context, "test", R.string.app_name)
        fun text() = manager.activeNotifications.firstOrNull { it.tag == "c" }
            ?.notification?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        publisher.post(session("c", charging()), Pill.WATTS)
        waitUntil { text() != null }
        assertFalse(text()!!, text()!!.contains("50"))
        publisher.post(session("c", charging()), Pill.WATTS, showPercent = true, force = true)
        waitUntil { text()?.contains("50") == true }
    }

    @Test fun consentDismissalAndRestartThroughTheRealRuntime() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, HistoryDatabase::class.java).build()
        val settings = PreferenceStore(context)
        assertFalse("needs a fresh install", settings.options.first().setupDone)
        fun source(value: Int?, ongoing: Boolean = true) = Source(
            "source", Snapshot("example.download", "Downloading", ongoing = ongoing, value = value, max = value?.let { 100 }),
            1, null,
        )
        var current = source(10)
        var granted = true
        fun start(): Runtime {
            lateinit var runtime: Runtime
            onMain { runtime = Runtime(context, settings, db.history()) { granted } }
            waitUntil { runtime.ready.value }
            onMain { runtime.connect { listOf(current) } }
            return runtime
        }

        var runtime = start()
        onMain { runtime.sourceChanged(current) }
        assertTrue("nothing is processed before consent", runtime.sessions.value.isEmpty())

        settings.finishSetup()
        // The emulator may also be charging, so only the synthetic source is asserted.
        waitUntil { "source" in runtime.sessions.value }
        val generation = runtime.sessions.value.getValue("source").generation

        current = source(null)
        onMain { runtime.sourceChanged(current) }
        current = source(20)
        onMain { runtime.sourceChanged(current) }
        assertEquals(generation, runtime.sessions.value.getValue("source").generation)
        assertTrue(db.history().observe().first().none { it.kind == "PROGRESS" })

        onMain {
            runtime.dismiss(generation)
            runtime.clearHistory()
            runtime.disconnect()
            runtime.connect { listOf(current) }
        }
        assertTrue(runtime.sessions.value.getValue("source").suppressed)
        waitUntil { runBlocking { settings.restore(settings.data.first())["source"]?.suppressed == true } }

        // Snoozed sources leave Android's active list; reconciliation must not end them.
        onMain {
            runtime.disconnect()
            runtime.connect { listOf(current.copy(snoozed = true)) }
        }
        assertEquals(generation, runtime.sessions.value.getValue("source").generation)
        assertTrue(runtime.sessions.value.getValue("source").held)
        assertTrue(db.history().observe().first().none { it.kind == "PROGRESS" })

        runtime = start()
        waitUntil { "source" in runtime.sessions.value }
        assertTrue("dismissal survives a restart", runtime.sessions.value.getValue("source").suppressed)
        assertEquals(generation, runtime.sessions.value.getValue("source").generation)

        onMain { runtime.sourceRemoved("source", 2) }
        waitUntil { runBlocking { db.history().observe().first().any { it.kind == "PROGRESS" } } }
        assertEquals("ENDED_UNKNOWN", db.history().observe().first().single { it.kind == "PROGRESS" }.outcome)

        // Revoking access mid-transfer: one unknown row that counts only the observed time.
        current = Source("revoked", source(30).snapshot.copy(packageName = "example.revoked"), 3, null)
        onMain { runtime.sourceChanged(current) }
        assertTrue("revoked" in runtime.sessions.value)
        onMain { runtime.disconnect() }
        Thread.sleep(UNOBSERVED_MS)
        onMain {
            granted = false
            runtime.refresh()
            runtime.refresh()
        }
        fun revoked() = runBlocking { db.history().observe().first().filter { it.packageName == "example.revoked" } }
        waitUntil { revoked().isNotEmpty() }
        assertEquals("ENDED_UNKNOWN", revoked().single().outcome)
        assertTrue(revoked().single().durationMs < UNOBSERVED_MS)
        db.close()
    }

    @Test fun historyIgnoresDuplicatesExpiresAndClears() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, HistoryDatabase::class.java).build()
        val dao = db.history()
        val entry = HistoryEntry("g", "p", "P", "PROGRESS", "COMPLETED", 1, 100, null, null)
        dao.insert(entry)
        dao.insert(entry.copy(outcome = "CANCELED"))
        assertEquals(listOf(entry), dao.observe().first())
        dao.expire(99)
        assertEquals(1, dao.observe().first().size)
        dao.expire(100)
        assertTrue(dao.observe().first().isEmpty())
        dao.insert(entry)
        dao.clear()
        assertTrue(dao.observe().first().isEmpty())
        db.close()
    }

    @Test fun upgradeFromVersionOneKeepsHistory() = runBlocking {
        val name = "migration.db"
        context.deleteDatabase(name)
        // The exported version 1 schema, so no migration-testing dependency is needed.
        context.openOrCreateDatabase(name, 0, null).use { db ->
            db.execSQL("CREATE TABLE history (generation TEXT NOT NULL, packageName TEXT NOT NULL, " +
                "appLabel TEXT NOT NULL, kind TEXT NOT NULL, outcome TEXT NOT NULL, durationMs INTEGER NOT NULL, " +
                "endedAtMs INTEGER NOT NULL, averageWatts REAL, peakWatts REAL, PRIMARY KEY(generation))")
            db.execSQL("INSERT INTO history VALUES ('g','p','P','TIMER','COMPLETED',1,100,NULL,NULL)")
            db.version = 1
        }
        val room = Room.databaseBuilder(context, HistoryDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
        val old = room.history().observe().first().single()
        assertEquals("g", old.generation)
        assertNull(old.variant)
        room.history().insert(old.copy(generation = "h", variant = "BREAK"))
        assertEquals("BREAK", room.history().observe().first().single { it.generation == "h" }.variant)
        room.close()
        context.deleteDatabase(name)
        Unit
    }

    @Test fun androidRemovesAFinishedCountdownOnItsOwnClock() {
        val publisher = Publisher(context, "test", R.string.app_name)
        val deadline = android.os.SystemClock.elapsedRealtime() + 3_000
        publisher.post(session("t", Reading.Timer(Phase.BREAK, deadline)), Pill.WATTS)
        waitUntil { publisher.matching("t") }
        // Nothing in the app cancels it here.
        waitUntil(10_000) { !publisher.matching("t") }
        assertFalse(publisher.post(session("t", Reading.Timer(Phase.BREAK, deadline)), Pill.WATTS, force = true))
    }

    /** Documents why the delete intent has to tell a timeout from a dismissal. */
    @Test fun timeoutRemovalFiresTheDeleteIntent() {
        val fired = java.util.concurrent.CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = fired.countDown()
        }
        val action = "${context.packageName}.TEST_TIMEOUT"
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        manager.createNotificationChannel(NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_LOW))
        manager.notify("d", 1, Notification.Builder(context, "test")
            .setSmallIcon(R.drawable.ic_timer_filled)
            .setDeleteIntent(PendingIntent.getBroadcast(context, 0,
                Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE))
            .setTimeoutAfter(1_000)
            .build())
        assertTrue(fired.await(10, java.util.concurrent.TimeUnit.SECONDS))
        context.unregisterReceiver(receiver)
    }

    @Test fun countdownEndsAsUnknownAndOptingOutLeavesNoHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, HistoryDatabase::class.java).build()
        val settings = PreferenceStore(context)
        settings.finishSetup()
        fun history() = runBlocking { db.history().observe().first().filter { it.kind != "CHARGING" } }
        fun download(app: String) = Source(app, Snapshot(app, "Downloading", ongoing = true, value = 10, max = 100), 1, null)
        val timer = Source("timer", Snapshot("example.timer", "Focus timer", ongoing = true, countdown = true,
            whenMs = System.currentTimeMillis() + 4_000, postedAtWall = System.currentTimeMillis()), 1, null)
        var sources = listOf(timer)
        lateinit var runtime: Runtime
        onMain { runtime = Runtime(context, settings, db.history()) { true } }
        waitUntil { runtime.ready.value }
        onMain { runtime.connect { sources } }
        waitUntil { "timer" in runtime.sessions.value }
        waitUntil(10_000) { history().isNotEmpty() }
        assertEquals("ENDED_UNKNOWN", history().single().outcome)
        assertEquals("FOCUS", history().single().variant)
        assertFalse("timer" in runtime.sessions.value)
        onMain { runtime.clearHistory() }
        waitUntil { history().isEmpty() }

        fun posted(tag: String) = manager.activeNotifications.any { it.tag == tag }
        sources = listOf(download("example.excluded"))
        onMain { runtime.sourceChanged(sources.single()) }
        val excludedTag = runtime.sessions.value.getValue("example.excluded").generation
        waitUntil { posted(excludedTag) }
        settings.setExcluded("example.excluded", true)
        waitUntil { "example.excluded" !in runtime.sessions.value && !posted(excludedTag) }

        sources = listOf(download("example.disabled"))
        onMain { runtime.sourceChanged(sources.single()) }
        val disabledTag = runtime.sessions.value.getValue("example.disabled").generation
        waitUntil { posted(disabledTag) }
        settings.setProvider(Kind.PROGRESS, false)
        waitUntil { "example.disabled" !in runtime.sessions.value && !posted(disabledTag) }
        Thread.sleep(500)
        assertTrue("opting out writes no history", history().isEmpty())
        settings.setProvider(Kind.PROGRESS, true)
        settings.setExcluded("example.excluded", false)
        onMain { runtime.disconnect() }
        db.close()
    }

    @Test fun durationsUseHoursMinutesAndSeconds() {
        assertEquals("3 hr", formatDuration(3 * 3_600_000L, java.util.Locale.US))
        assertEquals("1 hr, 5 min", formatDuration(3_900_000, java.util.Locale.US))
        assertEquals("48 sec", formatDuration(48_000, java.util.Locale.US))
        assertEquals("5 sec", formatDuration(5_000, java.util.Locale.US))
        val spanish = formatDuration(3_660_000, java.util.Locale.forLanguageTag("es"))
        assertTrue(spanish, spanish.startsWith("1 h") && "min" in spanish)
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            assertTrue("timed out", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
    }

    private fun session(tag: String, reading: Reading) =
        Session(Observation(tag, "example", "Example", reading), tag, 0, 0)

    private fun charging(paused: Boolean = false) =
        Reading.Charging(50, 8.0, 4_000, 300, null, Plug.USB, true, null, null, paused)
}
