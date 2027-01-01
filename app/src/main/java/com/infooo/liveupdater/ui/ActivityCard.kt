package com.infooo.liveupdater.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics

/** The one activity surface used by Home, History and the Developer Lab. */
@Composable
internal fun ActivityCard(
    @DrawableRes icon: Int,
    title: String,
    onClick: (() -> Unit)? = null,
    /** Read as one item by TalkBack; off for cards that contain their own controls. */
    merge: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(spacing), verticalArrangement = Arrangement.spacedBy(relatedSpacing)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(relatedSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Decorative: the title beside it names the activity.
                Icon(painterResource(icon), null)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
    val modifier = Modifier.fillMaxWidth()
    if (onClick != null) Card(onClick = onClick, modifier = modifier, content = body)
    else Card(if (merge) modifier.semantics(mergeDescendants = true) {} else modifier, content = body)
}
