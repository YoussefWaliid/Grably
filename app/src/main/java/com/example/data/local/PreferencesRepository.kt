package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.AppThemeMode
import com.example.data.model.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.veloDataStore: DataStore<Preferences> by preferencesDataStore(name = "velo_prefs")

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_KIND = stringPreferencesKey("default_kind")
        val PREFERRED_VIDEO_HEIGHT = intPreferencesKey("preferred_video_height")
        val PREFERRED_AUDIO_FORMAT = stringPreferencesKey("preferred_audio_format")
        val PREFERRED_AUDIO_BITRATE = intPreferencesKey("preferred_audio_bitrate")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val CLIPBOARD_AUTO_DETECT = booleanPreferencesKey("clipboard_auto_detect")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
    }

    val preferencesFlow: Flow<AppPreferences> = context.veloDataStore.data.map { prefs ->
        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { AppThemeMode.valueOf(it) }.getOrNull()
            } ?: AppThemeMode.DARK,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            defaultKind = prefs[Keys.DEFAULT_KIND]?.let {
                runCatching { MediaKind.valueOf(it) }.getOrNull()
            } ?: MediaKind.VIDEO,
            preferredVideoHeight = prefs[Keys.PREFERRED_VIDEO_HEIGHT] ?: 720,
            preferredAudioFormat = prefs[Keys.PREFERRED_AUDIO_FORMAT] ?: "mp3",
            preferredAudioBitrate = prefs[Keys.PREFERRED_AUDIO_BITRATE] ?: 192,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            clipboardAutoDetect = prefs[Keys.CLIPBOARD_AUTO_DETECT] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.veloDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.veloDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setDefaultKind(kind: MediaKind) {
        context.veloDataStore.edit { it[Keys.DEFAULT_KIND] = kind.name }
    }

    suspend fun setPreferredVideoHeight(height: Int) {
        context.veloDataStore.edit { it[Keys.PREFERRED_VIDEO_HEIGHT] = height }
    }

    suspend fun setPreferredAudioFormat(format: String) {
        context.veloDataStore.edit { it[Keys.PREFERRED_AUDIO_FORMAT] = format }
    }

    suspend fun setPreferredAudioBitrate(bitrate: Int) {
        context.veloDataStore.edit { it[Keys.PREFERRED_AUDIO_BITRATE] = bitrate }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.veloDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setClipboardAutoDetect(enabled: Boolean) {
        context.veloDataStore.edit { it[Keys.CLIPBOARD_AUTO_DETECT] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.veloDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }
}
