package com.infooo.liveupdater.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.infooo.liveupdater.R
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.notifications.Presentation
import com.infooo.liveupdater.notifications.Publisher
import com.infooo.liveupdater.providers.charging.Charging
import com.infooo.liveupdater.providers.charging.Sample
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

private const val PROGRESS = "progress"
private const val TIMER = "timer"
private const val CHANNEL = "developer_lab"

internal fun cleanupLab(context: Context) {
    Publisher(context, CHANNEL, R.string.lab, demo = true).reconcile(emptySet())
}

internal fun labTitle() = R.string.lab

@Composable
internal fun LabEntry(open: () -> Unit) {
    Button(onClick = open) { Text(stringResource(R.string.lab)) }
}

internal fun LazyListScope.labContent(close: () -> Unit) {
    item("developer_lab") {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val simulation = remember(context, scope) { Simulation(context, scope) }
        DisposableEffect(simulation) {
            simulation.cleanOrphans()
            onDispose { simulation.reset() }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { simulation.reset() }
        Column(verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
            TextButton(onClick = close) { Text(stringResource(R.string.back)) }
            Text(stringResource(R.string.lab_intro))
            Text(stringResource(R.string.lab_counts, simulation.samples, simulation.posts, simulation.activeIds.size))
            for (id in simulation.activeIds) Text(id)
            Text(stringResource(R.string.lab_flags,
                flag(simulation.permission), flag(!simulation.blocked), flag(simulation.structural), simulation.promoted,
            ))
            LabButton(R.string.lab_determinate) { simulation.progress(20) }
            LabButton(R.string.lab_indeterminate) { simulation.progress(null) }
            LabButton(R.string.lab_update) { simulation.progress(65) }
            LabButton(R.string.lab_finish) { simulation.end(PROGRESS, Outcome.COMPLETED) }
            LabButton(R.string.lab_cancel) { simulation.end(PROGRESS, Outcome.CANCELED) }
            LabButton(R.string.lab_focus) { simulation.timer(Phase.FOCUS, 25 * MINUTE_MS) }
            LabButton(R.string.lab_break) { simulation.timer(Phase.BREAK, 5 * MINUTE_MS) }
            LabButton(R.string.lab_pause) { simulation.timer(simulation.phase, null) }
            LabButton(R.string.lab_reset_timer) { simulation.timer(simulation.phase, 5 * MINUTE_MS, reset = true) }
            LabButton(R.string.lab_charge) { simulation.battery() }
            LabButton(R.string.lab_missing) { simulation.battery(current = Int.MIN_VALUE, eta = -1) }
            LabButton(R.string.lab_negative) { simulation.battery(current = -100_000) }
            LabButton(R.string.lab_full) { simulation.battery(full = true) }
            LabButton(R.string.lab_unplug) { simulation.battery(plugged = false) }
            LabButton(R.string.lab_multiple) {
                simulation.progress(38)
                simulation.timer(Phase.FOCUS, 25 * MINUTE_MS)
                simulation.battery()
            }
            LabSwitch(R.string.lab_permission, simulation.blocked) { simulation.setPermissionBlocked(it) }
            LabSwitch(R.string.lab_promotion, simulation.noPromotion) { simulation.setPromotionBlocked(it) }
            LabButton(R.string.lab_reset, simulation::reset)
        }
    }
}

@Composable
private fun flag(value: Boolean) = stringResource(if (value) R.string.lab_yes else R.string.lab_no)

@Composable
private fun LabButton(label: Int, action: () -> Unit) {
    TextButton(onClick = action) { Text(stringResource(label)) }
}

@Composable
private fun LabSwitch(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    val text = stringResource(label)
    Row(horizontalArrangement = Arrangement.spacedBy(relatedSpacing)) {
        Switch(checked, change, Modifier.semantics { contentDescription = text })
        Text(text)
    }
}

private class Simulation(context: Context, scope: CoroutineScope) {
    private var clock = SystemClock.elapsedRealtime()
    private val label = context.getString(R.string.lab)
    private val app = context.packageName
    private val publisher = Publisher(context, CHANNEL, R.string.lab, demo = true, elapsed = { clock })
    private val presentation = Presentation(scope, { clock }, publisher)
    private val reducer = Reducer({ clock }, { clock }, { "lab-${UUID.randomUUID()}" }, {})
    private val charging = Charging(app, label)
    var samples by mutableIntStateOf(0)
        private set
    var posts by mutableIntStateOf(0)
        private set
    var activeIds by mutableStateOf(emptyList<String>())
        private set
    var promoted by mutableIntStateOf(0)
        private set
    var structural by mutableStateOf(false)
        private set
    var permission by mutableStateOf(publisher.canPost())
        private set
    var blocked by mutableStateOf(false)
        private set
    var noPromotion by mutableStateOf(false)
        private set
    var phase = Phase.FOCUS
        private set

    fun cleanOrphans() = publisher.reconcile(emptySet())

    fun progress(percent: Int?) = send(PROGRESS, Reading.Progress(percent))

    fun timer(phase: Phase, durationMs: Long?, reset: Boolean = false) {
        this.phase = phase
        send(TIMER, Reading.Timer(phase, durationMs?.let { clock + it }), reset)
    }

    fun battery(
        current: Int = 2_000_000,
        eta: Long = 65 * MINUTE_MS,
        full: Boolean = false,
        plugged: Boolean = true,
    ) {
        clock += 5 * SECOND_MS
        samples++
        val plug = if (plugged) Plug.USB else null
        val percent = if (full) 100 else 45
        val sample = Sample(clock, percent, 100, 4_000, 315, current, eta, plug,
            plugged && !full && current != -100_000, full, true)
        charging.sample(sample)?.let { reducer.accept(it) }
        render()
    }

    fun end(key: String, outcome: Outcome) {
        reducer.accept(ProviderEvent.Ended(key, outcome))
        render()
    }

    fun setPermissionBlocked(value: Boolean) {
        blocked = value
        render()
    }

    fun setPromotionBlocked(value: Boolean) {
        noPromotion = value
        render()
    }

    fun reset() {
        reducer.suspendMatching { true }
        charging.reset()
        render()
        cleanOrphans()
    }

    private fun send(key: String, reading: Reading, reset: Boolean = false) {
        clock += 2 * SECOND_MS
        reducer.accept(ProviderEvent.Observed(Observation(key, app, label, reading, reset)))
        render()
    }

    private fun render() {
        permission = publisher.canPost()
        presentation.render(reducer.sessions.value.values, Pill.WATTS, permission && !blocked, !noPromotion)
        activeIds = reducer.sessions.value.values.map { it.generation }
        structural = publisher.structural
        promoted = publisher.actualPromoted()
        posts = publisher.posts
    }
}
