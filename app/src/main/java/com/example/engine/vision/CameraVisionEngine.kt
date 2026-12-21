package com.example.engine.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import com.example.core.diagnostics.DiagnosticsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

class CameraVisionEngine {
    private val _latestFrame = MutableStateFlow<Bitmap?>(null)
    val latestFrame: StateFlow<Bitmap?> = _latestFrame.asStateFlow()

    private val _useFrontCamera = MutableStateFlow(false)
    val useFrontCamera: StateFlow<Boolean> = _useFrontCamera.asStateFlow()

    private var lastSampledAt = 0L

    fun toggleCameraFacing() {
        _useFrontCamera.value = !_useFrontCamera.value
    }

    fun submitFrame(
        bitmap: Bitmap,
        rotationDegrees: Int,
        fps: Int = 1,
        jpegQuality: Int = 72,
        onEncodedFrame: ((ByteArray, Bitmap) -> Unit)? = null,
    ) {
        val minIntervalMs = (1000L / fps.coerceIn(1, 5))
        val now = System.currentTimeMillis()
        if (now - lastSampledAt < minIntervalMs) return
        lastSampledAt = now

        val rotated = rotateIfNeeded(bitmap, rotationDegrees)
        val scaled = scaleDown(rotated, maxDimension = 768)
        _latestFrame.value = scaled
        DiagnosticsManager.incrementVisionFrame()

        if (onEncodedFrame != null) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 95), out)
            onEncodedFrame(out.toByteArray(), scaled)
        }
    }

    fun clear() {
        _latestFrame.value = null
    }

    private fun rotateIfNeeded(src: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return src
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun scaleDown(src: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDimension) return src
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
