package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppBackgroundMode
import com.example.data.model.AppPreferences
import com.example.data.model.AppThemeMode
import com.example.data.model.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.veloDataStore: DataStore<Preferences> by preferencesDataStore(name = "velo_prefs")

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BACKGROUND_MODE = stringPreferencesKey("background_mode")
        val ACCENT_COLOR_ID = intPreferencesKey("accent_color_id")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_KIND = stringPreferencesKey("default_kind")
        val PREFERRED_VIDEO_HEIGHT = intPreferencesKey("preferred_video_height")
        val PREFERRED_AUDIO_FORMAT = stringPreferencesKey("preferred_audio_format")
        val PREFERRED_AUDIO_BITRATE = intPreferencesKey("preferred_audio_bitrate")
        val PARALLEL_CONNECTIONS = intPreferencesKey("parallel_connections")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val CLIPBOARD_AUTO_DETECT = booleanPreferencesKey("clipboard_auto_detect")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val RESUME_POSITIONS_JSON = stringPreferencesKey("resume_positions_json")
        val LAST_YTDLP_UPDATE_MS = stringPreferencesKey("last_ytdlp_update_ms")
    }

    val preferencesFlow: Flow<AppPreferences> = context.veloDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE]?.let {
            runCatching { AppThemeMode.valueOf(it) }.getOrNull()
        } ?: AppThemeMode.DARK
        val bgMode = prefs[Keys.BACKGROUND_MODE]?.let {
            runCatching { AppBackgroundMode.valueOf(it) }.getOrNull()
        } ?: when (rawTheme) {
            AppThemeMode.LIGHT -> AppBackgroundMode.LIGHT
            else -> AppBackgroundMode.AURORA
        }
        AppPreferences(
            themeMode = rawTheme,
            backgroundMode = bgMode,
            accentColorId = (prefs[Keys.ACCENT_COLOR_ID] ?: 0).coerceIn(0, 8),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            defaultKind = prefs[Keys.DEFAULT_KIND]?.let {
                runCatching { MediaKind.valueOf(it) }.getOrNull()
            } ?: MediaKind.VIDEO,
            preferredVideoHeight = prefs[Keys.PREFERRED_VIDEO_HEIGHT] ?: 720,
            preferredAudioFormat = prefs[Keys.PREFERRED_AUDIO_FORMAT] ?: "mp3",
            preferredAudioBitrate = prefs[Keys.PREFERRED_AUDIO_BITRATE] ?: 192,
            parallelConnections = (prefs[Keys.PARALLEL_CONNECTIONS] ?: 6).coerceIn(2, 8),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            clipboardAutoDetect = prefs[Keys.CLIPBOARD_AUTO_DETECT] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f
        )
    }

    suspend fun getParallelConnections(): Int {
        return (context.veloDataStore.data.first()[Keys.PARALLEL_CONNECTIONS] ?: 6).coerceIn(2, 8)
    }

    suspend fun getPlaybackSpeed(): Float {
        return context.veloDataStore.data.first()[Keys.PLAYBACK_SPEED] ?: 1.0f
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.veloDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun getResumePosition(mediaKey: String): Long {
        val raw = context.veloDataStore.data.first()[Keys.RESUME_POSITIONS_JSON] ?: return 0L
        return runCatching {
            JSONObject(raw).optLong(mediaKey, 0L)
        }.getOrDefault(0L)
    }

    suspend fun saveResumePosition(mediaKey: String, positionMs: Long, durationMs: Long) {
        context.veloDataStore.edit { prefs ->
            val obj = runCatching {
                JSONObject(prefs[Keys.RESUME_POSITIONS_JSON] ?: "{}")
            }.getOrDefault(JSONObject())

            // Clear entry if finished (>= 95%) or near start (< 3s)
            if (positionMs < 3_000L || (durationMs > 0L && positionMs >= (durationMs * 0.95).toLong())) {
                obj.remove(mediaKey)
            } else {
                obj.put(mediaKey, positionMs)
                // Keep store compact (max 80 entries)
                if (obj.length() > 80) {
                    val firstKey = obj.keys().next()
                    obj.remove(firstKey)
                }
            }
            prefs[Keys.RESUME_POSITIONS_JSON] = obj.toString()
        }
    }

    suspend fun clearResumePosition(mediaKey: String) {
        context.veloDataStore.edit { prefs ->
            val raw = prefs[Keys.RESUME_POSITIONS_JSON] ?: return@edit
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@edit
            obj.remove(mediaKey)
            prefs[Keys.RESUME_POSITIONS_JSON] = obj.toString()
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.veloDataStore.edit {
            it[Keys.THEME_MODE] = mode.name
            if (mode == AppThemeMode.LIGHT) it[Keys.BACKGROUND_MODE] = AppBackgroundMode.LIGHT.name
            else if (mode == AppThemeMode.DARK) it[Keys.BACKGROUND_MODE] = AppBackgroundMode.AURORA.name
        }
    }

    suspend fun setBackgroundMode(mode: AppBackgroundMode) {
        context.veloDataStore.edit {
            it[Keys.BACKGROUND_MODE] = mode.name
            it[Keys.THEME_MODE] = if (mode == AppBackgroundMode.LIGHT) {
                AppThemeMode.LIGHT.name
            } else {
                AppThemeMode.DARK.name
            }
        }
    }

    suspend fun setAccentColorId(id: Int) {
        context.veloDataStore.edit { it[Keys.ACCENT_COLOR_ID] = id.coerceIn(0, 8) }
    }

    suspend fun setParallelConnections(count: Int) {
        context.veloDataStore.edit { it[Keys.PARALLEL_CONNECTIONS] = count.coerceIn(2, 8) }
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

    suspend fun getLastYtDlpUpdateMs(): Long {
        return context.veloDataStore.data.first()[Keys.LAST_YTDLP_UPDATE_MS]?.toLongOrNull() ?: 0L
    }

    suspend fun setLastYtDlpUpdateMs(timestampMs: Long) {
        context.veloDataStore.edit { it[Keys.LAST_YTDLP_UPDATE_MS] = timestampMs.toString() }
    }
}
