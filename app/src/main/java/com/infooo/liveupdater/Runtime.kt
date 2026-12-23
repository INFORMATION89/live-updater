package com.infooo.liveupdater

import android.app.ActivityOptions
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
// How long an unreadable but still ongoing source keeps its last presentation.
private const val STALE_GRACE_MS = 30 * SECOND_MS

data class Access(val listener: Boolean = false, val connected: Boolean = false,
                  val notifications: Boolean = false, val promotion: Boolean = false,
                  val dnd: Boolean = false)

internal class Runtime(
    private val context: Context,
    val settings: PreferenceStore,
    private val historyDao: HistoryDao,
    private val listenerGranted: () -> Boolean = {
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, SourceListener::class.java))
    },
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
    // The cutoff tick re-evaluates retention after a wall clock change.
    val history = combine(historyDao.observe(), cutoff) { entries, _ -> entries }
        .retained(System::currentTimeMillis)

    private val historyOps = Channel<suspend () -> Unit>(HISTORY_BUFFER)
    private val metadata = MutableStateFlow<Map<String, Identity>>(emptyMap())
    private val detected = MutableStateFlow<Set<String>>(emptySet())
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
    private val staleJobs = mutableMapOf<String, Job>()
    private var sourceSnapshot: (() -> List<Source>?)? = null
    private var foreground = false
    private var watchingTime = false
    private var reconciling = false
    private val earlyDismissals = mutableSetOf<String>()
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            pruneHistory()
            expireTimers()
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
            try {
                start()
            } catch (_: IOException) {
                // Without readable settings there is no verified consent, so nothing is processed.
                mutableStorageIssue.value = true
                halt()
            }
        }
    }

    // Choices can no longer be read, so stop rather than act on stale ones.
    private fun halt() {
        mutableReady.value = false
        battery.reset()
        forget { true }
        render(force = true, halted = true)
        publisher.reconcile(emptySet())
    }

    private suspend fun start() {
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
                publisher.reconcile(presentableTags())
                refresh()
                pruneHistory()
            } else {
                applyPreferences(previous, next)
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
        expireTimers()
        val previous = access.value
        val granted = listenerGranted()
        val next = Access(granted, granted && sourceSnapshot != null, publisher.canPost(), publisher.canPromote(),
            dndAccess())
        mutableAccess.value = next
        if (!next.listener) {
            // Lost permission ends the observed segment with an unknown outcome (READINESS section 4).
            reducer.endMatching { it.reading.kind != Kind.CHARGING }
            metadata.value = metadata.value.filterKeys { it == Charging.KEY }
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
        // Event-driven repair of an update Android no longer lists; dismissed sessions are never presentable.
        presentation.restoreMissing()
    }

    private fun monitorBattery() {
        if (!options.value.setupDone || Kind.CHARGING !in options.value.enabled) {
            battery.reset()
            forget { it.reading.kind == Kind.CHARGING }
            metadata.value -= Charging.KEY
        } else {
            val monitor = foreground || access.value.connected
            if (!monitor) reducer.lose { it.reading.kind == Kind.CHARGING }
            battery.setRunning(monitor)
        }
    }

    /** A user grant in Android settings, not a runtime permission; it never bypasses DND by itself. */
    private fun dndAccess() =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted()

    private fun forget(predicate: (Observation) -> Boolean) {
        val keys = sessions.value.values.filter { predicate(it.observation) }.map { it.observation.key }
        reducer.discard(predicate)
        // An opted-out session is not restored: keeping its identity would reuse its generation
        // and its dismissed state if the same source were enabled again.
        metadata.value -= keys.toSet()
        keys.forEach(::release)
    }

    private fun release(key: String) {
        sourceIntents.remove(key)
        sourcePosts.remove(key)
        deadlines.remove(key)?.cancel()
        timerTimes.remove(key)
        staleJobs.remove(key)?.cancel()
    }

    /** [snapshot] returns null when Android cannot currently list notifications. */
    fun connect(snapshot: () -> List<Source>?) {
        sourceSnapshot = snapshot
        refresh()
    }

    fun disconnect() {
        sourceSnapshot = null
        if (!ready.value) return
        reducer.lose { it.reading.kind != Kind.CHARGING }
        sourceIntents.clear()
        sourcePosts.clear()
        staleJobs.values.forEach { it.cancel() }
        staleJobs.clear()
        refresh()
        render()
    }

    fun sourceChanged(source: Source) {
        if (!ready.value || !options.value.setupDone || !access.value.connected) return
        if (!listenerGranted()) {
            refresh()
            return
        }
        observeSource(source)
    }

    fun sourceRemoved(key: String, postTime: Long, snoozed: Boolean = false) {
        if (!ready.value || !access.value.connected || postTime < (sourcePosts[key] ?: 0)) return
        if (snoozed) {
            reducer.hold(key)
            render()
        } else event(ProviderEvent.Ended(key, Outcome.ENDED_UNKNOWN))
    }

    private fun applyPreferences(previous: Options, next: Options) {
        if (previous.enabled != next.enabled || previous.excluded != next.excluded || previous.setupDone != next.setupDone) {
            forget { it.reading.kind != Kind.CHARGING && (it.reading.kind !in next.enabled || it.packageName in next.excluded) }
            reconcileSources()
        }
        monitorBattery()
        render()
    }

    private fun reconcileSources(timeChanged: Boolean = false) {
        if (!options.value.setupDone || !access.value.connected) return
        val sources = sourceSnapshot?.invoke() ?: return
        val present = sources.map { it.key }.toSet()
        reconciling = true
        reducer.endMatching { it.reading.kind != Kind.CHARGING && it.key !in present }
        metadata.value = metadata.value.filterKeys { it == Charging.KEY || it in present }
        sources.forEach { observeSource(it, timeChanged) }
        reconciling = false
        publisher.reconcile(presentableTags())
        render()
    }

    private fun presentableTags() = sessions.value.values.filter { it.presentable }.map { it.generation }.toSet()

    private fun observeSource(source: Source, timeChanged: Boolean = false) {
        if (source.snoozed) {
            reducer.hold(source.key)
            if (!reconciling) render()
            return
        }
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
                    forget { it.key == source.key }
                    render()
                    return
                }
                if (existing == null && sessions.value.size >= MAX_ACTIVE) return
                staleJobs.remove(source.key)?.cancel()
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
            Parsed.Yield, Parsed.Reject -> when (
                missingEvidence(existing != null, parsed == Parsed.Yield, snapshot.ongoing)
            ) {
                Missing.KEEP -> Unit
                Missing.END -> event(ProviderEvent.Ended(source.key, Outcome.ENDED_UNKNOWN))
                Missing.HOLD_NOW -> {
                    staleJobs.remove(source.key)?.cancel()
                    reducer.hold(source.key)
                    if (!reconciling) render()
                }
                Missing.HOLD_AFTER_GRACE -> if (source.key !in staleJobs) {
                    staleJobs[source.key] = scope.launch {
                        delay(STALE_GRACE_MS)
                        staleJobs.remove(source.key)
                        reducer.hold(source.key)
                        render()
                    }
                }
            }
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
                release(event.key)
            }
        }
        if (!reconciling) render()
    }

    /** Ends countdowns whose deadline passed while the expiry job could not run. */
    fun expireTimers() {
        if (!ready.value) return
        val now = SystemClock.elapsedRealtime()
        reducer.endMatching { observation ->
            (observation.reading as? Reading.Timer)?.deadline?.let { timerExpired(it, now) } == true
        }
        render()
    }

    fun dismiss(tag: String) {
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

    private fun render(force: Boolean = false, halted: Boolean = false) {
        if (!ready.value && !halted) return
        presentation.render(sessions.value.values, options.value.pill, options.value.cardPercent,
            access.value.notifications && access.value.promotion, force)
    }

    fun launchSource(generation: String): Boolean {
        val observation = sessions.value.values.firstOrNull { it.generation == generation }?.observation ?: return false
        if (observation.reading.kind == Kind.CHARGING) return false
        try {
            sourceIntents[observation.key]?.let {
                // The tap happened in our visible screen; Android 16 needs that delegated explicitly.
                val allow = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE,
                )
                it.send(context, 0, null, null, null, null, allow.toBundle())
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

    // Active-session identities are not history; keeping them preserves dismissals.
    fun clearHistory() = enqueueHistory { historyDao.clear() }

    fun pruneHistory() {
        val oldest = historyCutoff(System.currentTimeMillis())
        cutoff.value = oldest
        enqueueHistory { historyDao.expire(oldest) }
    }

    private fun record(terminal: Terminal) {
        val session = terminal.session
        val observation = session.observation
        metadata.value -= observation.key
        release(observation.key)
        val now = System.currentTimeMillis()
        val battery = observation.reading as? Reading.Charging
        enqueueHistory {
            historyDao.insert(HistoryEntry(session.generation, observation.packageName, observation.label,
                observation.reading.kind.name, terminal.outcome.name, terminal.durationMs, now,
                battery?.averageWatts, battery?.peakWatts, observation.reading.variant?.name))
            historyDao.expire(historyCutoff(now))
        }
    }

    private fun enqueueHistory(operation: suspend () -> Unit) {
        if (historyOps.trySend(operation).isFailure) mutableStorageIssue.value = true
    }

    private fun Session.identity() = Identity(generation, startedWall, suppressed)
}
