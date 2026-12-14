package com.infooo.liveupdater.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.infooo.liveupdater.LiveUpdater
import com.infooo.liveupdater.ui.dismissLab

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val generation = intent.data?.schemeSpecificPart ?: return
        if (!dismissLab(generation)) (context.applicationContext as LiveUpdater).runtime.dismiss(generation)
    }
}
