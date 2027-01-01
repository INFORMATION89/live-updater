package com.infooo.liveupdater.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.infooo.liveupdater.R

internal val spacing = 16.dp
internal val relatedSpacing = 8.dp

@OptIn(ExperimentalTextApi::class)
private val googleSansFlex = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.google_sans_flex, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)

// The Material type scale is kept; only the family changes, for every role at once.
private val typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = googleSansFlex),
        displayMedium = displayMedium.copy(fontFamily = googleSansFlex),
        displaySmall = displaySmall.copy(fontFamily = googleSansFlex),
        headlineLarge = headlineLarge.copy(fontFamily = googleSansFlex),
        headlineMedium = headlineMedium.copy(fontFamily = googleSansFlex),
        headlineSmall = headlineSmall.copy(fontFamily = googleSansFlex),
        titleLarge = titleLarge.copy(fontFamily = googleSansFlex),
        titleMedium = titleMedium.copy(fontFamily = googleSansFlex),
        titleSmall = titleSmall.copy(fontFamily = googleSansFlex),
        bodyLarge = bodyLarge.copy(fontFamily = googleSansFlex),
        bodyMedium = bodyMedium.copy(fontFamily = googleSansFlex),
        bodySmall = bodySmall.copy(fontFamily = googleSansFlex),
        labelLarge = labelLarge.copy(fontFamily = googleSansFlex),
        labelMedium = labelMedium.copy(fontFamily = googleSansFlex),
        labelSmall = labelSmall.copy(fontFamily = googleSansFlex),
    )
}

@Composable
internal fun LiveUpdaterTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        typography = typography,
        content = content,
    )
}
