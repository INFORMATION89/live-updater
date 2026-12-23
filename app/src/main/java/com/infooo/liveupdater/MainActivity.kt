package com.infooo.liveupdater

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.infooo.liveupdater.ui.LiveUpdaterScreen

class MainActivity : ComponentActivity() {
    private val runtime get() = (application as LiveUpdater).runtime
    private var destination by mutableStateOf<String?>(null)
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        runtime.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) accept(intent)
        setContent {
            LiveUpdaterScreen(
                runtime = runtime,
                destination = destination,
                consumed = { destination = null },
                listenerSettings = { openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                notificationSettings = {
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) ||
                            !runtime.options.value.askedNotifications)
                    ) {
                        runtime.save { markNotificationPromptSeen() }
                        requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                },
                promotionSettings = { openSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS) },
                dndSettings = { openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        runtime.setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        runtime.refresh()
    }

    override fun onStop() {
        runtime.setForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        accept(intent)
    }

    private fun accept(intent: Intent) {
        if (intent.data?.scheme == "liveupdater") destination = intent.data?.schemeSpecificPart
    }

    private fun openSettings(action: String) {
        val specific = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(specific)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            } catch (_: ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }
}
