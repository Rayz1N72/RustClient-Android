package org.levimc.launcher.core.rustclient

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import org.levimc.launcher.R
import org.levimc.launcher.core.mods.inbuilt.overlay.InbuiltOverlayManager
import org.levimc.launcher.core.mods.inbuilt.nativemod.FpsMod
import org.levimc.launcher.preloader.PreloaderInput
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

    private val hudViews = HashMap<String, TextView>()
    private var hudRunning = false
    private var hudEditMode = false
    private var fpsReady = false
    private var reticleView: ReticleView? = null
    private var keystrokesView: KeystrokesView? = null
    private val pressedKeys = mutableSetOf<Int>()

    private val hudTick = object : Runnable {
        override fun run() {
            if (!hudRunning) return
            refreshHudValues()
            applyRuntimeVisibility()
            handler.postDelayed(this, 250L)
        }
    }

    fun attach() {
        current = this
        if (!RustCore.isAvailable()) return
        rebuildHud()
        refreshModuleOverlays()
        startHudLoop()
    }

    fun detach() {
        if (current === this) current = null
        hudRunning = false
        handler.removeCallbacks(hudTick)
        hudEditMode = false
        hudViews.values.forEach { safeRemove(it) }
        hudViews.clear()
        reticleView?.let { safeRemove(it) }
        keystrokesView?.let { safeRemove(it) }
        reticleView = null
        keystrokesView = null
        pressedKeys.clear()
    }

    /** Feeds a real touch press into the Rust CPS meter. */
    fun onTouchDown() {
        if (RustCore.isAvailable()) {
            RustCore.registerClick(SystemClock.elapsedRealtime())
        }
    }

    fun onHudConfigChanged() {
        rebuildHud()
    }

    fun onModuleToggle(moduleId: String, enabled: Boolean) {
        if (moduleId == "crosshair" || moduleId == "keystrokes") refreshModuleOverlays()
    }

    fun onModuleSettingChanged(moduleId: String) {
        if (moduleId == "crosshair" || moduleId == "keystrokes") refreshModuleOverlays()
    }

    /** Tracks real hardware keys before they are forwarded to the game. */
    fun onPhysicalKeyEvent(event: KeyEvent, allowPress: Boolean = true) {
        if (!RustCore.isAvailable()) return
        val key = event.keyCode
        if (key !in KEYSTROKE_KEYS) return
        val changed = when (event.action) {
            KeyEvent.ACTION_DOWN -> if (allowPress && RustCore.isModuleEnabled("keystrokes")) {
                pressedKeys.add(key)
            } else false
            KeyEvent.ACTION_UP -> pressedKeys.remove(key)
            else -> false
        }
        if (changed) keystrokesView?.configure(readOverlaySettings("keystrokes"), pressedKeys)
    }

    fun onPointerButtonState(buttonState: Int) {
        if (!RustCore.isAvailable() || !RustCore.isModuleEnabled("keystrokes")) return
        var changed = false
        listOf(MotionEvent.BUTTON_PRIMARY to KeyEvent.KEYCODE_BUTTON_1,
            MotionEvent.BUTTON_SECONDARY to KeyEvent.KEYCODE_BUTTON_2).forEach { (button, key) ->
            val down = buttonState and button != 0
            changed = if (down) pressedKeys.add(key) || changed else pressedKeys.remove(key) || changed
        }
        if (changed) keystrokesView?.configure(readOverlaySettings("keystrokes"), pressedKeys)
    }

    private fun refreshModuleOverlays() {
        if (!RustCore.isAvailable()) return
        updateReticle(RustCore.isModuleEnabled("crosshair"))
        updateKeystrokes(RustCore.isModuleEnabled("keystrokes"))
        applyRuntimeVisibility()
    }

    private fun updateReticle(enabled: Boolean) {
        if (!enabled) {
            reticleView?.let { safeRemove(it) }
            reticleView = null
            return
        }
        val view = reticleView ?: ReticleView(activity).also { reticleView = it }
        view.configure(readOverlaySettings("crosshair"))
        if (view.parent == null) {
            val side = dp(144f)
            val metrics = activity.resources.displayMetrics
            val params = WindowManager.LayoutParams(
                side, side, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (metrics.widthPixels - side) / 2
                y = (metrics.heightPixels - side) / 2
                token = activity.window.decorView.windowToken
            }
            safeAdd(view, params)
        }
    }

    private fun updateKeystrokes(enabled: Boolean) {
        if (!enabled) {
            keystrokesView?.let { safeRemove(it) }
            keystrokesView = null
            pressedKeys.clear()
            return
        }
        val view = keystrokesView ?: KeystrokesView(activity).also { keystrokesView = it }
        view.configure(readOverlaySettings("keystrokes"), pressedKeys)
        if (view.parent == null) {
            val width = dp(224f)
            val height = dp(280f)
            val metrics = activity.resources.displayMetrics
            val params = WindowManager.LayoutParams(
                width, height, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(18f)
                y = (metrics.heightPixels - height - dp(28f)).coerceAtLeast(dp(24f))
                token = activity.window.decorView.windowToken
            }
            safeAdd(view, params)
        }
    }

    private fun readOverlaySettings(moduleId: String): OverlaySettings {
        fun int(key: String, fallback: Int): Int =
            (RustCore.moduleSetting(moduleId, key, fallback) as? Number)?.toInt() ?: fallback
        fun bool(key: String, fallback: Boolean): Boolean =
            RustCore.moduleSetting(moduleId, key, fallback) as? Boolean ?: fallback
        fun text(key: String, fallback: String): String =
            RustCore.moduleSetting(moduleId, key, fallback) as? String ?: fallback
        return OverlaySettings(
            size = int("size", 32),
            thickness = int("thickness", 3),
            gap = int("gap", 6),
            color = int("color", if (moduleId == "crosshair") Color.WHITE else Color.parseColor("#B6A2E3")),
            shape = text("shape", "plus"),
            outline = bool("outline", true),
            mouseButtons = bool("mouse_buttons", true)
        )
    }

    private fun rebuildHud() {
        hudViews.values.forEach { safeRemove(it) }
        hudViews.clear()
        RustCore.hudSnapshot().forEach { value ->
            // The editor must expose every HUD item, including disabled items.
            // During gameplay only enabled values are rendered.
            if (!hudEditMode && (!value.enabled || !value.available)) return@forEach
            val text = TextView(activity).apply {
                text = if (value.enabled) value.value
                else "✦ ${value.label}  •  OFF  •  tap to enable"
                setTextColor(Color.parseColor("#F5F3FF"))
                setTypeface(Typeface.create("monospace", Typeface.NORMAL))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * value.scale)
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                background = hudBackground(value.style)
                alpha = if (value.enabled) 1f else 0.72f
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    if (!hudEditMode) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0,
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
            if (hudEditMode) text.setOnTouchListener { _, event ->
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
                        if (!value.enabled && hudEditMode) {
                            RustCore.setModuleEnabled(value.id, true)
                        } else {
                            RustCore.setHudElement(
                                value.id, params.x, params.y,
                                (value.scale * 100).toInt(), value.style
                            )
                        }
                        if (hudEditMode) onHudConfigChanged()
                        true
                    }
                    else -> false
                }
            }
            safeAdd(text, params)
            hudViews[value.id] = text
        }
        if (hudEditMode) {
            // Crosshair and Keystrokes are custom overlays rather than HudValue
            // entries. Give them explicit, draggable editor markers so they can
            // never disappear from the HUD editor.
            addHudEditorMarker("crosshair", "Crosshair", dp(24f), dp(260f))
            addHudEditorMarker("keystrokes", "Keystrokes", dp(24f), dp(318f))
        }
        applyRuntimeVisibility()
    }

    private fun addHudEditorMarker(id: String, label: String, x: Int, y: Int) {
        val marker = TextView(activity).apply {
            text = "✦ $label  •  ${if (RustCore.isModuleEnabled(id)) "ON" else "OFF"}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = roundedHudEditorMarker()
        }
        val markerParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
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
        var startX = x
        var startY = y
        marker.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = markerParams.x
                    startY = markerParams.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    markerParams.x = (startX + event.rawX - downX).toInt().coerceAtLeast(0)
                    markerParams.y = (startY + event.rawY - downY).toInt().coerceAtLeast(0)
                    safeUpdate(marker, markerParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    RustCore.setModuleEnabled(id, true)
                    refreshModuleOverlays()
                    onHudConfigChanged()
                    true
                }
                else -> false
            }
        }
        safeAdd(marker, markerParams)
        hudViews["editor:$id"] = marker
    }

    private fun roundedHudEditorMarker(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(18f).toFloat()
        setColor(Color.parseColor("#E615141F"))
        setStroke(dp(1f), Color.parseColor("#A78BFA"))
    }

    /** True only while the in-game HUD is active (no menu, no pause) - the same
     *  signal InbuiltOverlayManager uses for the Java overlays. Keeps the Rust HUD
     *  hidden on waiting/login screens and in the lobby. */
    private fun isInGame(): Boolean = runCatching {
        PreloaderInput.isHudScreenOpen() &&
            !PreloaderInput.isShowingMenu() &&
            !PreloaderInput.isPauseMenuOpen()
    }.getOrDefault(false)

    private fun applyRuntimeVisibility() {
        val visibility = if (hudEditMode || isInGame()) View.VISIBLE else View.GONE
        hudViews.values.forEach { if (it.visibility != visibility) it.visibility = visibility }
        reticleView?.let { if (it.visibility != visibility) it.visibility = visibility }
        keystrokesView?.let { if (it.visibility != visibility) it.visibility = visibility }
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
            val v = hudViews[value.id] ?: return@forEach
            if (value.available) { v.text = value.value; v.visibility = View.VISIBLE }
            else if (!hudEditMode) v.visibility = View.GONE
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

    private data class OverlaySettings(
        val size: Int,
        val thickness: Int,
        val gap: Int,
        val color: Int,
        val shape: String,
        val outline: Boolean,
        val mouseButtons: Boolean
    )

    private inner class ReticleView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.SQUARE }
        private var settings = readOverlaySettings("crosshair")

        fun configure(value: OverlaySettings) {
            settings = value
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val centerX = width / 2f
            val centerY = height / 2f
            val half = dp(settings.size / 2f).toFloat()
            val gap = dp(settings.gap.toFloat()).toFloat()
            val stroke = dp(settings.thickness.toFloat()).toFloat()
            paint.style = Paint.Style.STROKE
            if (settings.outline) {
                paint.color = Color.BLACK
                paint.strokeWidth = stroke + dp(2f)
                drawReticle(canvas, centerX, centerY, half, gap)
            }
            paint.color = settings.color
            paint.strokeWidth = stroke
            drawReticle(canvas, centerX, centerY, half, gap)
        }

        private fun drawReticle(canvas: Canvas, x: Float, y: Float, half: Float, gap: Float) {
            when (settings.shape) {
                "dot" -> {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(x, y, dp(settings.thickness / 2f).toFloat().coerceAtLeast(1f), paint)
                    paint.style = Paint.Style.STROKE
                }
                "circle" -> canvas.drawCircle(x, y, half.coerceAtLeast(1f), paint)
                "cross" -> {
                    canvas.drawLine(x - half, y - half, x + half, y + half, paint)
                    canvas.drawLine(x - half, y + half, x + half, y - half, paint)
                }
                else -> {
                    canvas.drawLine(x - half, y, x - gap, y, paint)
                    canvas.drawLine(x + gap, y, x + half, y, paint)
                    canvas.drawLine(x, y - half, x, y - gap, paint)
                    canvas.drawLine(x, y + gap, x, y + half, paint)
                }
            }
        }
    }

    private inner class KeystrokesView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var settings = readOverlaySettings("keystrokes")
        private var down = emptySet<Int>()

        fun configure(value: OverlaySettings, pressed: Set<Int>) {
            settings = value
            down = pressed.toSet()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val key = dp(settings.size.toFloat()).toFloat()
            val spacing = dp(5f).toFloat()
            val left = (width - (key * 3f + spacing * 2f)) / 2f
            drawKey(canvas, left + key + spacing, 0f, key, key, "W", KeyEvent.KEYCODE_W)
            drawKey(canvas, left, key + spacing, key, key, "A", KeyEvent.KEYCODE_A)
            drawKey(canvas, left + key + spacing, key + spacing, key, key, "S", KeyEvent.KEYCODE_S)
            drawKey(canvas, left + (key + spacing) * 2f, key + spacing, key, key, "D", KeyEvent.KEYCODE_D)
            drawKey(canvas, left, (key + spacing) * 2f, key * 3f + spacing * 2f, key,
                "SPACE", KeyEvent.KEYCODE_SPACE)
            if (settings.mouseButtons) {
                val buttonWidth = (key * 3f + spacing) / 2f
                drawKey(canvas, left, (key + spacing) * 3f, buttonWidth, key, "LMB", KeyEvent.KEYCODE_BUTTON_1)
                drawKey(canvas, left + buttonWidth + spacing, (key + spacing) * 3f,
                    buttonWidth, key, "RMB", KeyEvent.KEYCODE_BUTTON_2)
            }
        }

        private fun drawKey(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, text: String, code: Int) {
            val active = code in down
            val rect = RectF(x, y, x + w, y + h)
            paint.style = Paint.Style.FILL
            paint.color = if (active) settings.color else Color.argb(218, 18, 17, 26)
            canvas.drawRoundRect(rect, dp(7f).toFloat(), dp(7f).toFloat(), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f).toFloat()
            paint.color = if (active) Color.WHITE else Color.argb(170, 139, 92, 246)
            canvas.drawRoundRect(rect, dp(7f).toFloat(), dp(7f).toFloat(), paint)
            paint.style = Paint.Style.FILL
            paint.color = if (active && settings.color == Color.WHITE) Color.BLACK else Color.WHITE
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(if (text == "SPACE") 10f else 12f).toFloat()
            canvas.drawText(text, rect.centerX(), rect.centerY() - (paint.ascent() + paint.descent()) / 2f, paint)
        }
    }

    private fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)

    fun setHudEditorMode(active: Boolean) { hudEditMode = active; rebuildHud() }

    companion object {
        @JvmStatic var current: RustClientOverlay? = null
            private set
        private val KEYSTROKE_KEYS = setOf(
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_BUTTON_2
        )
    }

    fun dp(value: Number): Int = dp(value.toFloat())
}
