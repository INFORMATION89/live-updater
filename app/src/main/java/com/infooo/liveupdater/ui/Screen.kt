package com.infooo.liveupdater.ui

import android.content.pm.PackageManager
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infooo.liveupdater.R
import com.infooo.liveupdater.Runtime
import com.infooo.liveupdater.core.*
import com.infooo.liveupdater.data.Options
import com.infooo.liveupdater.notifications.activityIcon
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
    dndSettings: () -> Unit,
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
    val permissions = permissions(access, listenerSettings, notificationSettings, promotionSettings, dndSettings)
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
                // Each screen keeps its own scroll position instead of inheriting the previous one.
                key(tab, apps, lab) {
                    LazyColumn(
                        Modifier.width(width).fillMaxHeight(),
                        state = rememberLazyListState(),
                        contentPadding = PaddingValues(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                    ) {
                        if (!ready) {
                            item {
                                if (storageIssue) Text(stringResource(R.string.settings_unreadable), color = MaterialTheme.colorScheme.error)
                                else CircularProgressIndicator()
                            }
                        } else if (!options.setupDone) {
                            if (storageIssue) item { Text(stringResource(R.string.storage_issue), color = MaterialTheme.colorScheme.error) }
                            item { Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyLarge) }
                            item { PermissionSection(permissions.filter { it.required }) }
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
                                    item {
                                    Heading(stringResource(R.string.active_activities), MaterialTheme.typography.titleLarge)
                                }
                                    if (sessions.isEmpty()) item { Text(stringResource(R.string.no_activities)) }
                                    items(sessions.values.toList(), key = { it.generation }) { session ->
                                        val observation = session.observation
                                        ActivityCard(
                                            observation.reading.icon,
                                            stringResource(observation.reading.title),
                                            onClick = { detail = session.generation },
                                        ) {
                                            if (observation.reading.kind != Kind.CHARGING) Text(observation.label)
                                            ReadingContent(observation.reading, stale = session.lostAt != null,
                                                showPercent = options.cardPercent)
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
                                    items(permissions.filter { !it.granted && it.required }, key = { it.title }) {
                                        MissingPermissionCard(it)
                                    }
                                }
                                Tab.HISTORY -> {
                                    item {
                                        TextButton(onClick = { clear = true }) { Text(stringResource(R.string.clear_history)) }
                                    }
                                    item { Text(stringResource(R.string.history_retention)) }
                                    if (history.isEmpty()) item { Text(stringResource(R.string.no_history)) }
                                    historyDays(history)
                                }
                                Tab.SETTINGS -> {
                                    item("activities") {
                                        Section(R.string.activities_section) {
                                            Kind.entries.forEach { kind ->
                                                SwitchRow(stringResource(kind.title()), kind in options.enabled,
                                                    icon = activityIcon(kind)) { runtime.save { setProvider(kind, it) } }
                                            }
                                        }
                                    }
                                    item("charging") {
                                        Section(R.string.charging) {
                                            PillOptions(options.pill) { runtime.save { setPill(it) } }
                                            SwitchRow(stringResource(R.string.card_percent), options.cardPercent,
                                                supporting = stringResource(R.string.card_percent_support)) {
                                                runtime.save { setCardPercent(it) }
                                            }
                                        }
                                    }
                                    item("apps") {
                                        Section(R.string.apps_section) {
                                            ListItem(
                                                headlineContent = { Text(stringResource(R.string.detected_apps)) },
                                                supportingContent = {
                                                    Text(stringResource(R.string.apps_summary, options.detected.size,
                                                        options.excluded.size))
                                                },
                                                leadingContent = { Icon(painterResource(R.drawable.ic_apps), null) },
                                                colors = rowColors(),
                                                modifier = Modifier.clickable(role = Role.Button) { apps = true },
                                            )
                                        }
                                    }
                                    item("permissions") {
                                        PermissionSection(permissions, stringResource(R.string.charging_recovery))
                                    }
                                    item { Text(stringResource(R.string.privacy_help)) }
                                    item { LabEntry { lab = true } }
                                }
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
                icon = observation?.let { { Icon(painterResource(it.reading.icon), null) } },
                title = { Text(stringResource(observation?.reading?.title ?: R.string.active_activities)) },
                text = {
                    if (observation == null) Text(stringResource(R.string.no_activities))
                    else Column(verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
                        Text(observation.label)
                        ReadingContent(observation.reading, detailed = true,
                            stale = sessions.values.any { it.generation == tag && it.lostAt != null })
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
        val tracked = packageName !in options.excluded
        ListItem(
            headlineContent = { Text(label) },
            supportingContent = { Text(packageName) },
            modifier = Modifier.toggleable(tracked, role = Role.Switch) {
                runtime.save { setExcluded(packageName, !it) }
            },
            leadingContent = {
                if (icon == null) Icon(painterResource(R.drawable.ic_apps), null)
                else AndroidView(factory = { ctx -> ImageView(ctx).apply { setImageDrawable(icon) } },
                    modifier = Modifier.size(identitySize))
            },
            trailingContent = { Switch(checked = tracked, onCheckedChange = null) },
        )
    }
    item {
        Card(Modifier.fillMaxWidth()) {
            SwitchRow(stringResource(R.string.dismiss_sources), false,
                supporting = stringResource(R.string.dismiss_explanation), enabled = false) {}
        }
    }
}

@Composable
private fun PillOptions(selected: Pill, change: (Pill) -> Unit) {
    Column {
        Text(stringResource(R.string.pill), Modifier.padding(spacing).semantics { heading() },
            style = MaterialTheme.typography.titleSmall)
        Pill.entries.forEach { pill ->
            val label = stringResource(when (pill) {
                Pill.WATTS -> R.string.watts
                Pill.PERCENT -> R.string.percent
                Pill.TIME -> R.string.time_remaining
            })
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { RadioButton(pill == selected, onClick = null) },
                colors = rowColors(),
                modifier = Modifier.selectable(pill == selected, role = Role.RadioButton, onClick = { change(pill) }),
            )
        }
    }
}

@Composable
private fun ReadingContent(
    reading: Reading,
    detailed: Boolean = false,
    stale: Boolean = false,
    showPercent: Boolean = false,
) {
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
            if (deadline != null) {
                val color = MaterialTheme.colorScheme.onSurface.toArgb()
                val size = MaterialTheme.typography.headlineMedium.fontSize.value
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
        is Reading.Charging -> ChargingContent(reading, detailed, stale, showPercent)
    }
}

/** Net power is the headline; an old or missing measurement is never shown as current. */
@Composable
private fun ChargingContent(reading: Reading.Charging, detailed: Boolean, stale: Boolean, showPercent: Boolean) {
    val watts = reading.watts.takeUnless { stale }
    val minutes = reading.etaMs.takeUnless { stale }?.let { (it + MINUTE_MS - 1) / MINUTE_MS }
    Text(
        watts?.let { stringResource(R.string.unit_watts, power(it)) } ?: stringResource(R.string.power_unavailable),
        style = MaterialTheme.typography.headlineMedium,
    )
    val before = listOfNotNull(
        watts?.let { stringResource(R.string.net_power) },
        reading.percent?.takeIf { showPercent && !detailed }?.let { percentText(it) },
    )
    val line = before + listOfNotNull(
        minutes?.let { stringResource(if (before.isEmpty()) R.string.full_in_only else R.string.full_in, it) },
    )
    if (line.isNotEmpty()) Text(line.joinToString(stringResource(R.string.reading_separator)))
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

@Composable
private fun percentText(value: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getPercentInstance(locale).format(value / 100.0)
}

@Composable
private fun power(value: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(value)
}

@Composable
private fun number(value: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)
}
