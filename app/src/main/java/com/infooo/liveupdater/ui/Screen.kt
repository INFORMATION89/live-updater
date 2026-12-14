package com.infooo.liveupdater.ui

import android.content.pm.PackageManager
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infooo.liveupdater.Access
import com.infooo.liveupdater.R
import com.infooo.liveupdater.Runtime
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.HistoryEntry
import com.infooo.liveupdater.data.Options
import com.infooo.liveupdater.notifications.icon
import com.infooo.liveupdater.notifications.title
import java.text.NumberFormat

private val identitySize = 32.dp
private val contentWidth = 720.dp

private enum class Tab(@param:StringRes val title: Int, @param:DrawableRes val icon: Int, @param:DrawableRes val filled: Int) {
    HOME(R.string.home, R.drawable.ic_home, R.drawable.ic_home_filled),
    HISTORY(R.string.history, R.drawable.ic_history, R.drawable.ic_history_filled),
    SETTINGS(R.string.settings, R.drawable.ic_settings, R.drawable.ic_settings_filled),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveUpdaterScreen(
    runtime: Runtime,
    destination: String?,
    consumed: () -> Unit,
    listenerSettings: () -> Unit,
    notificationSettings: () -> Unit,
    promotionSettings: () -> Unit,
) {
    val context = LocalContext.current
    val ready by runtime.ready.collectAsStateWithLifecycle()
    val options by runtime.options.collectAsStateWithLifecycle()
    val access by runtime.access.collectAsStateWithLifecycle()
    val sessions by runtime.sessions.collectAsStateWithLifecycle()
    val storageIssue by runtime.storageIssue.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var clear by rememberSaveable { mutableStateOf(false) }
    var apps by rememberSaveable { mutableStateOf(false) }
    var lab by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready, destination) {
        if (ready && destination != null) {
            if (destination.startsWith(LAB_TAG_PREFIX)) {
                lab = true
            } else if (!runtime.launchSource(destination)) {
                tab = Tab.HOME
                detail = destination
            }
            consumed()
        }
    }
    LaunchedEffect(tab) { if (tab == Tab.HISTORY) runtime.pruneHistory() }
    val history = if (tab == Tab.HISTORY) runtime.history.collectAsStateWithLifecycle(emptyList()).value else emptyList()
    BackHandler(apps || lab) { apps = false; lab = false }
    LiveUpdaterTheme {
        Scaffold(
            topBar = {
                TopAppBar(title = {
                    Text(stringResource(when {
                        !options.setupDone -> R.string.app_name
                        lab -> labTitle()
                        apps -> R.string.detected_apps
                        else -> tab.title
                    }))
                })
            },
            bottomBar = {
                if (ready && options.setupDone && !apps && !lab) {
                    NavigationBar {
                        Tab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = { Icon(painterResource(if (tab == item) item.filled else item.icon), null) },
                                label = { Text(stringResource(item.title)) },
                            )
                        }
                    }
                }
            },
        ) { insets ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                val width = minOf(maxWidth, contentWidth)
                LazyColumn(
                    Modifier.width(width).fillMaxHeight(),
                    contentPadding = PaddingValues(spacing),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    if (!ready) {
                        item {
                            if (storageIssue) Text(stringResource(R.string.settings_unreadable), color = MaterialTheme.colorScheme.error)
                            else CircularProgressIndicator()
                        }
                    } else if (!options.setupDone) {
                        item { Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyLarge) }
                        permissions(access, listenerSettings, notificationSettings, promotionSettings)
                        item {
                            Button(onClick = { runtime.save { finishSetup() } }) { Text(stringResource(R.string.continue_setup)) }
                        }
                    } else if (lab) {
                        labContent { lab = false }
                    } else if (apps) {
                        item { TextButton(onClick = { apps = false }) { Text(stringResource(R.string.back)) } }
                        appPreferences(runtime, options)
                    } else {
                        if (storageIssue) item { Text(stringResource(R.string.storage_issue), color = MaterialTheme.colorScheme.error) }
                        when (tab) {
                            Tab.HOME -> {
                                item { Text(stringResource(R.string.active_activities), style = MaterialTheme.typography.titleLarge) }
                                if (sessions.isEmpty()) item { Text(stringResource(R.string.no_activities)) }
                                items(sessions.values.toList(), key = { it.generation }) { session ->
                                    val observation = session.observation
                                    ActivityCard(
                                        observation.reading.icon(),
                                        stringResource(observation.reading.kind.title()),
                                        onClick = { detail = session.generation },
                                    ) {
                                        if (observation.reading.kind != Kind.CHARGING) Text(observation.label)
                                        ReadingContent(observation.reading)
                                        // Say why there is no Live Update; never imply that Android shows one.
                                        when {
                                            session.suppressed -> Text(stringResource(R.string.dismissed))
                                            session.lostAt != null -> Text(stringResource(R.string.waiting_observation))
                                            session.held -> Text(stringResource(R.string.waiting_source))
                                            !access.notifications || !access.promotion ->
                                                Text(stringResource(R.string.dashboard_only))
                                        }
                                    }
                                }
                                permissions(access, listenerSettings, notificationSettings, promotionSettings)
                            }
                            Tab.HISTORY -> {
                                item {
                                    TextButton(onClick = { clear = true }) { Text(stringResource(R.string.clear_history)) }
                                }
                                item { Text(stringResource(R.string.history_retention)) }
                                if (history.isEmpty()) item { Text(stringResource(R.string.no_history)) }
                                items(history, key = { it.generation }) { HistoryRow(it) }
                            }
                            Tab.SETTINGS -> {
                                items(Kind.entries, key = { it.name }) { kind ->
                                    SettingSwitch(stringResource(kind.title()), kind in options.enabled) {
                                        runtime.save { setProvider(kind, it) }
                                    }
                                }
                                item { PillOptions(options.pill) { runtime.save { setPill(it) } } }
                                item {
                                    SettingSwitch(stringResource(R.string.card_percent), options.cardPercent) {
                                        runtime.save { setCardPercent(it) }
                                    }
                                }
                                item {
                                    OutlinedButton(onClick = { apps = true }) { Text(stringResource(R.string.detected_apps)) }
                                }
                                permissions(access, listenerSettings, notificationSettings, promotionSettings)
                                item { Text(stringResource(R.string.privacy_help)) }
                                item { LabEntry { lab = true } }
                            }
                        }
                    }
                }
            }
        }
        if (clear) {
            AlertDialog(
                onDismissRequest = { clear = false },
                title = { Text(stringResource(R.string.clear_history)) },
                text = { Text(stringResource(R.string.clear_confirm)) },
                confirmButton = {
                    TextButton(onClick = { runtime.clearHistory(); clear = false }) { Text(stringResource(R.string.clear_history)) }
                },
                dismissButton = { TextButton(onClick = { clear = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        detail?.let { tag ->
            var sourceUnavailable by remember(tag) { mutableStateOf(false) }
            val observation = sessions.values.firstOrNull { it.generation == tag }?.observation
            AlertDialog(
                onDismissRequest = { detail = null },
                title = { Text(stringResource(observation?.reading?.kind?.title() ?: R.string.active_activities)) },
                text = {
                    if (observation == null) Text(stringResource(R.string.no_activities))
                    else Column(verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
                        Text(observation.label)
                        ReadingContent(observation.reading, detailed = true)
                        if (sourceUnavailable) Text(stringResource(R.string.source_unavailable))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { detail = null }) { Text(stringResource(R.string.close)) }
                },
                dismissButton = if (observation != null && observation.reading.kind != Kind.CHARGING) {
                    { TextButton(onClick = { if (runtime.launchSource(tag)) detail = null else sourceUnavailable = true }) { Text(stringResource(R.string.open_source)) } }
                } else null,
            )
        }
    }
}

private fun LazyListScope.permissions(access: Access, listener: () -> Unit, notices: () -> Unit, promotion: () -> Unit) {
    item("permissions") {
        Column(verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
            Text(stringResource(R.string.permissions), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(when {
                access.connected -> R.string.listener_connected
                access.listener -> R.string.listener_disconnected
                else -> R.string.listener_explanation
            }))
            OutlinedButton(listener) { Text(stringResource(R.string.listener_settings)) }
            Text(stringResource(if (access.notifications) R.string.notifications_allowed else R.string.notifications_explanation))
            OutlinedButton(notices) { Text(stringResource(R.string.notification_settings)) }
            Text(stringResource(if (access.promotion) R.string.promotion_allowed else R.string.promotion_explanation))
            OutlinedButton(promotion) { Text(stringResource(R.string.promotion_settings)) }
            Text(stringResource(R.string.charging_recovery))
        }
    }
}

private fun LazyListScope.appPreferences(runtime: Runtime, options: Options) {
    if (options.detected.isEmpty()) item { Text(stringResource(R.string.no_detected)) }
    items(options.detected.sorted(), key = { it }) { packageName ->
        val context = LocalContext.current
        val label = remember(packageName) { runtime.label(packageName) }
        val icon = remember(packageName) {
            try {
                context.packageManager.getApplicationIcon(packageName)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
        ListItem(
            headlineContent = { Text(label) },
            supportingContent = { Text(packageName) },
            leadingContent = {
                if (icon == null) Icon(painterResource(R.drawable.ic_apps), null)
                else AndroidView(factory = { ctx -> ImageView(ctx).apply { setImageDrawable(icon) } },
                    modifier = Modifier.size(identitySize))
            },
            trailingContent = {
                Switch(
                    checked = packageName !in options.excluded,
                    onCheckedChange = { runtime.save { setExcluded(packageName, !it) } },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            },
        )
    }
    item {
        SettingSwitch(stringResource(R.string.dismiss_sources), false, enabled = false) {}
        Text(stringResource(R.string.dismiss_explanation))
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    ListItem(headlineContent = { Text(label) }, trailingContent = {
        Switch(checked = checked, onCheckedChange = change, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
    })
}

@Composable
private fun PillOptions(selected: Pill, change: (Pill) -> Unit) {
    Column {
        Text(stringResource(R.string.pill), style = MaterialTheme.typography.titleMedium)
        Pill.entries.forEach { pill ->
            val label = stringResource(when (pill) {
                Pill.WATTS -> R.string.watts
                Pill.PERCENT -> R.string.percent
                Pill.TIME -> R.string.time_remaining
            })
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { RadioButton(pill == selected, onClick = null) },
                modifier = Modifier.selectable(pill == selected, role = Role.RadioButton, onClick = { change(pill) }),
            )
        }
    }
}

@Composable
private fun ReadingContent(reading: Reading, detailed: Boolean = false) {
    if (reading.paused) Text(stringResource(R.string.paused))
    when (reading) {
        is Reading.Progress -> {
            val percent = reading.percent
            if (percent != null) {
                Text(percentText(percent))
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
            } else if (!reading.paused) {
                Text(stringResource(R.string.progress_unavailable))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        is Reading.Timer -> {
            val deadline = reading.deadline
            Text(stringResource(reading.phase.title()))
            if (deadline != null) {
                val color = MaterialTheme.colorScheme.onSurface.toArgb()
                val size = MaterialTheme.typography.bodyLarge.fontSize.value
                AndroidView(
                    factory = { ctx ->
                        android.widget.Chronometer(ctx).apply {
                            isCountDown = true
                            typeface = ctx.resources.getFont(R.font.google_sans_flex)
                            fontVariationSettings = "'wght' 400"
                        }
                    },
                    update = {
                        it.base = deadline
                        it.setTextColor(color)
                        it.textSize = size
                        it.start()
                    },
                    onRelease = { it.stop() },
                )
            }
        }
        is Reading.Charging -> {
            Text(reading.watts?.let { stringResource(R.string.unit_watts, number(it)) } ?: stringResource(R.string.power_unavailable))
            reading.etaMs?.let { Text(stringResource(R.string.eta_reading, (it + MINUTE_MS - 1) / MINUTE_MS)) }
            if (detailed) {
                reading.percent?.let { Text(percentText(it)) }
                Text(stringResource(when (reading.plug) {
                    Plug.AC -> R.string.plug_ac
                    Plug.USB -> R.string.plug_usb
                    Plug.WIRELESS -> R.string.plug_wireless
                    Plug.DOCK -> R.string.plug_dock
                    Plug.OTHER -> R.string.plug_other
                }))
                reading.voltageMv?.let { Text(stringResource(R.string.unit_volts, number(it / 1000.0))) }
                reading.temperatureTenths?.let { Text(stringResource(R.string.unit_temperature, number(it / 10.0))) }
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: HistoryEntry) {
    val kind = Kind.entries.first { it.name == entry.kind }
    val outcome = when (Outcome.entries.first { it.name == entry.outcome }) {
        Outcome.COMPLETED -> R.string.completed
        Outcome.CANCELED -> R.string.canceled
        Outcome.ENDED_UNKNOWN -> R.string.unknown
    }
    ActivityCard(kind.icon(), stringResource(kind.title())) {
        Text(entry.appLabel)
        Text(stringResource(outcome))
        Text(durationText(entry.durationMs))
        entry.averageWatts?.let { Text(stringResource(R.string.average, number(it))) }
        entry.peakWatts?.let { Text(stringResource(R.string.peak, number(it))) }
    }
}

@Composable
private fun durationText(durationMs: Long): String =
    formatDuration(durationMs, LocalConfiguration.current.locales[0])

@Composable
private fun percentText(value: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getPercentInstance(locale).format(value / 100.0)
}

@Composable
private fun number(value: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)
}
