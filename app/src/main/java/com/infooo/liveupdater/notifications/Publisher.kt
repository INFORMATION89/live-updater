package com.infooo.liveupdater.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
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
    val paused: Boolean,
    val watts: Double?,
    val wattTextWithoutValue: String?,
)

internal class Publisher(
    private val context: Context,
    private val channel: String = CHANNEL,
    private val channelTitle: Int = R.string.active_activities,
    private val demo: Boolean = false,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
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

    fun post(session: Session, pill: Pill, force: Boolean = false, requestPromotion: Boolean = true): Boolean {
        val tag = session.generation
        val channelName = context.getString(channelTitle)
        if (lastChannelTitle != channelName) {
            manager.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            })
            lastChannelTitle = channelName
        }
        if (!canPost() || session.suppressed) return false
        val display = display(session.observation, pill)
        val previous = shown[tag]
        if (!force && previous != null && equivalent(previous, display)) return false
        val icon = when (display.readingKind) {
            Kind.CHARGING -> R.drawable.ic_battery_charging_full_filled
            Kind.PROGRESS -> R.drawable.ic_sync_filled
            Kind.TIMER -> R.drawable.ic_timer_filled
        }
        val promotion = requestPromotion && canPromote() && !display.paused
        val contentIntent = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java)
                .setData(Uri.fromParts("liveupdater", tag, null))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public = Notification.Builder(context, channel)
            .setSmallIcon(icon)
            .setContentTitle(context.getString(R.string.active_activities))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        val builder = nativeBuilder(context, channel, promotion)
            .setSmallIcon(icon)
            .setContentTitle(display.title)
            .setContentText(display.text)
            .setContentIntent(contentIntent)
            .setPublicVersion(public)
            .setShowWhen(false)
        if (!demo) {
            builder.setDeleteIntent(PendingIntent.getBroadcast(
                context, ID, Intent(context, DismissReceiver::class.java).setData(contentIntentUri(tag)),
                PendingIntent.FLAG_IMMUTABLE,
            ))
        }
        when (display.readingKind) {
            Kind.PROGRESS -> {
                if (display.progress != null) builder.setStyle(progressStyle(display.progress, 100))
                else if (!display.paused) builder.setProgress(0, 0, true)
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
        var notification = builder.build()
        structural = notification.hasPromotableCharacteristics()
        if (promotion && !promotionAvailable(manager, notification)) {
            builder.addExtras(android.os.Bundle().apply { putBoolean(REQUEST_PROMOTION, false) })
            notification = builder.build()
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

    private fun display(observation: Observation, pill: Pill): Display {
        val reading = observation.reading
        val title = when (reading) {
            is Reading.Timer -> context.getString(reading.phase.title())
            else -> context.getString(reading.kind.title())
        }
        val paused = context.getString(R.string.paused)
        val shortPercent = when (reading) {
            is Reading.Charging -> reading.percent
            is Reading.Progress -> reading.percent
            is Reading.Timer -> null
        }?.let { NumberFormat.getPercentInstance(locale()).format(it / 100.0) }
        val label = observation.label
        return when (reading) {
            is Reading.Progress -> Display(
                reading.kind, title, if (reading.paused) paused else label,
                shortPercent, reading.percent, null, reading.paused, null, null,
            )
            is Reading.Timer -> Display(
                reading.kind, title, if (reading.paused) paused else label,
                null, null, reading.deadline, reading.paused, null, null,
            )
            is Reading.Charging -> {
                val watts = reading.watts?.let { context.getString(R.string.unit_watts, number(it)) }
                val eta = reading.etaMs?.let { context.getString(R.string.minutes, ceil(it.toDouble() / MINUTE_MS).toLong()) }
                val text = if (reading.paused) paused
                else listOfNotNull(shortPercent, watts, eta).ifEmpty { listOf(context.getString(R.string.unavailable)) }
                    .joinToString(context.getString(R.string.reading_separator))
                val critical = when (pill) {
                    Pill.WATTS -> watts ?: shortPercent
                    Pill.PERCENT -> shortPercent
                    Pill.TIME -> eta ?: shortPercent
                }
                Display(reading.kind, title, text, critical, null, null, reading.paused, reading.watts, watts)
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
        fun contentIntentUri(tag: String): Uri = Uri.fromParts("liveupdater", tag, null)
    }
}

internal fun Kind.title() = when (this) {
    Kind.CHARGING -> R.string.charging
    Kind.PROGRESS -> R.string.progress
    Kind.TIMER -> R.string.timer
}

internal fun Phase.title() = when (this) {
    Phase.TIMER -> R.string.timer
    Phase.FOCUS -> R.string.focus
    Phase.BREAK -> R.string.break_time
}
