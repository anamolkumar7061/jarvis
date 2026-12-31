package com.jarvis.assistant.hud

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.jarvisHudDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_hud_prefs")

data class HudPrefsSnapshot(
    val personalityMode: PersonalityMode = PersonalityMode.JARVIS,
    val listeningMode: ListeningMode = ListeningMode.SHAKE,
    val hideRecentsSecure: Boolean = false,
    val autoClearClipboard: Boolean = true,
    val overlayEnabled: Boolean = false,
    val offlineFirst: Boolean = true,
    val languageTag: String = "en-IN",
)

/**
 * Reactive DataStore Preferences store for J.A.R.V.I.S HUD personality mode,
 * listening mode, overlay state, and privacy-by-design toggles.
 */
class HudPreferences(private val context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val PERSONALITY = stringPreferencesKey("personality_mode")
        val LISTENING = stringPreferencesKey("listening_mode")
        val HIDE_RECENTS_SECURE = booleanPreferencesKey("hide_recents_secure")
        val AUTO_CLEAR_CLIPBOARD = booleanPreferencesKey("auto_clear_clipboard")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val OFFLINE_FIRST = booleanPreferencesKey("offline_first")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }

    val snapshot: Flow<HudPrefsSnapshot> = appContext.jarvisHudDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { p ->
            HudPrefsSnapshot(
                personalityMode = PersonalityMode.fromId(p[Keys.PERSONALITY]),
                listeningMode = ListeningMode.fromId(p[Keys.LISTENING]),
                hideRecentsSecure = p[Keys.HIDE_RECENTS_SECURE] ?: false,
                autoClearClipboard = p[Keys.AUTO_CLEAR_CLIPBOARD] ?: true,
                overlayEnabled = p[Keys.OVERLAY_ENABLED] ?: false,
                offlineFirst = p[Keys.OFFLINE_FIRST] ?: true,
                languageTag = p[Keys.LANGUAGE_TAG] ?: "en-IN",
            )
        }

    suspend fun setPersonalityMode(mode: PersonalityMode) {
        appContext.jarvisHudDataStore.edit { it[Keys.PERSONALITY] = mode.id }
    }

    suspend fun setListeningMode(mode: ListeningMode) {
        appContext.jarvisHudDataStore.edit { it[Keys.LISTENING] = mode.id }
    }

    suspend fun setHideRecentsSecure(enabled: Boolean) {
        appContext.jarvisHudDataStore.edit { it[Keys.HIDE_RECENTS_SECURE] = enabled }
    }

    suspend fun setAutoClearClipboard(enabled: Boolean) {
        appContext.jarvisHudDataStore.edit { it[Keys.AUTO_CLEAR_CLIPBOARD] = enabled }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        appContext.jarvisHudDataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setOfflineFirst(enabled: Boolean) {
        appContext.jarvisHudDataStore.edit { it[Keys.OFFLINE_FIRST] = enabled }
    }

    suspend fun setLanguageTag(tag: String) {
        appContext.jarvisHudDataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    suspend fun clearAll() {
        appContext.jarvisHudDataStore.edit { it.clear() }
    }
}
