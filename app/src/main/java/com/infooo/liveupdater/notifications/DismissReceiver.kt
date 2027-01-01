package com.infooo.liveupdater.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.infooo.liveupdater.core.timerExpired
import com.infooo.liveupdater.LiveUpdater
import com.infooo.liveupdater.ui.dismissLab

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val generation = intent.data?.schemeSpecificPart ?: return
        val runtime = (context.applicationContext as LiveUpdater).runtime
        val deadline = intent.getLongExtra(Publisher.EXTRA_DEADLINE, Long.MAX_VALUE)
        // Removal at a countdown's own deadline is Android's timeout, not a dismissal.
        if (deadline != Long.MAX_VALUE && timerExpired(deadline, SystemClock.elapsedRealtime())) {
            runtime.expireTimers()
        } else if (!dismissLab(generation)) runtime.dismiss(generation)
    }
}
