package com.example.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.novaDataStore by preferencesDataStore(name = "nova_live_prefs")

data class LocalDeviceSettings(
    val noiseSuppression: Boolean = true,
    val echoCancellation: Boolean = true,
    val voiceActivityDetection: Boolean = true,
    val interruptionSensitivity: Float = 0.6f,
    val cameraFps: Int = 1,
    val screenShareFps: Int = 1,
    val jpegQuality: Int = 72,
    val adaptiveBandwidth: Boolean = true,
    val disabledTools: Set<String> = emptySet(),
    val floatingOrbEnabled: Boolean = false,
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        val ECHO_CANCELLATION = booleanPreferencesKey("echo_cancellation")
        val VAD = booleanPreferencesKey("vad")
        val INTERRUPTION_SENS = floatPreferencesKey("interruption_sensitivity")
        val CAMERA_FPS = intPreferencesKey("camera_fps")
        val SCREEN_FPS = intPreferencesKey("screen_fps")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val ADAPTIVE_BW = booleanPreferencesKey("adaptive_bandwidth")
        val DISABLED_TOOLS = stringSetPreferencesKey("disabled_tools")
        val FLOATING_ORB = booleanPreferencesKey("floating_orb_enabled")
    }

    val settingsFlow: Flow<LocalDeviceSettings> = context.novaDataStore.data.map { prefs ->
        LocalDeviceSettings(
            noiseSuppression = prefs[Keys.NOISE_SUPPRESSION] ?: true,
            echoCancellation = prefs[Keys.ECHO_CANCELLATION] ?: true,
            voiceActivityDetection = prefs[Keys.VAD] ?: true,
            interruptionSensitivity = prefs[Keys.INTERRUPTION_SENS] ?: 0.6f,
            cameraFps = prefs[Keys.CAMERA_FPS] ?: 1,
            screenShareFps = prefs[Keys.SCREEN_FPS] ?: 1,
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 72,
            adaptiveBandwidth = prefs[Keys.ADAPTIVE_BW] ?: true,
            disabledTools = prefs[Keys.DISABLED_TOOLS] ?: emptySet(),
            floatingOrbEnabled = prefs[Keys.FLOATING_ORB] ?: false,
        )
    }

    suspend fun update(transform: (LocalDeviceSettings) -> LocalDeviceSettings) {
        context.novaDataStore.edit { prefs ->
            val current = LocalDeviceSettings(
                noiseSuppression = prefs[Keys.NOISE_SUPPRESSION] ?: true,
                echoCancellation = prefs[Keys.ECHO_CANCELLATION] ?: true,
                voiceActivityDetection = prefs[Keys.VAD] ?: true,
                interruptionSensitivity = prefs[Keys.INTERRUPTION_SENS] ?: 0.6f,
                cameraFps = prefs[Keys.CAMERA_FPS] ?: 1,
                screenShareFps = prefs[Keys.SCREEN_FPS] ?: 1,
                jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 72,
                adaptiveBandwidth = prefs[Keys.ADAPTIVE_BW] ?: true,
                disabledTools = prefs[Keys.DISABLED_TOOLS] ?: emptySet(),
                floatingOrbEnabled = prefs[Keys.FLOATING_ORB] ?: false,
            )
            val next = transform(current)
            prefs[Keys.NOISE_SUPPRESSION] = next.noiseSuppression
            prefs[Keys.ECHO_CANCELLATION] = next.echoCancellation
            prefs[Keys.VAD] = next.voiceActivityDetection
            prefs[Keys.INTERRUPTION_SENS] = next.interruptionSensitivity
            prefs[Keys.CAMERA_FPS] = next.cameraFps.coerceIn(1, 5)
            prefs[Keys.SCREEN_FPS] = next.screenShareFps.coerceIn(1, 5)
            prefs[Keys.JPEG_QUALITY] = next.jpegQuality.coerceIn(30, 95)
            prefs[Keys.ADAPTIVE_BW] = next.adaptiveBandwidth
            prefs[Keys.DISABLED_TOOLS] = next.disabledTools
            prefs[Keys.FLOATING_ORB] = next.floatingOrbEnabled
        }
    }
}
