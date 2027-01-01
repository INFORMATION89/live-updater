package com.infooo.liveupdater.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.infooo.liveupdater.Access
import com.infooo.liveupdater.R

@Composable
internal fun Heading(text: String, style: TextStyle = MaterialTheme.typography.titleMedium) {
    Text(text, style = style, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun Section(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
        Heading(stringResource(title))
        Card(Modifier.fillMaxWidth(), content = content)
    }
}

/** List rows sit on their card's colour. */
@Composable
internal fun rowColors() = ListItemDefaults.colors(containerColor = CardDefaults.cardColors().containerColor)

/** The whole row is the switch, so it has one large target and one spoken label. */
@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    supporting: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    change: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = supporting?.let { { Text(it) } },
        leadingContent = icon?.let { { Icon(painterResource(it), null) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = rowColors(),
        modifier = Modifier.toggleable(checked, enabled, Role.Switch, onValueChange = change),
    )
}

internal class Permission(
    @param:StringRes val title: Int,
    @param:StringRes val status: Int,
    @param:StringRes val action: Int,
    val granted: Boolean,
    val open: () -> Unit,
    /** Optional permissions are listed in Settings but never shown as a Home attention card. */
    val required: Boolean = true,
)

internal fun permissions(
    access: Access,
    listener: () -> Unit,
    notices: () -> Unit,
    promotion: () -> Unit,
    dnd: () -> Unit,
) = listOf(
    Permission(
        R.string.listener_title,
        when {
            access.connected -> R.string.listener_connected
            access.listener -> R.string.listener_disconnected
            else -> R.string.listener_explanation
        },
        R.string.listener_settings, access.connected, listener,
    ),
    Permission(
        R.string.notifications_title,
        if (access.notifications) R.string.notifications_allowed else R.string.notifications_explanation,
        R.string.notification_settings, access.notifications, notices,
    ),
    Permission(
        R.string.live_updates_title,
        if (access.promotion) R.string.promotion_allowed else R.string.promotion_explanation,
        R.string.promotion_settings, access.promotion, promotion,
    ),
    Permission(
        R.string.dnd_title,
        if (access.dnd) R.string.dnd_granted else R.string.dnd_explanation,
        R.string.dnd_settings, access.dnd, dnd, required = false,
    ),
)

/** Every permission with its status and recovery action, for setup and Settings. */
@Composable
internal fun PermissionSection(items: List<Permission>, note: String? = null) {
    Section(R.string.permissions) {
        items.forEach { item ->
            ListItem(
                headlineContent = { Text(stringResource(item.title)) },
                supportingContent = {
                    Column {
                        Text(stringResource(item.status))
                        TextButton(item.open) { Text(stringResource(item.action)) }
                    }
                },
                colors = rowColors(),
            )
        }
        note?.let { Text(it, Modifier.padding(spacing), style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Home shows only what is missing. */
@Composable
internal fun MissingPermissionCard(item: Permission) {
    // A different container sets "needs attention" apart from an activity.
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    Card(Modifier.fillMaxWidth(), colors = colors) {
        Column(Modifier.padding(spacing), verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
            Text(
                stringResource(item.title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(item.status))
            Button(item.open) { Text(stringResource(item.action)) }
        }
    }
}
