package com.infooo.liveupdater.providers.charging

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.infooo.liveupdater.core.ActivityProvider
import com.infooo.liveupdater.core.Outcome
import com.infooo.liveupdater.core.Plug
import com.infooo.liveupdater.core.ProviderEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class BatteryApi(
    private val context: Context,
    private val scope: CoroutineScope,
    private val charging: Charging,
    private val provider: ActivityProvider,
) {
    private val manager = context.getSystemService(BatteryManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var registered = false
    private var ticker: Job? = null
    private var battery: Intent? = null
    private var signature: List<Int>? = null
    var samples = 0L
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                battery = intent
                val next = listOf(
                    intent.int(BatteryManager.EXTRA_LEVEL), intent.int(BatteryManager.EXTRA_SCALE),
                    intent.int(BatteryManager.EXTRA_STATUS), intent.int(BatteryManager.EXTRA_PLUGGED),
                )
                if (signature == next) return
                signature = next
            }
            update()
        }
    }

    fun setRunning(running: Boolean) {
        if (running == registered) return
        registered = running
        if (running) {
            val actions = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            val sticky = context.registerReceiver(receiver, actions, Context.RECEIVER_NOT_EXPORTED)
            if (sticky != null) receiver.onReceive(context, sticky)
        } else {
            context.unregisterReceiver(receiver)
            ticker?.cancel()
            ticker = null
            battery = null
            signature = null
        }
    }

    /** Drops measurements when the user turns charging off; observation loss keeps them. */
    fun reset() {
        setRunning(false)
        charging.reset()
    }

    private fun update() {
        val intent = battery ?: return
        val plugged = intent.int(BatteryManager.EXTRA_PLUGGED)
        // A missing extra is not evidence of an unplug, and must not stop sampling a session.
        if (plugged == Int.MIN_VALUE) {
            charging.expire(SystemClock.elapsedRealtime())?.let(provider::emit)
            val interval = charging.interval
            if (interval == null) {
                // Nothing is tracked, so there is nothing to expire: do not poll forever.
                ticker?.cancel()
                ticker = null
            } else if (ticker?.isActive != true) {
                schedule(interval)
            }
            return
        }
        ticker?.cancel()
        ticker = null
        val plug = when (plugged) {
            0 -> null
            BatteryManager.BATTERY_PLUGGED_AC -> Plug.AC
            BatteryManager.BATTERY_PLUGGED_USB -> Plug.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> Plug.WIRELESS
            BatteryManager.BATTERY_PLUGGED_DOCK -> Plug.DOCK
            else -> Plug.OTHER
        }
        val status = intent.int(BatteryManager.EXTRA_STATUS)
        val active = plug != null && status != BatteryManager.BATTERY_STATUS_FULL
        val isCharging = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> true
            Int.MIN_VALUE, BatteryManager.BATTERY_STATUS_UNKNOWN -> null
            else -> false
        }
        val sample = Sample(
            SystemClock.elapsedRealtime(), intent.int(BatteryManager.EXTRA_LEVEL),
            intent.int(BatteryManager.EXTRA_SCALE), intent.int(BatteryManager.EXTRA_VOLTAGE),
            intent.int(BatteryManager.EXTRA_TEMPERATURE),
            if (active && isCharging == true) manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) else Int.MIN_VALUE,
            if (active && isCharging == true) manager.computeChargeTimeRemaining() else -1L,
            plug, isCharging, status == BatteryManager.BATTERY_STATUS_FULL, power.isInteractive,
        )
        if (active) samples++
        val event = charging.sample(sample)
        // Also clear a restored identity if the first sticky snapshot is already terminal.
        if (event != null) provider.emit(event)
        else if (!active) provider.emit(ProviderEvent.Ended(
            Charging.KEY, Outcome.ENDED_UNKNOWN,
        ))
        if (active) schedule(sample.interval)
    }

    private fun schedule(delayMs: Long) {
        ticker = scope.launch {
            delay(delayMs)
            ticker = null
            update()
        }
    }

    private fun Intent.int(key: String) = getIntExtra(key, Int.MIN_VALUE)
}
