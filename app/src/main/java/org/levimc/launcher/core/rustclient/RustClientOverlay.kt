package org.levimc.launcher.core.rustclient

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import org.levimc.launcher.R
import org.levimc.launcher.core.mods.inbuilt.overlay.InbuiltOverlayManager
import org.levimc.launcher.core.mods.inbuilt.nativemod.FpsMod
import org.levimc.launcher.rust.RustCore

/**
 * Real in-game RUST CLIENT layer.
 *
 * Minecraft is hosted inside this launcher process by [MinecraftActivity], so these
 * views live on the game's own window (TYPE_APPLICATION_PANEL with the activity
 * token). They are never global overlays above other apps: when the game activity
 * is destroyed the layer is removed with it.
 */
class RustClientOverlay(
    private val activity: Activity,
    private val overlayManager: InbuiltOverlayManager?
) {
    private val windowManager = activity.getSystemService(Activity.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val density = activity.resources.displayMetrics.density

    private var buttonView: View? = null
    private var buttonParams: WindowManager.LayoutParams? = null
    private var gui: RustClickGuiOverlay? = null
    private val hudViews = HashMap<String, TextView>()
    private var hudRunning = false
    private var fpsReady = false

    private val hudTick = object : Runnable {
        override fun run() {
            if (!hudRunning) return
            refreshHudValues()
            handler.postDelayed(this, 250L)
        }
    }

    fun attach() {
        if (!RustCore.isAvailable()) return
        showButton()
        rebuildHud()
        startHudLoop()
    }

    fun detach() {
        hudRunning = false
        handler.removeCallbacks(hudTick)
        gui?.hide()
        gui = null
        buttonView?.let { safeRemove(it) }
        buttonView = null
        buttonParams = null
        hudViews.values.forEach { safeRemove(it) }
        hudViews.clear()
    }

    /** Feeds a real touch press into the Rust CPS meter. */
    fun onTouchDown() {
        if (RustCore.isAvailable()) {
            RustCore.registerClick(SystemClock.elapsedRealtime())
        }
    }

    private fun showButton() {
        if (buttonView != null) return
        val size = dp(52)
        val view = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#A78BFA"), Color.parseColor("#5B21B6"))
                setStroke(dp(1.5f), Color.parseColor("#A78BFA"))
            }
            elevation = dp(6f).toFloat()
        }
        val label = TextView(activity).apply {
            text = "R"
            setTextColor(Color.WHITE)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
        }
        view.addView(label, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))

        val metrics = activity.resources.displayMetrics
        val config = RustCore.config()
        val savedX = config?.optInt("button_x", -1) ?: -1
        val savedY = config?.optInt("button_y", -1) ?: -1
        val x = if (savedX >= 0) savedX else metrics.widthPixels - dp(72)
        val y = if (savedY >= 0) savedY else metrics.heightPixels / 3

        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            token = activity.window.decorView.windowToken
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (Math.abs(dx) > dp(8f) || Math.abs(dy) > dp(8f)) dragged = true
                    if (dragged) {
                        params.x = (startX + dx.toInt()).coerceAtLeast(0)
                        params.y = (startY + dy.toInt()).coerceAtLeast(0)
                        safeUpdate(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragged) {
                        RustCore.setIngameButton(true, params.x, params.y, dp(52) / density.toInt())
                    } else {
                        openGui()
                    }
                    true
                }
                else -> false
            }
        }
        safeAdd(view, params)
        buttonView = view
        buttonParams = params
    }

    private fun openGui() {
        val overlay = gui ?: RustClickGuiOverlay(activity, overlayManager, this).also { gui = it }
        overlay.show()
    }

    fun onHudConfigChanged() {
        rebuildHud()
    }

    private fun rebuildHud() {
        hudViews.values.forEach { safeRemove(it) }
        hudViews.clear()
        RustCore.hudSnapshot().forEach { value ->
            if (!value.enabled) return@forEach
            val text = TextView(activity).apply {
                text = value.value
                setTextColor(Color.parseColor("#F5F3FF"))
                setTypeface(Typeface.create("monospace", Typeface.NORMAL))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * value.scale)
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                background = hudBackground(value.style)
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = value.x
                y = value.y
                token = activity.window.decorView.windowToken
            }
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            text.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (startX + (event.rawX - downX).toInt()).coerceAtLeast(0)
                        params.y = (startY + (event.rawY - downY).toInt()).coerceAtLeast(0)
                        safeUpdate(text, params)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        RustCore.setHudElement(
                            value.id, params.x, params.y,
                            (value.scale * 100).toInt(), value.style
                        )
                        true
                    }
                    else -> false
                }
            }
            safeAdd(text, params)
            hudViews[value.id] = text
        }
    }

    private fun startHudLoop() {
        if (hudRunning) return
        hudRunning = true
        if (!fpsReady) {
            fpsReady = runCatching { FpsMod.init() }.getOrDefault(false)
        }
        handler.post(hudTick)
    }

    private fun refreshHudValues() {
        if (hudViews.isEmpty()) return
        if (fpsReady) {
            val fps = runCatching { FpsMod.nativeGetFps() }.getOrDefault(0)
            RustCore.setFps(fps)
        }
        RustCore.sampleCps(SystemClock.elapsedRealtime())
        RustCore.hudSnapshot().forEach { value ->
            hudViews[value.id]?.text = value.value
        }
    }

    private fun hudBackground(style: String): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        when (style) {
            "minimal" -> {
                setColor(Color.TRANSPARENT)
            }
            "outline" -> {
                setColor(Color.parseColor("#6609090F"))
                setStroke(dp(1f), Color.parseColor("#8B5CF6"))
            }
            else -> {
                setColor(Color.parseColor("#CC15141F"))
                setStroke(dp(1f), Color.parseColor("#66302842"))
            }
        }
    }

    private fun safeAdd(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
        }
    }

    private fun safeUpdate(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun safeRemove(view: View) {
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    fun dp(value: Number): Int = (value.toFloat() * density).toInt().coerceAtLeast(1)
}
