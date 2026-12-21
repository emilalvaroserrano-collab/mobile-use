package com.example.core.permissions

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.androidnative.accessibility.MobileAccessibilityService
import com.example.androidnative.privileged.OperationMode
import com.example.androidnative.privileged.RootCapabilityDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CapabilityStatus(val label: String) {
    GRANTED("Enabled"),
    MISSING("Missing"),
    OPTIONAL("Optional"),
    UNSUPPORTED("Unavailable"),
    REVOKED("Revoked"),
}

enum class PermissionCategory(val title: String, val requiredForMobileControl: Boolean) {
    NETWORK("Internet & Network", true),
    MICROPHONE("Microphone (Live Voice)", true),
    CAMERA("Camera Vision", false),
    NOTIFICATIONS("Notifications (Background Service)", true),
    ACCESSIBILITY("Accessibility Control", true),
    SCREEN_CAPTURE("Screen Capture (MediaProjection)", true),
    OVERLAY("Floating Overlay Orb", false),
    LOCATION("Approximate Location", false),
    CONTACTS("Contacts Access", false),
    CALENDAR("Calendar Access", false),
    BLUETOOTH("Bluetooth Audio", false),
    DEVICE_OWNER("Managed Device Policy", false),
    ROOT_DIAGNOSTICS("Authorized Root Diagnostics", false),
}

data class CapabilityEntry(
    val category: PermissionCategory,
    val status: CapabilityStatus,
    val description: String,
    val affectedTools: List<String>,
    val revokeHint: String,
    val settingsAction: String? = null,
    val runtimePermission: String? = null,
    val testSupported: Boolean = false,
)

class PermissionManager(
    private val context: Context,
) {
    private val previousStatuses = mutableMapOf<PermissionCategory, CapabilityStatus>()
    private val _capabilities = MutableStateFlow<List<CapabilityEntry>>(emptyList())
    val capabilities: StateFlow<List<CapabilityEntry>> = _capabilities.asStateFlow()

    private val _operationMode = MutableStateFlow(OperationMode.STANDARD)
    val operationMode: StateFlow<OperationMode> = _operationMode.asStateFlow()

    private var screenShareActiveProvider: () -> Boolean = { false }

    fun attachScreenShareProvider(provider: () -> Boolean) {
        screenShareActiveProvider = provider
        refresh()
    }

    fun refresh(): List<CapabilityEntry> {
        val entries = listOf(
            checkNetwork(),
            checkRuntimePerm(
                category = PermissionCategory.MICROPHONE,
                permission = Manifest.permission.RECORD_AUDIO,
                description = "Required for bidirectional Gemini Live voice and push-to-talk.",
                affectedTools = listOf("live_voice_session", "voice_message"),
                required = true
            ),
            checkRuntimePerm(
                category = PermissionCategory.CAMERA,
                permission = Manifest.permission.CAMERA,
                description = "Allows live camera vision and taking photos inside chat.",
                affectedTools = listOf("capture_camera_snapshot", "live_camera_vision"),
                required = false
            ),
            checkNotifications(),
            checkAccessibility(),
            checkScreenCapture(),
            checkOverlay(),
            checkRuntimePerm(
                category = PermissionCategory.LOCATION,
                permission = Manifest.permission.ACCESS_COARSE_LOCATION,
                description = "Provides city-level location context when requested.",
                affectedTools = listOf("get_current_location"),
                required = false
            ),
            checkRuntimePerm(
                category = PermissionCategory.CONTACTS,
                permission = Manifest.permission.READ_CONTACTS,
                description = "Optional contact lookup when preparing calls or messages.",
                affectedTools = listOf("lookup_contact"),
                required = false
            ),
            checkRuntimePerm(
                category = PermissionCategory.CALENDAR,
                permission = Manifest.permission.READ_CALENDAR,
                description = "Optional read access to upcoming calendar events.",
                affectedTools = listOf("list_calendar_events"),
                required = false
            ),
            checkBluetooth(),
            checkDeviceOwner(),
            checkRootStatus(),
        ).map { entry ->
            val prev = previousStatuses[entry.category]
            val adjusted = if (prev == CapabilityStatus.GRANTED && entry.status != CapabilityStatus.GRANTED) {
                entry.copy(status = CapabilityStatus.REVOKED)
            } else {
                entry
            }
            previousStatuses[entry.category] = adjusted.status
            adjusted
        }

        _capabilities.value = entries

        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val isDeviceOwner = dpm?.isDeviceOwnerApp(context.packageName) == true
        val rootInfo = RootCapabilityDetector.detect()
        _operationMode.value = when {
            isDeviceOwner -> OperationMode.MANAGED_DEVICE
            rootInfo.isRootAvailable && rootInfo.isAuthorized -> OperationMode.AUTHORIZED_ROOT
            else -> OperationMode.STANDARD
        }

        return entries
    }

    fun isGranted(category: PermissionCategory): Boolean =
        _capabilities.value.firstOrNull { it.category == category }?.status == CapabilityStatus.GRANTED

    fun unavailableTools(): Set<String> {
        val blocked = mutableSetOf<String>()
        _capabilities.value.forEach { entry ->
            if (entry.status != CapabilityStatus.GRANTED &&
                entry.category != PermissionCategory.SCREEN_CAPTURE
            ) {
                blocked.addAll(entry.affectedTools)
            }
        }
        return blocked
    }

    fun openSettingsFor(category: PermissionCategory) {
        val intent = when (category) {
            PermissionCategory.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            PermissionCategory.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            PermissionCategory.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            PermissionCategory.NETWORK -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
            PermissionCategory.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            PermissionCategory.DEVICE_OWNER -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            else -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    fun runSelfTest(category: PermissionCategory): Pair<Boolean, String> {
        refresh()
        return when (category) {
            PermissionCategory.ACCESSIBILITY -> {
                val svc = MobileAccessibilityService.instance.value
                if (svc != null) {
                    val snap = svc.controller.captureWindowSummary()
                    true to "Accessibility active — current app: ${snap.packageName.ifBlank { "unknown" }}"
                } else if (isAccessibilityEnabledInSettings()) {
                    false to "Enabled in Settings, waiting for Android service bind. Try toggling off/on."
                } else {
                    false to "Accessibility service is not enabled."
                }
            }
            PermissionCategory.OVERLAY -> {
                val ok = Settings.canDrawOverlays(context)
                ok to if (ok) "Overlay permission granted." else "Overlay permission missing."
            }
            PermissionCategory.SCREEN_CAPTURE -> {
                val active = screenShareActiveProvider()
                active to if (active) "Screen capture session is streaming." else "Start screen sharing in Live mode to capture frames."
            }
            PermissionCategory.NETWORK -> {
                val ok = isNetworkConnected()
                ok to if (ok) "Network connectivity verified." else "No active internet connection."
            }
            else -> {
                val granted = isGranted(category)
                granted to if (granted) "${category.title} is enabled." else "${category.title} is not granted."
            }
        }
    }

    private fun checkNetwork(): CapabilityEntry = CapabilityEntry(
        category = PermissionCategory.NETWORK,
        status = if (isNetworkConnected()) CapabilityStatus.GRANTED else CapabilityStatus.MISSING,
        description = "Needed for Gemini Live, AI providers, and web grounding.",
        affectedTools = listOf("search_web", "delegate_task"),
        revokeHint = "Managed via Android Wi-Fi / Mobile data settings.",
        settingsAction = Settings.ACTION_WIRELESS_SETTINGS,
        testSupported = true
    )

    private fun checkNotifications(): CapabilityEntry {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        return CapabilityEntry(
            category = PermissionCategory.NOTIFICATIONS,
            status = if (granted) CapabilityStatus.GRANTED else CapabilityStatus.MISSING,
            description = "Shows ongoing status & Stop control while Live Voice or agent tasks run.",
            affectedTools = listOf("background_live_service"),
            revokeHint = "Settings → Apps → Nova Live → Notifications.",
            settingsAction = Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            runtimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
        )
    }

    private fun checkAccessibility(): CapabilityEntry {
        val connected = MobileAccessibilityService.isConnected.value
        val enabledInSettings = isAccessibilityEnabledInSettings()
        val status = when {
            connected || enabledInSettings -> CapabilityStatus.GRANTED
            else -> CapabilityStatus.MISSING
        }
        return CapabilityEntry(
            category = PermissionCategory.ACCESSIBILITY,
            status = status,
            description = "Enables reading UI structure, tapping buttons, scrolling, typing text, and global navigation across apps.",
            affectedTools = listOf(
                "get_screen_structure", "find_ui_element", "tap", "double_tap",
                "long_press", "swipe", "scroll", "drag", "input_text",
                "press_back", "press_home", "open_recents"
            ),
            revokeHint = "Settings → Accessibility → Nova Live Mobile Control → Toggle Off.",
            settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS,
            testSupported = true
        )
    }

    private fun checkScreenCapture(): CapabilityEntry = CapabilityEntry(
        category = PermissionCategory.SCREEN_CAPTURE,
        status = if (screenShareActiveProvider()) CapabilityStatus.GRANTED else CapabilityStatus.OPTIONAL,
        description = "Uses Android MediaProjection (per-session user consent) to share screen frames with Gemini Live and Vision analysis.",
        affectedTools = listOf("capture_screen_frame", "read_screen_text", "analyze_screen_layout"),
        revokeHint = "Tap Stop Screen Share in Live controls or the system status bar.",
        testSupported = true
    )

    private fun checkOverlay(): CapabilityEntry = CapabilityEntry(
        category = PermissionCategory.OVERLAY,
        status = if (Settings.canDrawOverlays(context)) CapabilityStatus.GRANTED else CapabilityStatus.OPTIONAL,
        description = "Displays the movable floating Nova Orb & quick Pause/Stop controls over other apps.",
        affectedTools = listOf("floating_agent_orb"),
        revokeHint = "Settings → Apps → Special app access → Display over other apps → Nova Live.",
        settingsAction = Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        testSupported = true
    )

    private fun checkBluetooth(): CapabilityEntry {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else true
        return CapabilityEntry(
            category = PermissionCategory.BLUETOOTH,
            status = if (granted) CapabilityStatus.GRANTED else CapabilityStatus.OPTIONAL,
            description = "Supports Bluetooth headset microphones and audio output routing.",
            affectedTools = listOf("audio_route_bluetooth"),
            revokeHint = "Settings → Apps → Nova Live → Permissions → Nearby devices.",
            runtimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else null
        )
    }

    private fun checkDeviceOwner(): CapabilityEntry {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val owner = dpm?.isDeviceOwnerApp(context.packageName) == true
        return CapabilityEntry(
            category = PermissionCategory.DEVICE_OWNER,
            status = if (owner) CapabilityStatus.GRANTED else CapabilityStatus.UNSUPPORTED,
            description = "Optional Mode B enterprise management via Android DevicePolicyManager.",
            affectedTools = emptyList(),
            revokeHint = "Managed by enterprise MDM administrator."
        )
    }

    private fun checkRootStatus(): CapabilityEntry {
        val status = RootCapabilityDetector.detect()
        val cap = when {
            status.isRootAvailable && status.isAuthorized -> CapabilityStatus.GRANTED
            status.isRootAvailable -> CapabilityStatus.OPTIONAL
            else -> CapabilityStatus.UNSUPPORTED
        }
        return CapabilityEntry(
            category = PermissionCategory.ROOT_DIAGNOSTICS,
            status = cap,
            description = "Optional Mode C read-only system diagnostics. Arbitrary shell execution is always blocked.",
            affectedTools = listOf("privileged_diagnostics"),
            revokeHint = "Disable inside Settings → Privileged Controls or revoke in your root manager."
        )
    }

    private fun checkRuntimePerm(
        category: PermissionCategory,
        permission: String,
        description: String,
        affectedTools: List<String>,
        required: Boolean,
    ): CapabilityEntry {
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        return CapabilityEntry(
            category = category,
            status = when {
                granted -> CapabilityStatus.GRANTED
                required -> CapabilityStatus.MISSING
                else -> CapabilityStatus.OPTIONAL
            },
            description = description,
            affectedTools = affectedTools,
            revokeHint = "Settings → Apps → Nova Live → Permissions.",
            runtimePermission = permission
        )
    }

    fun isAccessibilityEnabledInSettings(): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val expectedPkg = context.packageName
        if (enabled.any { it.resolveInfo?.serviceInfo?.packageName == expectedPkg &&
                it.resolveInfo?.serviceInfo?.name?.contains("MobileAccessibilityService") == true }
        ) {
            return true
        }
        val flat = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return flat.contains(expectedPkg) && flat.contains("MobileAccessibilityService")
    }

    private fun isNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
