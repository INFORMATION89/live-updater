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

/** The one activity surface used by Home, History and the Developer Lab. */
@Composable
internal fun ActivityCard(
    @DrawableRes icon: Int,
    title: String,
    onClick: (() -> Unit)? = null,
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
    if (onClick == null) Card(Modifier.fillMaxWidth(), content = body)
    else Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), content = body)
}
