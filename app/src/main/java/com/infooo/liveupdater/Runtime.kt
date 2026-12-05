package com.infooo.liveupdater

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.*
import com.infooo.liveupdater.notifications.*
import com.infooo.liveupdater.providers.charging.BatteryApi
import com.infooo.liveupdater.providers.charging.Charging
import com.infooo.liveupdater.providers.progress.NotificationParser
import com.infooo.liveupdater.providers.progress.Parsed
import java.io.IOException
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

private const val MAX_ACTIVE = 128
private const val HISTORY_BUFFER = 256
private const val DEADLINE_JITTER_MS = 500L

data class Access(val listener: Boolean = false, val connected: Boolean = false,
                  val notifications: Boolean = false, val promotion: Boolean = false)

internal class Runtime(
    private val context: Context,
    val settings: PreferenceStore,
    private val historyDao: HistoryDao,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableAccess = MutableStateFlow(Access())
    val access = mutableAccess.asStateFlow()
    private val mutableOptions = MutableStateFlow(Options())
    val options = mutableOptions.asStateFlow()
    private val mutableReady = MutableStateFlow(false)
    val ready = mutableReady.asStateFlow()
    private val mutableStorageIssue = MutableStateFlow(false)
    val storageIssue = mutableStorageIssue.asStateFlow()
    private val cutoff = MutableStateFlow(historyCutoff(System.currentTimeMillis()))
    val history = combine(historyDao.observe(), cutoff) { entries, oldest ->
        entries.filter { it.endedAtMs > oldest }
    }

    private val historyOps = Channel<suspend () -> Unit>(HISTORY_BUFFER)
    private val metadata = MutableStateFlow<Map<String, Identity>>(emptyMap())
    private val detected = MutableStateFlow<Set<String>>(emptySet())
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val publisher = Publisher(context)
    private val presentation = Presentation(scope, SystemClock::elapsedRealtime, publisher)
    private val reducer = Reducer(SystemClock::elapsedRealtime, System::currentTimeMillis,
        { UUID.randomUUID().toString() }, ::record)
    val sessions = reducer.sessions

    private val parser = NotificationParser(context.packageName)
    private val battery = BatteryApi(context, scope, Charging(context.packageName, context.getString(R.string.app_name)),
        ::event)
    private val sourceIntents = mutableMapOf<String, PendingIntent>()
    private val deadlines = mutableMapOf<String, Job>()
    private val timerTimes = mutableMapOf<String, Long>()
    private val sourcePosts = mutableMapOf<String, Long>()
    private var sourceSnapshot: (() -> List<Source>)? = null
    private var foreground = false
    private var watchingTime = false
    private var reconciling = false
    private val earlyDismissals = mutableSetOf<String>()
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            pruneHistory()
            reconcileSources(timeChanged = true)
            render(force = true)
        }
    }

    init {
        scope.launch {
            for (operation in historyOps) {
                try {
                    operation()
                } catch (_: android.database.sqlite.SQLiteException) {
                    mutableStorageIssue.value = true
                }
            }
        }
        scope.launch {
            // Snapshot startup identities before accepting any callbacks or canceling owned notifications.
            metadata.value = settings.restore(settings.data.first()).filterValues {
                it.startedWall > System.currentTimeMillis() - RETENTION_MS
            }
            for (tag in earlyDismissals) applyDismissal(tag)
            earlyDismissals.clear()
            scope.launch { metadata.collect { records -> persist { saveIdentities(records) } } }
            scope.launch {
                detected.collect { packages ->
                    if (packages.isNotEmpty()) persist { detect(packages) }
                }
            }
            settings.options.collect { next ->
                val previous = options.value
                mutableOptions.value = next
                if (!ready.value) {
                    mutableReady.value = true
                    refresh()
                    pruneHistory()
                    publisher.reconcile(sessions.value.values.filterNot { it.suppressed }.map { it.generation }.toSet())
                } else {
                    applyPreferences(previous, next)
                }
            }
        }
    }

    fun save(operation: suspend PreferenceStore.() -> Unit) {
        scope.launch { persist(operation) }
    }

    private suspend fun persist(operation: suspend PreferenceStore.() -> Unit) {
        try {
            settings.operation()
        } catch (_: IOException) {
            mutableStorageIssue.value = true
        }
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) pruneHistory()
        refresh()
    }

    fun refresh() {
        if (!ready.value) return
        val previous = access.value
        val granted = listenerGranted()
        val next = Access(granted, granted && sourceSnapshot != null, publisher.canPost(), publisher.canPromote())
        mutableAccess.value = next
        if (!next.listener) {
            reducer.endMatching { it.reading.kind != Kind.CHARGING }
            metadata.value = metadata.value.filterKeys { it == Charging.KEY }
            sourceIntents.clear()
            removeDeadlines()
        } else if (next.connected && !previous.connected) {
            reconcileSources()
        }
        val monitor = foreground || next.connected
        if (monitor != watchingTime) {
            watchingTime = monitor
            if (monitor) context.registerReceiver(timeReceiver, IntentFilter(Intent.ACTION_TIME_CHANGED), Context.RECEIVER_NOT_EXPORTED)
            else context.unregisterReceiver(timeReceiver)
        }
        monitorBattery()
        render(force = previous.notifications != next.notifications || previous.promotion != next.promotion)
    }

    private fun monitorBattery() {
        if (!options.value.setupDone || Kind.CHARGING !in options.value.enabled) {
            battery.setRunning(false)
            reducer.endMatching { it.reading.kind == Kind.CHARGING }
            metadata.value -= Charging.KEY
        } else {
            val monitor = foreground || access.value.connected
            battery.setRunning(monitor)
            if (!monitor) reducer.suspendMatching { it.reading.kind == Kind.CHARGING }
        }
    }

    fun connect(snapshot: () -> List<Source>) {
        sourceSnapshot = snapshot
        refresh()
    }

    fun disconnect() {
        sourceSnapshot = null
        if (!ready.value) return
        if (listenerGranted()) reducer.suspendMatching { it.reading.kind != Kind.CHARGING }
        sourceIntents.clear()
        sourcePosts.clear()
        removeDeadlines()
        refresh()
    }

    private fun listenerGranted() =
        manager.isNotificationListenerAccessGranted(ComponentName(context, SourceListener::class.java))

    fun sourceChanged(source: Source) {
        if (!ready.value || !access.value.connected) return
        if (!listenerGranted()) {
            refresh()
            return
        }
        observeSource(source)
    }

    fun sourceRemoved(key: String, postTime: Long) {
        if (!ready.value || !access.value.connected || postTime < (sourcePosts[key] ?: 0)) return
        event(ProviderEvent.Ended(key, Outcome.ENDED_UNKNOWN))
    }

    private fun applyPreferences(previous: Options, next: Options) {
        if (previous.enabled != next.enabled || previous.excluded != next.excluded) {
            reducer.endMatching { it.reading.kind !in next.enabled || it.packageName in next.excluded }
            reconcileSources()
        }
        monitorBattery()
        render()
    }

    private fun reconcileSources(timeChanged: Boolean = false) {
        if (!access.value.connected) return
        val sources = sourceSnapshot?.invoke().orEmpty()
        val present = sources.map { it.key }.toSet()
        reconciling = true
        reducer.endMatching { it.reading.kind != Kind.CHARGING && it.key !in present }
        metadata.value = metadata.value.filterKeys { it == Charging.KEY || it in present }
        sources.forEach { observeSource(it, timeChanged) }
        reconciling = false
        removeDeadlines()
        publisher.reconcile(sessions.value.values.filterNot { it.suppressed }.map { it.generation }.toSet())
        render()
    }

    private fun observeSource(source: Source, timeChanged: Boolean = false) {
        val snapshot = source.snapshot
        val parsed = parser.parse(snapshot, System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            snapshot.packageName in options.value.excluded)
        val existing = sessions.value[source.key]?.observation?.reading
        when (parsed) {
            is Parsed.Active -> {
                if (snapshot.packageName !in options.value.detected) {
                    detected.value = (setOf(snapshot.packageName) + detected.value).take(MAX_ACTIVE).toSet()
                }
                if (parsed.reading.kind !in options.value.enabled) {
                    event(ProviderEvent.Ended(source.key, Outcome.ENDED_UNKNOWN))
                    return
                }
                if (existing == null && sessions.value.size >= MAX_ACTIVE) return
                val timer = parsed.reading as? Reading.Timer
                val oldTimer = existing as? Reading.Timer
                val stableDeadline = timer?.deadline != null && oldTimer?.deadline != null &&
                    timer.phase == oldTimer.phase && abs(timer.deadline - oldTimer.deadline) < DEADLINE_JITTER_MS
                val reading = if (!timeChanged && stableDeadline) oldTimer ?: parsed.reading else parsed.reading
                event(ProviderEvent.Observed(Observation(source.key, snapshot.packageName,
                    sessions.value[source.key]?.observation?.label ?: label(snapshot.packageName),
                    reading, parsed.reset)))
                val current = sessions.value[source.key] ?: return
                sourcePosts[source.key] = source.postTime
                sourceIntents.remove(source.key)
                source.intent?.let { sourceIntents[source.key] = it }
                setDeadline(current, timeChanged)
            }
            is Parsed.Finished -> event(ProviderEvent.Ended(source.key, parsed.outcome))
            Parsed.Reject -> event(ProviderEvent.Ended(source.key, Outcome.ENDED_UNKNOWN))
        }
    }

    private fun setDeadline(session: Session, force: Boolean) {
        val observation = session.observation
        val deadline = (observation.reading as? Reading.Timer)?.deadline
        val key = observation.key
        if (!force && deadlines[key] != null && timerTimes[key] == deadline) return
        deadlines.remove(key)?.cancel()
        timerTimes.remove(key)
        if (deadline == null) return
        timerTimes[key] = deadline
        val expiry = scope.launch(start = CoroutineStart.LAZY) {
            delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            deadlines.remove(key)
            timerTimes.remove(key)
            event(ProviderEvent.Ended(key, Outcome.ENDED_UNKNOWN))
        }
        deadlines[key] = expiry
        expiry.start()
    }

    private fun removeDeadlines() {
        for (key in deadlines.keys.toList()) {
            if (key !in sessions.value) {
                deadlines.remove(key)?.cancel()
                timerTimes.remove(key)
                sourceIntents.remove(key)
            }
        }
    }

    private fun event(event: ProviderEvent) {
        when (event) {
            is ProviderEvent.Observed -> {
                val key = event.value.key
                reducer.accept(event, metadata.value[key])
                sessions.value[key]?.let { metadata.value += key to it.identity() }
            }
            is ProviderEvent.Ended -> {
                reducer.accept(event)
                metadata.value -= event.key
                sourceIntents.remove(event.key)
                sourcePosts.remove(event.key)
                deadlines.remove(event.key)?.cancel()
                timerTimes.remove(event.key)
            }
        }
        if (!reconciling) render()
    }

    fun dismiss(tag: String) {
        if (tag.startsWith("lab-")) return
        if (!ready.value) {
            if (earlyDismissals.size < MAX_ACTIVE) earlyDismissals.add(tag)
            return
        }
        applyDismissal(tag)
        render()
    }

    private fun applyDismissal(tag: String) {
        reducer.dismiss(tag)
        metadata.value = metadata.value.mapValues { (_, identity) ->
            if (identity.generation == tag) identity.copy(suppressed = true) else identity
        }
    }

    private fun render(force: Boolean = false) {
        if (!ready.value) return
        presentation.render(sessions.value.values, options.value.pill,
            access.value.notifications, access.value.promotion, force)
    }

    fun launchSource(generation: String): Boolean {
        val observation = sessions.value.values.firstOrNull { it.generation == generation }?.observation ?: return false
        if (observation.reading.kind == Kind.CHARGING) return false
        try {
            sourceIntents[observation.key]?.let {
                it.send()
                return true
            }
        } catch (_: PendingIntent.CanceledException) {
            sourceIntents.remove(observation.key)
        } catch (_: SecurityException) {
            sourceIntents.remove(observation.key)
        }
        return try {
            context.packageManager.getLaunchIntentSenderForPackage(observation.packageName)
                .sendIntent(context, 0, null, null, null)
            true
        } catch (_: android.content.IntentSender.SendIntentException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun label(packageName: String): String = try {
        context.packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            .loadLabel(context.packageManager).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

    fun clearHistory() {
        enqueueHistory { historyDao.clear() }
        val retained = sessions.value.values.filterNot { it.suppressed }.map { it.observation.key }.toSet()
        metadata.value = metadata.value.filterKeys { it in retained }
    }

    fun pruneHistory() {
        val oldest = historyCutoff(System.currentTimeMillis())
        cutoff.value = oldest
        enqueueHistory { historyDao.expire(oldest) }
    }

    private fun record(terminal: Terminal) {
        val session = terminal.session
        val observation = session.observation
        metadata.value -= observation.key
        sourceIntents.remove(observation.key)
        sourcePosts.remove(observation.key)
        deadlines.remove(observation.key)?.cancel()
        timerTimes.remove(observation.key)
        val now = System.currentTimeMillis()
        val battery = observation.reading as? Reading.Charging
        enqueueHistory {
            historyDao.insert(HistoryEntry(session.generation, observation.packageName, observation.label,
                observation.reading.kind.name, terminal.outcome.name, terminal.durationMs, now,
                battery?.averageWatts, battery?.peakWatts))
            historyDao.expire(historyCutoff(now))
        }
    }

    private fun enqueueHistory(operation: suspend () -> Unit) {
        if (historyOps.trySend(operation).isFailure) mutableStorageIssue.value = true
    }

    private fun Session.identity() = Identity(generation, startedWall, suppressed)
}
