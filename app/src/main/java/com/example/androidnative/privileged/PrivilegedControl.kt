package com.example.androidnative.privileged

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class OperationMode(val label: String, val description: String) {
    STANDARD("Standard Android", "Uses official Android APIs, Intents, Accessibility, and MediaProjection."),
    MANAGED_DEVICE("Managed Device", "DevicePolicyManager enterprise owner privileges detected."),
    AUTHORIZED_ROOT("Authorized Root", "Root binary detected; isolated read-only diagnostic tools only."),
}

data class RootCapabilityInfo(
    val isRootAvailable: Boolean,
    val isAuthorized: Boolean,
    val suPath: String?,
    val notes: String,
)

data class PrivilegedAuditEntry(
    val timestamp: String,
    val operationName: String,
    val mode: OperationMode,
    val allowed: Boolean,
    val summary: String,
)

/**
 * Isolated capability detector checking strictly for read-only indicators without
 * invoking arbitrary shell commands or attempting privilege escalation.
 */
object RootCapabilityDetector {
    private val STANDARD_SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/system/sd/xbin/su",
        "/data/local/su"
    )

    @Volatile
    var userAuthorizedDiagnostics: Boolean = false

    fun detect(): RootCapabilityInfo {
        val foundPath = STANDARD_SU_PATHS.firstOrNull { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }
        return if (foundPath != null) {
            RootCapabilityInfo(
                isRootAvailable = true,
                isAuthorized = userAuthorizedDiagnostics,
                suPath = foundPath,
                notes = if (userAuthorizedDiagnostics) {
                    "User authorized isolated read-only diagnostics."
                } else {
                    "Root binary present but disabled until explicitly authorized in Settings."
                }
            )
        } else {
            RootCapabilityInfo(
                isRootAvailable = false,
                isAuthorized = false,
                suPath = null,
                notes = "Standard unrooted Android environment."
            )
        }
    }
}

class PrivilegedPermissionController(private val context: Context) {
    fun currentMode(): OperationMode {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        if (dpm?.isDeviceOwnerApp(context.packageName) == true) return OperationMode.MANAGED_DEVICE
        val root = RootCapabilityDetector.detect()
        if (root.isRootAvailable && root.isAuthorized) return OperationMode.AUTHORIZED_ROOT
        return OperationMode.STANDARD
    }

    fun canRunPrivilegedDiagnostic(): Boolean =
        currentMode() != OperationMode.STANDARD
}

class PrivilegedExecutionAudit {
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val entries = mutableListOf<PrivilegedAuditEntry>()

    @Synchronized
    fun record(operationName: String, mode: OperationMode, allowed: Boolean, summary: String) {
        entries.add(0, PrivilegedAuditEntry(fmt.format(Date()), operationName, mode, allowed, summary))
        if (entries.size > 100) entries.removeAt(entries.lastIndex)
    }

    @Synchronized
    fun snapshot(): List<PrivilegedAuditEntry> = entries.toList()
}

/**
 * Strictly typed allowlist of read-only system diagnostic operations.
 * Arbitrary shell strings are NEVER accepted or exposed to any AI model.
 */
object PrivilegedToolRegistry {
    val ALLOWED_OPERATIONS = listOf(
        "get_operation_mode",
        "check_root_capability",
        "get_device_security_posture",
        "get_privileged_audit_log"
    )
}

class PrivilegedOperationManager(
    context: Context,
    val permissionController: PrivilegedPermissionController = PrivilegedPermissionController(context),
    val audit: PrivilegedExecutionAudit = PrivilegedExecutionAudit(),
) {
    fun getDeviceSecurityPosture(): Map<String, Any?> {
        val mode = permissionController.currentMode()
        val root = RootCapabilityDetector.detect()
        val summary = "Mode=${mode.label}, SDK=${Build.VERSION.SDK_INT}, Patch=${Build.VERSION.SECURITY_PATCH}"
        audit.record("get_device_security_posture", mode, true, summary)
        return mapOf(
            "operation_mode" to mode.name,
            "mode_label" to mode.label,
            "android_version" to Build.VERSION.RELEASE,
            "sdk_int" to Build.VERSION.SDK_INT,
            "security_patch" to Build.VERSION.SECURITY_PATCH,
            "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "root_binary_detected" to root.isRootAvailable,
            "root_diagnostics_authorized" to root.isAuthorized,
            "arbitrary_shell_blocked" to true,
            "summary" to summary
        )
    }

    fun getAuditSnapshot(): Map<String, Any?> {
        val mode = permissionController.currentMode()
        val list = audit.snapshot().take(20).map {
            mapOf(
                "time" to it.timestamp,
                "op" to it.operationName,
                "mode" to it.mode.name,
                "allowed" to it.allowed,
                "summary" to it.summary
            )
        }
        return mapOf(
            "entries" to list,
            "count" to list.size,
            "summary" to "${list.size} privileged audit event(s)"
        )
    }
}
