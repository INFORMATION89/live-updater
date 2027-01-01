package com.infooo.liveupdater.data

import android.content.Context
import android.provider.Settings
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.infooo.liveupdater.core.Identity
import com.infooo.liveupdater.core.Kind
import com.infooo.liveupdater.core.Pill
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

private val Context.store by preferencesDataStore(
    "settings",
    // An unreadable file falls back to "setup not done", which stops processing until consent is given again.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
private val cardPercent = booleanPreferencesKey("card_percent")
private val boot = intPreferencesKey("identity_boot")
private const val READ_RETRIES = 3L
private const val READ_RETRY_MS = 500L
private val providers = Kind.entries.associateWith { booleanPreferencesKey(it.name) }
private val excluded = stringSetPreferencesKey("excluded")
private val detected = stringSetPreferencesKey("detected")
private val pill = stringPreferencesKey("charging_pill")
private val askedNotifications = booleanPreferencesKey("notification_prompt_seen")
private val onboarding = booleanPreferencesKey("setup_done")
private val identities = stringSetPreferencesKey("active_generations")
private const val MAX_DETECTED = 256

/**
 * Keeps [excluded] packages in the detected list even when the cap is reached: they are the only
 * rows the user can act on to undo an exclusion. The rest keeps the newest first.
 */
internal fun mergeDetected(
    recent: Set<String>,
    current: Set<String>,
    excluded: Set<String>,
    max: Int,
): Set<String> {
    val room = (max - excluded.size).coerceAtLeast(0)
    return excluded + (recent + current - excluded).take(room)
}

data class Options(
    val enabled: Set<Kind> = Kind.entries.toSet(),
    val excluded: Set<String> = emptySet(),
    val detected: Set<String> = emptySet(),
    val pill: Pill = Pill.WATTS,
    val setupDone: Boolean = false,
    val askedNotifications: Boolean = false,
    val cardPercent: Boolean = false,
)

class PreferenceStore(private val context: Context) {
    // A read failure is never replaced with defaults: that would reset choices and consent.
    val data = context.store.data.retryWhen { error, attempt ->
        (error is IOException && attempt < READ_RETRIES).also { if (it) delay(READ_RETRY_MS) }
    }
    val options = data.map { value ->
        Options(
            providers.filterValues { value[it] != false }.keys,
            value[excluded].orEmpty(),
            value[detected].orEmpty(),
            Pill.entries.firstOrNull { it.name == value[pill] } ?: Pill.WATTS,
            value[onboarding] == true,
            value[askedNotifications] == true,
            value[cardPercent] == true,
        )
    }

    suspend fun setProvider(kind: Kind, enabled: Boolean) = context.store.edit {
        it[providers.getValue(kind)] = enabled
    }

    suspend fun setExcluded(packageName: String, enabled: Boolean) = context.store.edit {
        val current = it[excluded].orEmpty()
        it[excluded] = if (enabled) current + packageName else current - packageName
    }

    suspend fun detect(packages: Set<String>) = context.store.edit {
        it[detected] = mergeDetected(packages, it[detected].orEmpty(), it[excluded].orEmpty(), MAX_DETECTED)
    }

    suspend fun setCardPercent(value: Boolean) = context.store.edit { it[cardPercent] = value }
    suspend fun setPill(value: Pill) = context.store.edit { it[pill] = value.name }
    suspend fun markNotificationPromptSeen() = context.store.edit { it[askedNotifications] = true }
    suspend fun finishSetup() = context.store.edit { it[onboarding] = true }

    /** Identities from before a reboot describe notifications that no longer exist. */
    fun restore(prefs: Preferences): Map<String, Identity> =
        if (prefs[boot] != bootCount()) emptyMap() else prefs[identities].orEmpty().mapNotNull { value ->
            val parts = value.split('|')
            val started = parts.getOrNull(2)?.toLongOrNull()
            if (parts.size != 4 || started == null) null else {
                parts[0] to Identity(parts[1], started, parts[3] == "1")
            }
        }.toMap()

    suspend fun saveIdentities(records: Map<String, Identity>) = context.store.edit {
        it[boot] = bootCount()
        it[identities] = records.map { (key, record) ->
            val suppressed = if (record.suppressed) 1 else 0
            "$key|${record.generation}|${record.startedWall}|$suppressed"
        }.toSet()
    }

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}
