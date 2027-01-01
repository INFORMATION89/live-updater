package com.infooo.liveupdater.lab

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.infooo.liveupdater.R
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.notifications.Presentation
import com.infooo.liveupdater.notifications.Publisher
import com.infooo.liveupdater.providers.charging.Charging
import com.infooo.liveupdater.providers.charging.Sample
import com.infooo.liveupdater.ui.LAB_TAG_PREFIX
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val LAB_PROGRESS = "progress"
internal const val LAB_TIMER = "timer"
internal const val LAB_CHANNEL = "developer_lab"
/** A forgotten simulation is stopped after this long without input, even if the process has died. */
internal const val LAB_TIMEOUT_MS = 15 * MINUTE_MS
private const val STATUS_SETTLE_MS = 500L
private const val VOLTAGE_MV = 4_000
private const val SAMPLE_PERCENT = 45
private const val ETA_MS = 65 * MINUTE_MS
private const val TEMPERATURE_TENTHS = 315

internal data class LabStatus(val session: Session, val posted: Boolean, val promoted: Boolean)

/**
 * Owns the synthetic activities for the life of the process, independent of any screen. It has its
 * own reducer with no terminal sink and its own channel, so it cannot write history or touch sources.
 */
internal class Simulation(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val label = context.getString(R.string.lab)
    private val app = context.packageName
    private val publisher = Publisher(context, LAB_CHANNEL, R.string.lab, timeoutMs = LAB_TIMEOUT_MS)
    private val presentation = Presentation(scope, SystemClock::elapsedRealtime, publisher)
    private val reducer = Reducer(SystemClock::elapsedRealtime, System::currentTimeMillis,
        { LAB_TAG_PREFIX + UUID.randomUUID() }, {})
    private val charging = Charging(app, label)
    private var expiry: Job? = null
    private var timeout: Job? = null
    private var settle: Job? = null
    private var remainingMs: Long? = null

    var statuses by mutableStateOf(emptyList<LabStatus>())
        private set
    var samples by mutableIntStateOf(0)
        private set
    var posts by mutableIntStateOf(0)
        private set
    var canPost by mutableStateOf(publisher.canPost())
        private set
    var canPromote by mutableStateOf(publisher.canPromote())
        private set
    var eligible by mutableStateOf(false)
        private set
    var blocked by mutableStateOf(false)
        private set
    var noPromotion by mutableStateOf(false)
        private set

    fun reading(key: String): Reading? = reducer.sessions.value[key]?.observation?.reading

    fun progress(percent: Int?, operation: Operation = currentOperation(), paused: Boolean = false) =
        send(LAB_PROGRESS, Reading.Progress(percent, paused, operation))

    private fun currentOperation() = (reading(LAB_PROGRESS) as? Reading.Progress)?.operation ?: Operation.DOWNLOAD

    fun timer(phase: Phase, durationMs: Long, reset: Boolean = false) {
        remainingMs = null
        startTimer(phase, durationMs, reset)
    }

    fun pauseTimer() {
        val timer = reading(LAB_TIMER) as? Reading.Timer ?: return
        val deadline = timer.deadline ?: return
        expiry?.cancel()
        remainingMs = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        send(LAB_TIMER, Reading.Timer(timer.phase, null))
    }

    fun resumeTimer() {
        val timer = reading(LAB_TIMER) as? Reading.Timer ?: return
        startTimer(timer.phase, remainingMs ?: return, reset = false)
    }

    private fun startTimer(phase: Phase, durationMs: Long, reset: Boolean) {
        expiry?.cancel()
        // Every restart is a new activity, including a second one in a row.
        if (reset) reducer.accept(ProviderEvent.Ended(LAB_TIMER, Outcome.CANCELED))
        send(LAB_TIMER, Reading.Timer(phase, SystemClock.elapsedRealtime() + durationMs))
        expiry = scope.launch {
            delay(durationMs)
            end(LAB_TIMER, Outcome.ENDED_UNKNOWN)
        }
    }

    fun battery(
        watts: Double?,
        eta: Long = ETA_MS,
        charging: Boolean = true,
        full: Boolean = false,
        plugged: Boolean = true,
    ) {
        samples++
        val current = watts?.let { (it * 1_000_000_000.0 / VOLTAGE_MV).toInt() } ?: Int.MIN_VALUE
        val sample = Sample(SystemClock.elapsedRealtime(), if (full) 100 else SAMPLE_PERCENT, 100, VOLTAGE_MV,
            TEMPERATURE_TENTHS, current, eta, if (plugged) Plug.USB else null, charging && !full, full, true)
        this.charging.sample(sample)?.let { reducer.accept(it) }
        touched()
    }

    fun end(key: String, outcome: Outcome) {
        if (key == LAB_TIMER) expiry?.cancel()
        if (key == Charging.KEY) charging.reset()
        reducer.accept(ProviderEvent.Ended(key, outcome))
        touched()
    }

    fun setPermissionBlocked(value: Boolean) {
        blocked = value
        render()
    }

    fun setPromotionBlocked(value: Boolean) {
        noPromotion = value
        render()
    }

    fun dismiss(tag: String) {
        reducer.dismiss(tag)
        render()
    }

    /** Re-reads Android permission and posting state, for example after returning from settings. */
    fun refresh() {
        render()
        presentation.restoreMissing()
    }

    fun reset() {
        expiry?.cancel()
        timeout?.cancel()
        remainingMs = null
        reducer.discard { true }
        charging.reset()
        render()
        publisher.reconcile(emptySet())
    }

    private fun send(key: String, reading: Reading) {
        reducer.accept(ProviderEvent.Observed(Observation(key, app, label, reading)))
        touched()
    }

    private fun touched() {
        timeout?.cancel()
        timeout = scope.launch {
            delay(LAB_TIMEOUT_MS)
            reset()
        }
        render()
    }

    private fun render() {
        canPost = publisher.canPost()
        canPromote = publisher.canPromote()
        presentation.render(reducer.sessions.value.values, Pill.WATTS,
            canPublish = canPost && canPromote && !blocked && !noPromotion)
        readStatus()
        // Android applies a post asynchronously, so its flags are read once more shortly after.
        settle?.cancel()
        settle = scope.launch {
            delay(STATUS_SETTLE_MS)
            readStatus()
        }
    }

    private fun readStatus() {
        statuses = reducer.sessions.value.values.map {
            LabStatus(it, publisher.matching(it.generation), publisher.promoted(it.generation))
        }
        eligible = publisher.structural
        posts = publisher.posts
    }
}
