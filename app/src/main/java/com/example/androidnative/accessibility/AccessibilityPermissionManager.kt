package com.example.androidnative.accessibility

import android.content.Context
import android.content.Intent
import android.provider.Settings

object AccessibilityPermissionManager {
    fun isServiceConnected(): Boolean = MobileAccessibilityService.isConnected.value

    fun isEnabledInSystemSettings(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(context.packageName) && enabled.contains("MobileAccessibilityService")
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
