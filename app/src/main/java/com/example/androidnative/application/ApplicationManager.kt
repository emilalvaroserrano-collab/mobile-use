package com.example.androidnative.application

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.example.androidnative.accessibility.MobileAccessibilityService

data class InstalledAppSummary(
    val label: String,
    val packageName: String,
    val versionName: String,
)

/**
 * Compliant ApplicationManager using <queries>-filtered launchable app discovery
 * (no QUERY_ALL_PACKAGES required).
 */
class ApplicationManager(private val context: Context) {

    fun listLaunchableApps(query: String = ""): List<InstalledAppSummary> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val matches = pm.queryIntentActivities(intent, 0)
        val q = query.trim().lowercase()
        return matches.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
            if (q.isNotEmpty() && !label.lowercase().contains(q) && !pkg.lowercase().contains(q)) {
                return@mapNotNull null
            }
            val version = runCatching {
                pm.getPackageInfo(pkg, 0).versionName.orEmpty()
            }.getOrDefault("")
            InstalledAppSummary(label, pkg, version)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    fun getAppInfo(nameOrPackage: String): InstalledAppSummary? {
        val q = nameOrPackage.trim().lowercase()
        return listLaunchableApps().firstOrNull {
            it.packageName.equals(nameOrPackage, ignoreCase = true) ||
                it.label.equals(nameOrPackage, ignoreCase = true) ||
                it.label.lowercase().contains(q)
        }
    }

    fun openApp(nameOrPackage: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val app = getAppInfo(nameOrPackage)
        val targetPkg = app?.packageName ?: nameOrPackage.trim()
        val launchIntent = pm.getLaunchIntentForPackage(targetPkg)
            ?: return false to "Could not find launchable app matching '$nameOrPackage'."
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true to "Opened ${app?.label ?: targetPkg} ($targetPkg)."
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "Failed to open $targetPkg.")
        }
    }

    fun openDeepLink(uriString: String): Pair<Boolean, String> {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return false to "Invalid URI."
        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme !in setOf("https", "http", "tel", "mailto", "geo", "smsto", "content")) {
            return false to "Unsupported or blocked URI scheme: '$scheme'."
        }
        val intent = Intent(Intent.ACTION_VIEW, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true to "Opened link: $uriString"
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "No app available to handle URI.")
        }
    }

    fun openAppSettings(packageName: String): Pair<Boolean, String> {
        val target = packageName.ifBlank { context.packageName }
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$target")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true to "Opened app settings for $target."
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "Failed to open app settings.")
        }
    }

    fun shareText(text: String, title: String = "Share via Nova Live"): Pair<Boolean, String> {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(chooser)
            true to "Opened Android share sheet."
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "Failed to open share sheet.")
        }
    }

    fun openRecents(): Pair<Boolean, String> {
        val controller = MobileAccessibilityService.activeController()
            ?: return false to "Accessibility service required to open Recents."
        return controller.performGlobal("recents")
    }

    fun getCurrentForegroundApp(): String =
        MobileAccessibilityService.activeController()?.captureWindowSummary()?.packageName.orEmpty()
}
