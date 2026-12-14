package com.infooo.liveupdater.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import com.infooo.liveupdater.R

internal const val LAB_TAG_PREFIX = "lab-"

internal fun labTitle() = R.string.settings

@Composable
internal fun LabEntry(open: () -> Unit) = Unit

internal fun LazyListScope.labContent(close: () -> Unit) = Unit

internal fun cleanupLab(context: android.content.Context) = Unit

internal fun dismissLab(tag: String) = false
