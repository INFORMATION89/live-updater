package com.infooo.liveupdater.notifications

import android.app.Notification
import android.app.PendingIntent
import android.os.BadParcelableException
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.infooo.liveupdater.LiveUpdater
import com.infooo.liveupdater.providers.progress.MAX_FIELD_LENGTH
import com.infooo.liveupdater.providers.progress.Snapshot
import com.infooo.liveupdater.ui.dismissLab
import java.security.MessageDigest
import java.util.HexFormat

private val DISMISSAL_REASONS = setOf(
    NotificationListenerService.REASON_CANCEL, NotificationListenerService.REASON_CANCEL_ALL,
    NotificationListenerService.REASON_LISTENER_CANCEL, NotificationListenerService.REASON_LISTENER_CANCEL_ALL,
)

internal data class Source(
    val key: String,
    val snapshot: Snapshot,
    val postTime: Long,
    val intent: PendingIntent?,
    val snoozed: Boolean = false,
)

class SourceListener : NotificationListenerService() {
    private val runtime get() = (application as LiveUpdater).runtime
    private var connected = false

    override fun onListenerConnected() {
        connected = true
        runtime.connect(::snapshot)
    }

    override fun onListenerDisconnected() = disconnect()

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (!connected) return
        connected = false
        runtime.disconnect()
    }

    private fun snapshot(): List<Source>? {
        if (!connected) return null
        // Null or a failed read means "unknown", never "every source disappeared".
        return try {
            // Snoozed notifications are absent from the active list but their sources still exist.
            activeNotifications?.mapNotNull(::source)?.let { active ->
                active + snoozedNotifications.orEmpty().mapNotNull(::source).map { it.copy(snoozed = true) }
            }
        } catch (_: SecurityException) {
            null
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (connected) source(sbn)?.let(runtime::sourceChanged)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        if (!connected || sbn.user != Process.myUserHandle()) return
        if (sbn.packageName == packageName) {
            // Removal by the user or another listener is a dismissal; a timeout or our own cancel is not.
            if (reason in DISMISSAL_REASONS) sbn.tag?.let(::dismissOwn)
        } else {
            runtime.sourceRemoved(digest(sbn.key), sbn.postTime, snoozed = reason == REASON_SNOOZED)
        }
    }

    private fun dismissOwn(tag: String) {
        if (!dismissLab(tag)) runtime.dismiss(tag)
    }

    private fun source(sbn: StatusBarNotification): Source? {
        if (sbn.user != Process.myUserHandle() || sbn.packageName == packageName) return null
        val notification = sbn.notification
        val extras = notification.extras
        val key = digest(sbn.key)
        val snapshot = try {
            Snapshot(
                packageName = sbn.packageName,
                title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.take(MAX_FIELD_LENGTH)?.toString().orEmpty(),
                text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.take(MAX_FIELD_LENGTH)?.toString().orEmpty(),
                subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.take(MAX_FIELD_LENGTH)?.toString().orEmpty(),
                category = notification.category,
                ongoing = sbn.isOngoing,
                native = notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0 ||
                    extras?.getBoolean(REQUEST_PROMOTION) == true,
                groupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                privateSource = notification.visibility == Notification.VISIBILITY_SECRET,
                value = extras?.takeIf { it.containsKey(Notification.EXTRA_PROGRESS) }
                    ?.getInt(Notification.EXTRA_PROGRESS, Int.MIN_VALUE),
                max = extras?.takeIf { it.containsKey(Notification.EXTRA_PROGRESS_MAX) }
                    ?.getInt(Notification.EXTRA_PROGRESS_MAX, Int.MIN_VALUE),
                indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) == true,
                countdown = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == true &&
                    extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
                whenMs = notification.`when`,
                postedAtWall = sbn.postTime,
            )
        } catch (_: BadParcelableException) {
            // Unreadable extras are missing evidence, not an instruction to hide or end.
            Snapshot(packageName = sbn.packageName, ongoing = sbn.isOngoing)
        }
        return Source(key, snapshot, sbn.postTime, notification.contentIntent)
    }

    private fun digest(key: String) =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.toByteArray()))
}
