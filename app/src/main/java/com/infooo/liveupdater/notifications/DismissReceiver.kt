package com.infooo.liveupdater.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.infooo.liveupdater.LiveUpdater

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val generation = intent.data?.schemeSpecificPart ?: return
        (context.applicationContext as LiveUpdater).runtime.dismiss(generation)
    }
}
