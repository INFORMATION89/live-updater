package com.infooo.liveupdater.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle

internal fun nativeBuilder(context: Context, channel: String, promote: Boolean): Notification.Builder =
    Notification.Builder(context, channel)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .addExtras(Bundle().apply {
            putBoolean(REQUEST_PROMOTION, promote)
        })

internal fun promotionAvailable(manager: NotificationManager, notification: Notification): Boolean =
    manager.canPostPromotedNotifications() && notification.hasPromotableCharacteristics()

internal fun progressStyle(progress: Int, max: Int): Notification.ProgressStyle =
    Notification.ProgressStyle().addProgressSegment(Notification.ProgressStyle.Segment(max))
        .setProgress(progress)

// Public AndroidX-documented extras key, also used by the native API 36 service.
internal const val REQUEST_PROMOTION = "android.requestPromotedOngoing"
