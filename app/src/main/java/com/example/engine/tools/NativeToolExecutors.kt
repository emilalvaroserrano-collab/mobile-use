package com.example.engine.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.common.MemoryCategory
import com.example.core.database.NovaRepository
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class NativeToolExecutors(
    private val context: Context,
    private val repository: NovaRepository,
    private val onSearchWeb: suspend (String) -> Pair<Boolean, Map<String, Any?>>,
    private val onLatestCameraFrame: () -> Bitmap?,
    private val onLatestScreenFrame: () -> Bitmap?,
    private val onAnalyzeImage: suspend (Bitmap, String) -> Pair<Boolean, Map<String, Any?>>,
    private val onReadDocumentText: suspend (String) -> Pair<Boolean, Map<String, Any?>>,
) {
    private var flashlightOn = false

    fun registerAll(registry: ToolRegistry) {
        // 1. get_current_datetime
        registry.register(
            ToolDefinition(
                name = "get_current_datetime",
                description = "Returns the current local date, time, day of week, and timezone on the device.",
                category = ToolCategory.SYSTEM
            )
        ) {
            val now = Date()
            val tz = TimeZone.getDefault()
            val fmt = SimpleDateFormat("EEEE, MMMM d, yyyy h:mm:ss a", Locale.getDefault())
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(now)
            true to mapOf(
                "datetime" to fmt.format(now),
                "iso8601" to iso,
                "timezone" to tz.id,
                "summary" to "${fmt.format(now)} (${tz.id})"
            )
        }

        // 2. get_device_information
        registry.register(
            ToolDefinition(
                name = "get_device_information",
                description = "Returns Android device manufacturer, model, OS version, SDK level, and locale.",
                category = ToolCategory.DEVICE
            )
        ) {
            val info = mapOf(
                "manufacturer" to Build.MANUFACTURER,
                "model" to Build.MODEL,
                "androidVersion" to Build.VERSION.RELEASE,
                "sdkInt" to Build.VERSION.SDK_INT,
                "locale" to Locale.getDefault().toLanguageTag(),
                "summary" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
            )
            true to info
        }

        // 3. get_battery_status
        registry.register(
            ToolDefinition(
                name = "get_battery_status",
                description = "Returns current device battery percentage, charging status, and temperature.",
                category = ToolCategory.DEVICE
            )
        ) {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
            true to mapOf(
                "percent" to pct,
                "charging" to charging,
                "temperatureC" to tempC,
                "summary" to "$pct% (${if (charging) "charging" else "on battery"}, ${tempC}°C)"
            )
        }

        // 4. get_network_status
        registry.register(
            ToolDefinition(
                name = "get_network_status",
                description = "Checks internet connectivity and active transport type (Wi-Fi, Cellular, Ethernet).",
                category = ToolCategory.DEVICE
            )
        ) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(network)
            val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val transport = when {
                caps == null -> "None"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Other"
            }
            true to mapOf(
                "connected" to connected,
                "transport" to transport,
                "summary" to if (connected) "Online via $transport" else "Offline"
            )
        }

        // 5. get_current_location
        registry.register(
            ToolDefinition(
                name = "get_current_location",
                description = "Gets the user's approximate device location (latitude/longitude) if permission is granted.",
                category = ToolCategory.DEVICE
            )
        ) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                return@register false to mapOf(
                    "error" to "Location permission not granted. Please grant approximate location permission in Settings."
                )
            }
            val client = LocationServices.getFusedLocationProviderClient(context)
            val loc = client.lastLocation.await()
            if (loc == null) {
                false to mapOf("error" to "Last known location unavailable.")
            } else {
                true to mapOf(
                    "latitude" to loc.latitude,
                    "longitude" to loc.longitude,
                    "accuracyMeters" to loc.accuracy,
                    "summary" to "Lat %.4f, Lon %.4f".format(loc.latitude, loc.longitude)
                )
            }
        }

        // 6. get_installed_applications
        registry.register(
            ToolDefinition(
                name = "get_installed_applications",
                description = "Lists launchable Android applications visible via package queries.",
                category = ToolCategory.APPS
            )
        ) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(intent, 0)
                .map {
                    mapOf(
                        "name" to it.loadLabel(pm).toString(),
                        "packageName" to it.activityInfo.packageName
                    )
                }
                .distinctBy { it["packageName"] }
                .sortedBy { it["name"] }
                .take(40)
            true to mapOf(
                "count" to apps.size,
                "apps" to apps,
                "summary" to "Found ${apps.size} launchable apps"
            )
        }

        // 7. open_application
        registry.register(
            ToolDefinition(
                name = "open_application",
                description = "Opens an installed Android app by display name or package name.",
                category = ToolCategory.APPS,
                parameters = mapOf("app_name" to ToolRegistry.stringParam("Display name or package name of the app"))
            )
        ) { args ->
            val target = args["app_name"]?.toString()?.trim().orEmpty()
            if (target.isBlank()) return@register false to mapOf("error" to "app_name is required")
            val pm = context.packageManager
            val direct = pm.getLaunchIntentForPackage(target)
            val launchIntent = direct ?: run {
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val match = pm.queryIntentActivities(query, 0).firstOrNull {
                    it.loadLabel(pm).toString().contains(target, ignoreCase = true) ||
                        it.activityInfo.packageName.contains(target, ignoreCase = true)
                }
                match?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
            }
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true to mapOf("summary" to "Opened $target")
            } else {
                false to mapOf("error" to "App '$target' not found or not launchable")
            }
        }

        // 8. open_url
        registry.register(
            ToolDefinition(
                name = "open_url",
                description = "Opens an HTTPS or HTTP website URL in the default Android browser.",
                category = ToolCategory.WEB,
                parameters = mapOf("url" to ToolRegistry.stringParam("Full web URL (https://...)"))
            )
        ) { args ->
            val raw = args["url"]?.toString()?.trim().orEmpty()
            val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to mapOf("url" to normalized, "summary" to "Opened $normalized")
        }

        // 9. search_web
        registry.register(
            ToolDefinition(
                name = "search_web",
                description = "Searches the live web using Gemini Helium with Google Search grounding and returns summarized facts plus clickable source URLs.",
                category = ToolCategory.WEB,
                parameters = mapOf("query" to ToolRegistry.stringParam("Search query"))
            )
        ) { args ->
            val query = args["query"]?.toString()?.trim().orEmpty()
            if (query.isBlank()) false to mapOf("error" to "query is required")
            else onSearchWeb(query)
        }

        // 10. read_document
        registry.register(
            ToolDefinition(
                name = "read_document",
                description = "Reads text content from the most recently attached document.",
                category = ToolCategory.WEB,
                parameters = mapOf("instruction" to ToolRegistry.stringParam("What to extract or summarize")),
                optionalParameters = listOf("instruction")
            )
        ) { args ->
            onReadDocumentText(args["instruction"]?.toString() ?: "Summarize the document")
        }

        // 11. analyze_image
        registry.register(
            ToolDefinition(
                name = "analyze_image",
                description = "Analyzes the latest camera or screen visual frame with a specific question.",
                category = ToolCategory.WEB,
                parameters = mapOf("question" to ToolRegistry.stringParam("Question about the visual scene"))
            )
        ) { args ->
            val frame = onLatestCameraFrame() ?: onLatestScreenFrame()
            if (frame == null) false to mapOf("error" to "No camera or screen frame available right now.")
            else onAnalyzeImage(frame, args["question"]?.toString() ?: "Describe what you see.")
        }

        // 12. capture_camera_frame
        registry.register(
            ToolDefinition(
                name = "capture_camera_frame",
                description = "Captures the latest live camera frame and returns image dimensions and visual analysis.",
                category = ToolCategory.WEB,
                parameters = mapOf("prompt" to ToolRegistry.stringParam("What to look for in the camera frame")),
                optionalParameters = listOf("prompt")
            )
        ) { args ->
            val frame = onLatestCameraFrame()
            if (frame == null) false to mapOf("error" to "Camera vision is not currently active.")
            else onAnalyzeImage(frame, args["prompt"]?.toString() ?: "Describe what is visible in the camera.")
        }

        // 13. capture_screen_frame
        registry.register(
            ToolDefinition(
                name = "capture_screen_frame",
                description = "Captures the latest shared screen frame and describes visible UI elements and text.",
                category = ToolCategory.WEB,
                parameters = mapOf("prompt" to ToolRegistry.stringParam("What to inspect on screen")),
                optionalParameters = listOf("prompt")
            )
        ) { args ->
            val frame = onLatestScreenFrame()
            if (frame == null) false to mapOf("error" to "Screen sharing is not currently active.")
            else onAnalyzeImage(frame, args["prompt"]?.toString() ?: "Describe what is currently on the screen.")
        }

        // 14. create_note
        registry.register(
            ToolDefinition(
                name = "create_note",
                description = "Saves a persistent note in the user's cloud-synced Nova Notes.",
                category = ToolCategory.PRODUCTIVITY,
                parameters = mapOf(
                    "title" to ToolRegistry.stringParam("Note title"),
                    "content" to ToolRegistry.stringParam("Note body content")
                )
            )
        ) { args ->
            val title = args["title"]?.toString().orEmpty().ifBlank { "Quick Note" }
            val content = args["content"]?.toString().orEmpty()
            val res = repository.createNote(title, content)
            if (res.isSuccess) true to mapOf("noteId" to res.getOrNull(), "summary" to "Saved note '$title'")
            else false to mapOf("error" to (res.exceptionOrNull()?.message ?: "Failed to save note"))
        }

        // 15. create_reminder
        registry.register(
            ToolDefinition(
                name = "create_reminder",
                description = "Creates a persistent reminder in the user's cloud-synced Nova Reminders.",
                category = ToolCategory.PRODUCTIVITY,
                parameters = mapOf(
                    "title" to ToolRegistry.stringParam("Reminder title"),
                    "due_time" to ToolRegistry.stringParam("Human-readable time, e.g., Today 5:00 PM"),
                    "notes" to ToolRegistry.stringParam("Optional details")
                ),
                optionalParameters = listOf("due_time", "notes")
            )
        ) { args ->
            val title = args["title"]?.toString().orEmpty().ifBlank { "Reminder" }
            val due = args["due_time"]?.toString()
            val notes = args["notes"]?.toString()
            val res = repository.createReminder(title, notes, due)
            if (res.isSuccess) true to mapOf("reminderId" to res.getOrNull(), "summary" to "Created reminder '$title'")
            else false to mapOf("error" to (res.exceptionOrNull()?.message ?: "Failed to create reminder"))
        }

        // 16. create_calendar_event
        registry.register(
            ToolDefinition(
                name = "create_calendar_event",
                description = "Launches the Android calendar composer pre-filled with an event title, description, and location.",
                category = ToolCategory.PRODUCTIVITY,
                parameters = mapOf(
                    "title" to ToolRegistry.stringParam("Event title"),
                    "description" to ToolRegistry.stringParam("Event description"),
                    "location" to ToolRegistry.stringParam("Event location")
                ),
                optionalParameters = listOf("description", "location")
            )
        ) { args ->
            val title = args["title"]?.toString().orEmpty().ifBlank { "New Event" }
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                putExtra(CalendarContract.Events.DESCRIPTION, args["description"]?.toString() ?: "")
                putExtra(CalendarContract.Events.EVENT_LOCATION, args["location"]?.toString() ?: "")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to mapOf("summary" to "Opened calendar event editor for '$title'")
        }

        // 17. search_conversation_history
        registry.register(
            ToolDefinition(
                name = "search_conversation_history",
                description = "Searches cached past conversation messages by keyword.",
                category = ToolCategory.MEMORY,
                parameters = mapOf("query" to ToolRegistry.stringParam("Keyword or phrase to search"))
            )
        ) { args ->
            val query = args["query"]?.toString()?.trim().orEmpty()
            val hits = repository.searchLocalHistory(query).take(8).map {
                mapOf("role" to it.role, "text" to it.text.take(240), "conversationId" to it.conversationId)
            }
            true to mapOf("matches" to hits, "count" to hits.size, "summary" to "Found ${hits.size} matching messages")
        }

        // 18. save_conversation_memory
        registry.register(
            ToolDefinition(
                name = "save_conversation_memory",
                description = "Stores a user-approved long-term memory fact or preference.",
                category = ToolCategory.MEMORY,
                parameters = mapOf(
                    "key" to ToolRegistry.stringParam("Short memory label"),
                    "content" to ToolRegistry.stringParam("Fact or preference to remember"),
                    "category" to ToolRegistry.stringParam("PREFERENCE, FACT, CONTEXT, TASK, or GENERAL")
                ),
                optionalParameters = listOf("category")
            )
        ) { args ->
            val key = args["key"]?.toString().orEmpty().ifBlank { "memory" }
            val content = args["content"]?.toString().orEmpty()
            val cat = MemoryCategory.fromRaw(args["category"]?.toString())
            val res = repository.saveMemory(key, content, cat)
            if (res.isSuccess) true to mapOf("memoryId" to res.getOrNull(), "summary" to "Remembered '$key'")
            else false to mapOf("error" to (res.exceptionOrNull()?.message ?: "Failed to save memory"))
        }

        // 19. retrieve_conversation_memory
        registry.register(
            ToolDefinition(
                name = "retrieve_conversation_memory",
                description = "Retrieves stored persistent memories about the user.",
                category = ToolCategory.MEMORY
            )
        ) {
            val memories = repository.getMemoriesOnce().map {
                mapOf("key" to it.key, "content" to it.content, "category" to it.category)
            }
            true to mapOf("memories" to memories, "count" to memories.size, "summary" to "Loaded ${memories.size} memories")
        }

        // 20. read_clipboard
        registry.register(
            ToolDefinition(
                name = "read_clipboard",
                description = "Reads the current text content from the Android clipboard.",
                category = ToolCategory.SYSTEM
            )
        ) {
            withContext(Dispatchers.Main) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                true to mapOf(
                    "text" to text.take(2000),
                    "empty" to text.isEmpty(),
                    "summary" to if (text.isEmpty()) "Clipboard is empty" else "Read ${text.length} chars"
                )
            }
        }

        // 21. write_clipboard
        registry.register(
            ToolDefinition(
                name = "write_clipboard",
                description = "Copies text to the Android clipboard.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("text" to ToolRegistry.stringParam("Text to copy"))
            )
        ) { args ->
            val text = args["text"]?.toString().orEmpty()
            withContext(Dispatchers.Main) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Nova Live", text))
            }
            true to mapOf("summary" to "Copied ${text.length} chars to clipboard")
        }

        // 22. share_content
        registry.register(
            ToolDefinition(
                name = "share_content",
                description = "Opens the Android share sheet with the provided text content.",
                category = ToolCategory.APPS,
                parameters = mapOf(
                    "text" to ToolRegistry.stringParam("Text to share"),
                    "subject" to ToolRegistry.stringParam("Optional share title")
                ),
                optionalParameters = listOf("subject")
            )
        ) { args ->
            val text = args["text"]?.toString().orEmpty()
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                args["subject"]?.toString()?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
            }
            val chooser = Intent.createChooser(intent, "Share via Nova Live").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true to mapOf("summary" to "Opened share sheet")
        }

        // 23. control_flashlight
        registry.register(
            ToolDefinition(
                name = "control_flashlight",
                description = "Turns the device camera flashlight (torch) on or off.",
                category = ToolCategory.DEVICE,
                parameters = mapOf("enabled" to ToolRegistry.boolParam("true to turn on, false to turn off"))
            )
        ) { args ->
            val enable = (args["enabled"] as? Boolean) ?: (args["enabled"]?.toString().equals("true", true))
            val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val cameraId = camMgr?.cameraIdList?.firstOrNull { id ->
                camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                false to mapOf("error" to "No flashlight available on this device.")
            } else {
                camMgr.setTorchMode(cameraId, enable)
                flashlightOn = enable
                true to mapOf("enabled" to flashlightOn, "summary" to "Flashlight turned ${if (enable) "ON" else "OFF"}")
            }
        }

        // 24. adjust_volume
        registry.register(
            ToolDefinition(
                name = "adjust_volume",
                description = "Sets device media volume percentage (0 to 100).",
                category = ToolCategory.DEVICE,
                parameters = mapOf("percent" to ToolRegistry.intParam("Target media volume percent (0-100)"))
            )
        ) { args ->
            val raw = args["percent"]
            val pct = when (raw) {
                is Number -> raw.toInt()
                else -> raw?.toString()?.toIntOrNull() ?: 50
            }.coerceIn(0, 100)
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audio == null) false to mapOf("error" to "AudioManager unavailable")
            else {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = (max * pct) / 100
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                true to mapOf("percent" to pct, "summary" to "Media volume set to $pct%")
            }
        }

        // 25. adjust_brightness
        registry.register(
            ToolDefinition(
                name = "adjust_brightness",
                description = "Adjusts screen brightness (0-100) or opens Display Settings if WRITE_SETTINGS isn't granted.",
                category = ToolCategory.DEVICE,
                parameters = mapOf("percent" to ToolRegistry.intParam("Target brightness percent (0-100)"))
            )
        ) { args ->
            val pct = when (val raw = args["percent"]) {
                is Number -> raw.toInt()
                else -> raw?.toString()?.toIntOrNull() ?: 70
            }.coerceIn(5, 100)
            if (Settings.System.canWrite(context)) {
                val value = (pct * 255) / 100
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
                true to mapOf("percent" to pct, "summary" to "Brightness set to $pct%")
            } else {
                val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true to mapOf("summary" to "Opened Display Settings (grant Modify system settings for direct control)")
            }
        }
    }
}
