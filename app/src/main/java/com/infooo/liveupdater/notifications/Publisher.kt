package com.infooo.liveupdater.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.DrawableRes
import com.infooo.liveupdater.MainActivity
import com.infooo.liveupdater.R
import com.infooo.liveupdater.core.*
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

private const val ID = 1
private const val WATT_CHANGE = 0.5
private const val TENTHS = 10

internal data class Display(
    val readingKind: Kind,
    val title: String,
    val text: String,
    val critical: String?,
    val progress: Int?,
    val deadline: Long?,
    val watts: Double?,
    val wattTextWithoutValue: String?,
)

internal class Publisher(
    private val context: Context,
    private val channel: String = CHANNEL,
    private val channelTitle: Int = R.string.active_activities,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val timeoutMs: Long? = null,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val shown = mutableMapOf<String, Display>()
    private var lastChannelTitle: String? = null
    var posts = 0
        private set
    var structural = false
        private set

    fun matching(tag: String) = manager.activeNotifications.any { it.tag == tag }

    fun reconcile(valid: Set<String>) {
        manager.activeNotifications.filter { entry ->
            entry.notification.channelId == channel && entry.tag !in valid
        }.forEach { manager.cancel(it.tag, it.id) }
    }

    fun canPost() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

    fun canPromote() = manager.canPostPromotedNotifications()

    fun actualPromoted() = manager.activeNotifications.count {
        it.notification.channelId == channel && it.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0
    }

    fun promoted(tag: String) = manager.activeNotifications.any {
        it.tag == tag && it.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0
    }

    /** Posts a requested Live Update, or withdraws ours when only an ordinary notification is possible. */
    fun post(session: Session, pill: Pill, showPercent: Boolean = false, force: Boolean = false): Boolean {
        val tag = session.generation
        val channelName = context.getString(channelTitle)
        if (lastChannelTitle != channelName) {
            manager.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            })
            lastChannelTitle = channelName
        }
        val deadline = (session.observation.reading as? Reading.Timer)?.deadline
        val remaining = deadline?.let { it - elapsed() }
        if (!canPost() || !canPromote() || !session.presentable || (remaining != null && remaining <= 0)) {
            cancel(tag)
            return false
        }
        val display = display(session.observation, pill, showPercent)
        val previous = shown[tag]
        if (!force && previous != null && equivalent(previous, display)) return false
        val icon = session.observation.reading.icon
        val contentIntent = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java)
                .setData(Uri.fromParts("liveupdater", tag, null))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The shade shows the app's own icon beside the content; the large icon names the activity there.
        val largeIcon = Icon.createWithResource(context, largeIcon(icon))
        val public = Notification.Builder(context, channel)
            .setSmallIcon(icon)
            .setLargeIcon(largeIcon)
            .setContentTitle(context.getString(R.string.active_activities))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        val builder = nativeBuilder(context, channel, promote = true)
            .setSmallIcon(icon)
            .setLargeIcon(largeIcon)
            .setContentTitle(display.title)
            .setContentText(display.text)
            .setContentIntent(contentIntent)
            .setPublicVersion(public)
            .setShowWhen(false)
            .setDeleteIntent(PendingIntent.getBroadcast(
                context, ID, Intent(context, DismissReceiver::class.java).setData(contentIntentUri(tag)).apply {
                    // Lets the receiver tell Android's timeout removal apart from a user's dismissal.
                    if (deadline != null) putExtra(EXTRA_DEADLINE, deadline)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ))
        when (display.readingKind) {
            Kind.PROGRESS -> {
                if (display.progress != null) builder.setStyle(progressStyle(display.progress, 100))
                else builder.setProgress(0, 0, true)
            }
            Kind.TIMER -> if (display.deadline != null) {
                builder.setShowWhen(true)
                    .setWhen(System.currentTimeMillis() + (display.deadline - elapsed()).coerceAtLeast(0))
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            }
            Kind.CHARGING -> Unit
        }
        display.critical?.let(builder::setShortCriticalText)
        // Android's clock removes a finished countdown even if this process sleeps.
        listOfNotNull(timeoutMs, remaining).minOrNull()?.let(builder::setTimeoutAfter)
        val notification = builder.build()
        structural = notification.hasPromotableCharacteristics()
        if (!structural) {
            cancel(tag)
            return false
        }
        try {
            manager.notify(tag, ID, notification)
        } catch (_: SecurityException) {
            return false
        }
        shown[tag] = display
        posts++
        return true
    }

    fun cancel(tag: String) {
        shown.remove(tag)
        manager.cancel(tag, ID)
    }

    private fun display(observation: Observation, pill: Pill, showPercent: Boolean): Display {
        val reading = observation.reading
        val title = context.getString(reading.title)
        val shortPercent = when (reading) {
            is Reading.Charging -> reading.percent
            is Reading.Progress -> reading.percent
            is Reading.Timer -> null
        }?.let { NumberFormat.getPercentInstance(locale()).format(it / 100.0) }
        val label = observation.label
        return when (reading) {
            is Reading.Progress -> Display(reading.kind, title, label, shortPercent, reading.percent, null, null, null)
            is Reading.Timer -> Display(reading.kind, title, label, null, null, reading.deadline, null, null)
            is Reading.Charging -> {
                val watts = reading.watts?.let { context.getString(R.string.unit_watts, number(it)) }
                val eta = reading.etaMs?.let { context.getString(R.string.minutes, ceil(it.toDouble() / MINUTE_MS).toLong()) }
                // Android already shows the percentage while charging, so the card omits it unless chosen.
                val text = listOfNotNull(shortPercent.takeIf { showPercent }, watts, eta)
                    .ifEmpty { listOf(context.getString(R.string.power_unavailable)) }
                    .joinToString(context.getString(R.string.reading_separator))
                val critical = when (pill) {
                    Pill.WATTS -> watts ?: shortPercent
                    Pill.PERCENT -> shortPercent
                    Pill.TIME -> eta ?: shortPercent
                }
                Display(reading.kind, title, text, critical, null, null, reading.watts, watts)
            }
        }
    }

    private fun equivalent(old: Display, next: Display): Boolean {
        if (old == next) return true
        val before = old.watts ?: return false
        val after = next.watts ?: return false
        if (abs(before - after) < WATT_CHANGE) {
            return old.copy(
                watts = after,
                wattTextWithoutValue = next.wattTextWithoutValue,
                text = old.text.replace(old.wattTextWithoutValue.orEmpty(), next.wattTextWithoutValue.orEmpty()),
                critical = if (old.critical == old.wattTextWithoutValue) next.wattTextWithoutValue else old.critical,
            ) == next
        }
        return false
    }

    private fun locale(): Locale = context.resources.configuration.locales[0]
    private fun number(value: Double): String = NumberFormat.getNumberInstance(locale()).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(round(value * TENTHS) / TENTHS)

    companion object {
        private const val CHANNEL = "activities"
        const val EXTRA_DEADLINE = "deadline"
        fun contentIntentUri(tag: String): Uri = Uri.fromParts("liveupdater", tag, null)
    }
}

internal fun activityTitle(kind: Kind, variant: Variant?) = when (variant) {
    Variant.FOCUS -> R.string.focus
    Variant.BREAK -> R.string.break_time
    else -> kind.title()
}

internal fun Kind.title() = when (this) {
    Kind.CHARGING -> R.string.charging
    Kind.PROGRESS -> R.string.progress
    Kind.TIMER -> R.string.timer
}

/** Shared by notifications and in-app surfaces. */
@DrawableRes
internal fun activityIcon(kind: Kind, variant: Variant? = null) = when (variant) {
    Variant.DOWNLOAD -> R.drawable.ic_download_filled
    Variant.UPLOAD -> R.drawable.ic_upload_filled
    Variant.BREAK -> R.drawable.ic_coffee_filled
    Variant.FOCUS -> R.drawable.ic_timer_filled
    null -> when (kind) {
        Kind.CHARGING -> R.drawable.ic_battery_charging_full_filled
        Kind.PROGRESS -> R.drawable.ic_sync_filled
        Kind.TIMER -> R.drawable.ic_timer_filled
    }
}

/** The same symbol with a margin, because Android fills a fixed area with the large icon. */
@DrawableRes
private fun largeIcon(@DrawableRes icon: Int) = when (icon) {
    R.drawable.ic_download_filled -> R.drawable.large_download
    R.drawable.ic_upload_filled -> R.drawable.large_upload
    R.drawable.ic_coffee_filled -> R.drawable.large_coffee
    R.drawable.ic_timer_filled -> R.drawable.large_timer
    R.drawable.ic_battery_charging_full_filled -> R.drawable.large_battery_charging_full
    else -> R.drawable.large_sync
}

internal val Reading.icon get() = activityIcon(kind, variant)

internal val Reading.title get() = activityTitle(kind, variant)
