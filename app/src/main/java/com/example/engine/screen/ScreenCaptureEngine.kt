package com.example.engine.screen

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.example.core.diagnostics.DiagnosticsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

private const val TAG = "ScreenCaptureEngine"

class ScreenCaptureEngine(private val context: Context) {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val _isSharing = MutableStateFlow(false)
    val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()

    private val _latestFrame = MutableStateFlow<Bitmap?>(null)
    val latestFrame: StateFlow<Bitmap?> = _latestFrame.asStateFlow()

    private var lastSampledAt = 0L
    private var lastPixelHash = 0

    fun start(
        resultCode: Int,
        resultData: Intent,
        fps: Int = 1,
        jpegQuality: Int = 70,
        onEncodedFrame: ((ByteArray, Bitmap) -> Unit)? = null,
    ): Boolean {
        stop()
        return try {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val proj = mgr.getMediaProjection(resultCode, resultData) ?: return false
            projection = proj

            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            val width = (metrics.widthPixels / 2).coerceIn(360, 720)
            val height = (metrics.heightPixels / 2).coerceIn(640, 1280)
            val density = metrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ ir ->
                val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val now = System.currentTimeMillis()
                    val minIntervalMs = 1000L / fps.coerceIn(1, 5)
                    if (now - lastSampledAt < minIntervalMs) return@setOnImageAvailableListener
                    lastSampledAt = now

                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val bmp = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    bmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
                    if (cropped !== bmp) bmp.recycle()

                    val hash = sampleQuickHash(cropped)
                    if (hash == lastPixelHash) return@setOnImageAvailableListener
                    lastPixelHash = hash

                    _latestFrame.value = cropped
                    DiagnosticsManager.incrementScreenFrame()

                    if (onEncodedFrame != null) {
                        val out = ByteArrayOutputStream()
                        cropped.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 95), out)
                        onEncodedFrame(out.toByteArray(), cropped)
                    }
                } finally {
                    img.close()
                }
            }, Handler(Looper.getMainLooper()))

            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stop()
                }
            }, Handler(Looper.getMainLooper()))

            virtualDisplay = proj.createVirtualDisplay(
                "NovaLiveScreen",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                Handler(Looper.getMainLooper())
            )
            _isSharing.value = true
            DiagnosticsManager.log("INFO", "ScreenShare", "Started ${width}x${height} @ ${fps}fps")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Screen share start failed", e)
            DiagnosticsManager.log("ERROR", "ScreenShare", e.localizedMessage ?: "Failed to start")
            stop()
            false
        }
    }

    fun stop() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        _isSharing.value = false
        _latestFrame.value = null
        lastPixelHash = 0
    }

    private fun sampleQuickHash(bitmap: Bitmap): Int {
        var h = 17
        val stepX = (bitmap.width / 8).coerceAtLeast(1)
        val stepY = (bitmap.height / 8).coerceAtLeast(1)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                h = 31 * h + bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return h
    }
}
