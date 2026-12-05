package com.infooo.liveupdater.data

import android.content.Context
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")
private val providers = Kind.entries.associateWith { booleanPreferencesKey(it.name) }
private val excluded = stringSetPreferencesKey("excluded")
private val detected = stringSetPreferencesKey("detected")
private val pill = stringPreferencesKey("charging_pill")
private val askedNotifications = booleanPreferencesKey("notification_prompt_seen")
private val onboarding = booleanPreferencesKey("setup_done")
private val identities = stringSetPreferencesKey("active_generations")
private const val MAX_DETECTED = 256

data class Options(
    val enabled: Set<Kind> = Kind.entries.toSet(),
    val excluded: Set<String> = emptySet(),
    val detected: Set<String> = emptySet(),
    val pill: Pill = Pill.WATTS,
    val setupDone: Boolean = false,
    val askedNotifications: Boolean = false,
)

class PreferenceStore(private val context: Context) {
    val data = context.store.data.catch { error ->
        if (error !is IOException) throw error
        emit(emptyPreferences())
    }
    val options = data.map { value ->
        Options(
            providers.filterValues { value[it] != false }.keys,
            value[excluded].orEmpty(),
            value[detected].orEmpty(),
            Pill.entries.firstOrNull { it.name == value[pill] } ?: Pill.WATTS,
            value[onboarding] == true,
            value[askedNotifications] == true,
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
        val current = it[detected].orEmpty()
        it[detected] = (packages + current + it[excluded].orEmpty()).take(MAX_DETECTED).toSet()
    }

    suspend fun setPill(value: Pill) = context.store.edit { it[pill] = value.name }
    suspend fun markNotificationPromptSeen() = context.store.edit { it[askedNotifications] = true }
    suspend fun finishSetup() = context.store.edit { it[onboarding] = true }

    fun restore(prefs: Preferences): Map<String, Identity> =
        prefs[identities].orEmpty().mapNotNull { value ->
            val parts = value.split('|')
            val started = parts.getOrNull(2)?.toLongOrNull()
            if (parts.size != 4 || started == null) null else {
                parts[0] to Identity(parts[1], started, parts[3] == "1")
            }
        }.toMap()

    suspend fun saveIdentities(records: Map<String, Identity>) = context.store.edit {
        it[identities] = records.map { (key, record) ->
            val suppressed = if (record.suppressed) 1 else 0
            "$key|${record.generation}|${record.startedWall}|$suppressed"
        }.toSet()
    }
}
