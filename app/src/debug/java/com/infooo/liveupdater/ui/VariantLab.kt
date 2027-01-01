package com.infooo.liveupdater.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.infooo.liveupdater.R
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.lab.*
import com.infooo.liveupdater.notifications.Publisher
import com.infooo.liveupdater.notifications.activityIcon
import com.infooo.liveupdater.notifications.icon
import com.infooo.liveupdater.notifications.title
import com.infooo.liveupdater.providers.charging.Charging
import kotlin.math.roundToInt

internal const val LAB_TAG_PREFIX = "lab-"
private const val DEFAULT_PERCENT = 38f
private const val DEFAULT_WATTS = 8f
private const val DEFAULT_MINUTES = 25f
private val wattRange = 0.5f..45f
private val minuteRange = 1f..60f

private var simulation: Simulation? = null

private fun simulation(context: Context) =
    simulation ?: Simulation(context.applicationContext).also { simulation = it }

/** Cancels lab notifications left by a previous process. */
internal fun cleanupLab(context: Context) {
    if (simulation == null) Publisher(context, LAB_CHANNEL, R.string.lab).reconcile(emptySet())
}

internal fun dismissLab(tag: String): Boolean {
    if (!tag.startsWith(LAB_TAG_PREFIX)) return false
    simulation?.dismiss(tag)
    return true
}

internal fun labTitle() = R.string.lab

@Composable
internal fun LabEntry(open: () -> Unit) {
    Button(onClick = open) { Text(stringResource(R.string.lab)) }
}

internal fun LazyListScope.labContent(close: () -> Unit) {
    item("lab_header") {
        TextButton(onClick = close) { Text(stringResource(R.string.back)) }
        Text(stringResource(R.string.lab_intro, LAB_TIMEOUT_MS / MINUTE_MS))
    }
    item("lab_progress") { ProgressCard(resumedSimulation()) }
    item("lab_timer") { TimerCard(resumedSimulation()) }
    item("lab_charging") { ChargingCard(resumedSimulation()) }
    item("lab_global") { GlobalCard(resumedSimulation()) }
}

/** Each card refreshes on resume, because any one of them may be the only one on screen. */
@Composable
private fun resumedSimulation(): Simulation {
    val lab = simulation(LocalContext.current)
    LifecycleResumeEffect(lab) {
        lab.refresh()
        onPauseOrDispose {}
    }
    return lab
}

@Composable
private fun ProgressCard(lab: Simulation) {
    val status = lab.statuses.firstOrNull { it.session.observation.key == LAB_PROGRESS }
    val reading = status?.session?.observation?.reading as? Reading.Progress
    var percent by rememberSaveable { mutableFloatStateOf(DEFAULT_PERCENT) }
    val value = percent.roundToInt()
    ActivityCard(reading?.icon ?: activityIcon(Kind.PROGRESS), stringResource(R.string.progress)) {
        Status(status)
        reading?.percent?.let { LinearProgressIndicator(progress = { it / 100f }) }
        LabSlider(stringResource(R.string.lab_percent, value), percent, 0f..100f) { percent = it }
        Actions {
            Action(R.string.lab_download) { lab.progress(value, Operation.DOWNLOAD) }
            Action(R.string.lab_upload) { lab.progress(value, Operation.UPLOAD) }
            Action(R.string.lab_indeterminate) { lab.progress(null) }
            Action(R.string.lab_update, reading != null) { lab.progress(value) }
            Action(R.string.lab_pause, reading != null && !reading.paused) { lab.progress(reading?.percent, paused = true) }
            Action(R.string.lab_resume, reading?.paused == true) { lab.progress(reading?.percent) }
            Action(R.string.lab_finish, reading != null) { lab.end(LAB_PROGRESS, Outcome.COMPLETED) }
            Action(R.string.lab_stop, reading != null) { lab.end(LAB_PROGRESS, Outcome.CANCELED) }
        }
    }
}

@Composable
private fun TimerCard(lab: Simulation) {
    val status = lab.statuses.firstOrNull { it.session.observation.key == LAB_TIMER }
    val reading = status?.session?.observation?.reading as? Reading.Timer
    var minutes by rememberSaveable { mutableFloatStateOf(DEFAULT_MINUTES) }
    val duration = minutes.roundToInt() * MINUTE_MS
    ActivityCard(reading?.icon ?: activityIcon(Kind.TIMER), stringResource(reading?.title ?: R.string.timer)) {
        Status(status)
        LabSlider(stringResource(R.string.minutes, duration / MINUTE_MS), minutes, minuteRange) { minutes = it }
        Actions {
            Action(R.string.lab_focus) { lab.timer(Phase.FOCUS, duration) }
            Action(R.string.lab_break) { lab.timer(Phase.BREAK, duration) }
            Action(R.string.lab_pause, reading != null && !reading.paused) { lab.pauseTimer() }
            Action(R.string.lab_resume, reading?.paused == true) { lab.resumeTimer() }
            Action(R.string.lab_restart, reading != null) { lab.timer(reading?.phase ?: Phase.TIMER, duration, reset = true) }
            Action(R.string.lab_stop, reading != null) { lab.end(LAB_TIMER, Outcome.CANCELED) }
        }
    }
}

@Composable
private fun ChargingCard(lab: Simulation) {
    val status = lab.statuses.firstOrNull { it.session.observation.key == Charging.KEY }
    var watts by rememberSaveable { mutableFloatStateOf(DEFAULT_WATTS) }
    val value = (watts * 10).roundToInt() / 10.0
    ActivityCard(activityIcon(Kind.CHARGING), stringResource(R.string.charging)) {
        Status(status)
        LabSlider(stringResource(R.string.unit_watts, String.format(LocalConfiguration.current.locales[0], "%.1f", value)), watts, wattRange) { watts = it }
        Actions {
            Action(R.string.lab_charge) { lab.battery(value) }
            Action(R.string.lab_missing) { lab.battery(null, eta = -1) }
            Action(R.string.lab_pause) { lab.battery(null, charging = false) }
            Action(R.string.lab_full, status != null) { lab.battery(null, full = true) }
            Action(R.string.lab_unplug, status != null) { lab.battery(null, plugged = false) }
        }
    }
}

@Composable
private fun GlobalCard(lab: Simulation) {
    ActivityCard(R.drawable.ic_apps, stringResource(R.string.lab_scenario)) {
        Actions {
            Action(R.string.lab_multiple) {
                lab.progress(DEFAULT_PERCENT.roundToInt(), Operation.DOWNLOAD)
                lab.timer(Phase.FOCUS, DEFAULT_MINUTES.roundToInt() * MINUTE_MS)
                lab.battery(DEFAULT_WATTS.toDouble())
            }
            OutlinedButton(onClick = lab::reset) { Text(stringResource(R.string.lab_reset)) }
        }
        LabSwitch(R.string.lab_permission, lab.blocked, lab::setPermissionBlocked)
        LabSwitch(R.string.lab_promotion, lab.noPromotion, lab::setPromotionBlocked)
        Text(stringResource(R.string.lab_counts, lab.samples, lab.posts, lab.statuses.size))
        Text(stringResource(R.string.lab_flags, flag(lab.canPost), flag(lab.canPromote), flag(lab.eligible)))
    }
}

@Composable
private fun Status(status: LabStatus?) {
    Text(
        if (status == null) stringResource(R.string.lab_idle)
        else stringResource(R.string.lab_status, flag(status.posted), flag(status.promoted), flag(status.session.suppressed)),
    )
}

@Composable
private fun LabSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
    Text(label)
    Slider(value, change, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
}

@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(relatedSpacing)) { content() }
}

@Composable
private fun Action(@StringRes label: Int, enabled: Boolean = true, action: () -> Unit) {
    OutlinedButton(onClick = action, enabled = enabled) { Text(stringResource(label)) }
}

@Composable
private fun flag(value: Boolean) = stringResource(if (value) R.string.lab_yes else R.string.lab_no)

@Composable
private fun LabSwitch(@StringRes label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    val text = stringResource(label)
    Row(horizontalArrangement = Arrangement.spacedBy(relatedSpacing), verticalAlignment = Alignment.CenterVertically) {
        Switch(checked, change, Modifier.semantics { contentDescription = text })
        Text(text)
    }
}
