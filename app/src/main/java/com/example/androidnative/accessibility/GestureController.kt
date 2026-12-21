package com.example.androidnative.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Native Android Accessibility gesture engine supporting tap, double tap, long press,
 * swipe, scroll, drag, pinch, and multi-point custom paths with stale-screen guards.
 */
class GestureController(
    private val service: AccessibilityService,
    private val tracker: WindowStateTracker,
) {
    private fun resolveCoord(value: Float, maxSize: Int, normalized: Boolean): Float =
        (if (normalized) value * maxSize else value).coerceIn(1f, (maxSize - 1).coerceAtLeast(1).toFloat())

    suspend fun tap(
        x: Float,
        y: Float,
        normalized: Boolean = false,
        expectedScreenId: String? = null,
    ): GestureResult {
        if (!tracker.isScreenIdFresh(expectedScreenId)) {
            return GestureResult(false, "tap", x, y, "Rejected: screen changed since observation ($expectedScreenId != ${tracker.currentScreenId()}).")
        }
        val ws = tracker.windowState.value
        val rx = resolveCoord(x, ws.widthPx, normalized)
        val ry = resolveCoord(y, ws.heightPx, normalized)
        val path = Path().apply { moveTo(rx, ry) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        return dispatch("tap", rx, ry, GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun doubleTap(
        x: Float,
        y: Float,
        normalized: Boolean = false,
        expectedScreenId: String? = null,
    ): GestureResult {
        if (!tracker.isScreenIdFresh(expectedScreenId)) {
            return GestureResult(false, "double_tap", x, y, "Rejected: stale screen_id.")
        }
        val ws = tracker.windowState.value
        val rx = resolveCoord(x, ws.widthPx, normalized)
        val ry = resolveCoord(y, ws.heightPx, normalized)
        val p1 = Path().apply { moveTo(rx, ry) }
        val p2 = Path().apply { moveTo(rx, ry) }
        val desc = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p1, 0L, 50L))
            .addStroke(GestureDescription.StrokeDescription(p2, 120L, 50L))
            .build()
        return dispatch("double_tap", rx, ry, desc)
    }

    suspend fun longPress(
        x: Float,
        y: Float,
        durationMs: Long = 650L,
        normalized: Boolean = false,
        expectedScreenId: String? = null,
    ): GestureResult {
        if (!tracker.isScreenIdFresh(expectedScreenId)) {
            return GestureResult(false, "long_press", x, y, "Rejected: stale screen_id.")
        }
        val ws = tracker.windowState.value
        val rx = resolveCoord(x, ws.widthPx, normalized)
        val ry = resolveCoord(y, ws.heightPx, normalized)
        val path = Path().apply { moveTo(rx, ry) }
        val clampedDur = durationMs.coerceIn(450L, 3_000L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDur)
        return dispatch("long_press", rx, ry, GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun swipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 320L,
        normalized: Boolean = false,
        expectedScreenId: String? = null,
    ): GestureResult {
        if (!tracker.isScreenIdFresh(expectedScreenId)) {
            return GestureResult(false, "swipe", startX, startY, "Rejected: stale screen_id.")
        }
        val ws = tracker.windowState.value
        val sx = resolveCoord(startX, ws.widthPx, normalized)
        val sy = resolveCoord(startY, ws.heightPx, normalized)
        val ex = resolveCoord(endX, ws.widthPx, normalized)
        val ey = resolveCoord(endY, ws.heightPx, normalized)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val clampedDur = durationMs.coerceIn(100L, 1_500L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDur)
        return dispatch("swipe", ex, ey, GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun swipeDirection(direction: String, distanceFraction: Float = 0.55f): GestureResult {
        val frac = distanceFraction.coerceIn(0.15f, 0.85f)
        val half = frac / 2f
        return when (direction.lowercase()) {
            "up" -> swipe(0.5f, 0.5f + half, 0.5f, 0.5f - half, 320L, normalized = true)
            "down" -> swipe(0.5f, 0.5f - half, 0.5f, 0.5f + half, 320L, normalized = true)
            "left" -> swipe(0.5f + half, 0.5f, 0.5f - half, 0.5f, 280L, normalized = true)
            "right" -> swipe(0.5f - half, 0.5f, 0.5f + half, 0.5f, 280L, normalized = true)
            else -> GestureResult(false, "swipe", message = "Unsupported direction: $direction")
        }
    }

    suspend fun drag(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        holdMs: Long = 350L,
        moveMs: Long = 500L,
        normalized: Boolean = false,
    ): GestureResult {
        val ws = tracker.windowState.value
        val sx = resolveCoord(startX, ws.widthPx, normalized)
        val sy = resolveCoord(startY, ws.heightPx, normalized)
        val ex = resolveCoord(endX, ws.widthPx, normalized)
        val ey = resolveCoord(endY, ws.heightPx, normalized)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, holdMs.coerceIn(100L, 1_000L), moveMs.coerceIn(150L, 1_500L))
        return dispatch("drag", ex, ey, GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun pinch(
        centerX: Float = 0.5f,
        centerY: Float = 0.5f,
        zoomIn: Boolean = true,
        normalized: Boolean = true,
    ): GestureResult {
        val ws = tracker.windowState.value
        val cx = resolveCoord(centerX, ws.widthPx, normalized)
        val cy = resolveCoord(centerY, ws.heightPx, normalized)
        val near = ws.widthPx * 0.08f
        val far = ws.widthPx * 0.30f
        val p1 = Path().apply {
            if (zoomIn) {
                moveTo((cx - near).coerceAtLeast(10f), cy)
                lineTo((cx - far).coerceAtLeast(10f), cy)
            } else {
                moveTo((cx - far).coerceAtLeast(10f), cy)
                lineTo((cx - near).coerceAtLeast(10f), cy)
            }
        }
        val p2 = Path().apply {
            if (zoomIn) {
                moveTo((cx + near).coerceAtMost(ws.widthPx - 10f), cy)
                lineTo((cx + far).coerceAtMost(ws.widthPx - 10f), cy)
            } else {
                moveTo((cx + far).coerceAtMost(ws.widthPx - 10f), cy)
                lineTo((cx + near).coerceAtMost(ws.widthPx - 10f), cy)
            }
        }
        val desc = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p1, 0L, 380L))
            .addStroke(GestureDescription.StrokeDescription(p2, 0L, 380L))
            .build()
        return dispatch(if (zoomIn) "pinch_out" else "pinch_in", cx, cy, desc)
    }

    suspend fun customPath(points: List<Pair<Float, Float>>, durationMs: Long = 500L, normalized: Boolean = false): GestureResult {
        if (points.size < 2) {
            return GestureResult(false, "custom_gesture", message = "At least 2 points are required.")
        }
        val ws = tracker.windowState.value
        val path = Path().apply {
            val first = points.first()
            moveTo(resolveCoord(first.first, ws.widthPx, normalized), resolveCoord(first.second, ws.heightPx, normalized))
            points.drop(1).forEach { (px, py) ->
                lineTo(resolveCoord(px, ws.widthPx, normalized), resolveCoord(py, ws.heightPx, normalized))
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(100L, 2_500L))
        val last = points.last()
        return dispatch("custom_gesture", last.first, last.second, GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatch(
        action: String,
        x: Float,
        y: Float,
        description: GestureDescription,
    ): GestureResult = suspendCancellableCoroutine { cont ->
        tracker.markAgentAction()
        val dispatched = runCatching {
            service.dispatchGesture(
                description,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) {
                            cont.resume(GestureResult(true, action, x, y, "$action completed at (${x.toInt()}, ${y.toInt()})"))
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) {
                            cont.resume(GestureResult(false, action, x, y, "$action was cancelled by Android."))
                        }
                    }
                },
                null
            )
        }.getOrDefault(false)

        if (!dispatched && cont.isActive) {
            cont.resume(GestureResult(false, action, x, y, "Failed to dispatch $action gesture."))
        }
    }
}
