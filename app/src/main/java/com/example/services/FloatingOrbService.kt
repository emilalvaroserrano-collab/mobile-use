package com.example.services

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.R

/**
 * Upgraded floating agent orb overlay with draggable anchor, live state indicator ring,
 * and expandable quick control panel (Open Live, Return to Chat, Pause/Cancel, Emergency Stop).
 */
class FloatingOrbService : Service() {
    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var panelView: LinearLayout? = null
    private var orbIcon: ImageView? = null
    private var statusText: TextView? = null
    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val d = resources.displayMetrics.density
        val sizePx = (56 * d).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding((12 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28 * d
                setColor(Color.parseColor("#E60F172A"))
                setStroke((1 * d).toInt(), Color.parseColor("#475569"))
            }
        }

        val status = TextView(this).apply {
            text = currentStatusLabel
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, 0, (10 * d).toInt(), 0)
        }
        statusText = status
        panel.addView(status)

        panel.addView(makeChip("Live", "#0EA5E9", d) {
            openMainActivity(openLive = true)
            togglePanel(false)
        })
        panel.addView(makeChip("Chat", "#334155", d) {
            openMainActivity(openLive = false)
            togglePanel(false)
        })
        panel.addView(makeChip("Stop", "#EF4444", d) {
            onEmergencyStopCallback?.invoke()
            status.text = "Stopped"
            togglePanel(false)
        })

        val orb = ImageView(this).apply {
            setImageResource(R.drawable.nova_app_icon_1797831611076)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = orbRingDrawable(d, "#38BDF8")
            contentDescription = "Nova Live agent orb"
        }
        orbIcon = orb

        container.addView(panel)
        val orbParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
            marginStart = (6 * d).toInt()
        }
        container.addView(orb, orbParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * d).toInt()
            y = (160 * d).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) moved = true
                    params.x = (initialX + dx).coerceAtLeast(0)
                    params.y = (initialY + dy).coerceAtLeast(0)
                    wm.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel(!isExpanded)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(container, params)
        rootContainer = container
        panelView = panel
        activeInstance = this
    }

    private fun togglePanel(expand: Boolean) {
        isExpanded = expand
        panelView?.visibility = if (expand) View.VISIBLE else View.GONE
        statusText?.text = currentStatusLabel
        rootContainer?.let { runCatching { windowManager?.updateViewLayout(it, it.layoutParams) } }
    }

    private fun makeChip(label: String, hexColor: String, density: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * density
                setColor(Color.parseColor(hexColor))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun orbRingDrawable(density: Float, hexStroke: String): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke((2.5f * density).toInt(), Color.parseColor(hexStroke))
            setColor(Color.parseColor("#0B1120"))
        }

    private fun updateVisualState(label: String, hexRing: String) {
        statusText?.post {
            statusText?.text = label
            orbIcon?.background = orbRingDrawable(resources.displayMetrics.density, hexRing)
        }
    }

    private fun openMainActivity(openLive: Boolean) {
        val open = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_LIVE, openLive)
        }
        startActivity(open)
    }

    override fun onDestroy() {
        activeInstance = null
        rootContainer?.let { runCatching { windowManager?.removeView(it) } }
        rootContainer = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_LIVE = "extra_open_live"

        @Volatile
        private var activeInstance: FloatingOrbService? = null

        @Volatile
        private var currentStatusLabel: String = "Ready"

        var onEmergencyStopCallback: (() -> Unit)? = null

        fun updateStatus(label: String, isBusy: Boolean = false, isError: Boolean = false) {
            currentStatusLabel = label
            val color = when {
                isError -> "#EF4444"
                isBusy -> "#10B981"
                else -> "#38BDF8"
            }
            activeInstance?.updateVisualState(label, color)
        }

        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) {
                context.startService(Intent(context, FloatingOrbService::class.java))
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOrbService::class.java))
        }
    }
}
