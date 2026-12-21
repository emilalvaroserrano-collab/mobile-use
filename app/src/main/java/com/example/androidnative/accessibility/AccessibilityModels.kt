package com.example.androidnative.accessibility

import org.json.JSONArray
import org.json.JSONObject

data class ElementBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun toJson(): JSONObject = JSONObject().apply {
        put("left", left)
        put("top", top)
        put("right", right)
        put("bottom", bottom)
        put("cx", centerX)
        put("cy", centerY)
    }
}

data class UiElementNode(
    val id: String,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val bounds: ElementBounds,
    val clickable: Boolean,
    val scrollable: Boolean,
    val editable: Boolean,
    val checkable: Boolean,
    val checked: Boolean,
    val enabled: Boolean,
    val focused: Boolean,
    val isPassword: Boolean,
) {
    val label: String
        get() = when {
            isPassword -> "[PASSWORD_FIELD]"
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            viewId.isNotBlank() -> viewId.substringAfterLast('/')
            else -> className.substringAfterLast('.')
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", className.substringAfterLast('.'))
        put("text", if (isPassword) "[REDACTED_PASSWORD]" else text)
        if (contentDescription.isNotBlank()) put("content_description", contentDescription)
        if (viewId.isNotBlank()) put("resource_id", viewId)
        put("bounds", bounds.toJson())
        put("clickable", clickable)
        put("scrollable", scrollable)
        put("editable", editable)
        put("enabled", enabled)
        put("focused", focused)
        if (checkable) put("checked", checked)
        if (isPassword) put("password_protected", true)
    }
}

data class ScreenSnapshot(
    val screenId: String,
    val version: Long,
    val packageName: String,
    val activityClassName: String,
    val widthPx: Int,
    val heightPx: Int,
    val isSecureWindow: Boolean,
    val timestampMs: Long,
    val elements: List<UiElementNode>,
) {
    fun toJson(maxElements: Int = 80): JSONObject = JSONObject().apply {
        put("screen_id", screenId)
        put("version", version)
        put("package_name", packageName)
        put("activity", activityClassName)
        put("resolution", "${widthPx}x${heightPx}")
        put("secure_window", isSecureWindow)
        put("timestamp_ms", timestampMs)
        put("element_count", elements.size)
        val arr = JSONArray()
        elements.take(maxElements).forEach { arr.put(it.toJson()) }
        put("elements", arr)
    }

    fun compactSummary(): String = buildString {
        append("Screen $screenId (v$version) | app=$packageName")
        if (activityClassName.isNotBlank()) append(" | activity=${activityClassName.substringAfterLast('.')}")
        if (isSecureWindow) append(" | SECURE_WINDOW")
        append(" | ${elements.size} elements")
    }
}

data class GestureResult(
    val success: Boolean,
    val action: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val message: String,
)

data class WindowState(
    val screenId: String = "screen_0",
    val version: Long = 0L,
    val packageName: String = "",
    val className: String = "",
    val widthPx: Int = 1080,
    val heightPx: Int = 2400,
    val updatedAtMs: Long = 0L,
)
