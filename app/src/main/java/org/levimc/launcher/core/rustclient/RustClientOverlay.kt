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
import org.levimc.launcher.core.mods.inbuilt.manager.InbuiltModManager
import org.levimc.launcher.core.mods.inbuilt.model.ModIds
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
    private val settingsListener = Runnable {
        handler.post { rebuildHud(); refreshModuleOverlays() }
    }
    private val hiddenHudIds = mutableSetOf<String>()
    private val hudOpacityCache = HashMap<String, Int>()
    private var reachDecimals = 1
    private var coordsAxisLabels = true
    private var keystrokesSettings: OverlaySettings? = null

    private val hudTick = object : Runnable {
        override fun run() {
            if (!hudRunning) return
            refreshHudValues()
            applyRuntimeVisibility()
            handler.postDelayed(this, 250L)
        }
    }

    /** BUG 6: config_autosave interval_seconds drives a real periodic flush. */
    private val autosaveTick = object : Runnable {
        override fun run() {
            if (!hudRunning) return
            var delay = 5000L
            if (RustCore.isAvailable() && RustCore.isModuleEnabled("config_autosave")) {
                val interval = RustOverlaySettings.getInt("config_autosave", "interval_seconds", 30).coerceIn(5, 60)
                RustCore.save()
                delay = interval * 1000L
            }
            handler.postDelayed(this, delay)
        }
    }

    fun attach() {
        current = this
        RustOverlaySettings.init(activity)
        RustOverlaySettings.addListener(settingsListener)
        if (!RustCore.isAvailable()) return
        rebuildHud()
        refreshModuleOverlays()
        startHudLoop()
        HudDataBridge.start()
    }

    fun detach() {
        if (current === this) current = null
        RustOverlaySettings.removeListener(settingsListener)
        HudDataBridge.stop()
        hudRunning = false
        handler.removeCallbacks(hudTick)
        handler.removeCallbacks(autosaveTick)
        hiddenHudIds.clear()
        hudOpacityCache.clear()
        keystrokesSettings = null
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
        // BUG 1: every toggle rebuilds the HUD so newly enabled elements
        // (fps, ping, coords, reach, ...) appear immediately in game.
        rebuildHud()
    }

    fun onModuleSettingChanged(moduleId: String) {
        if (moduleId == "crosshair" || moduleId == "keystrokes") refreshModuleOverlays()
        rebuildHud()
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
        val side = dp(144f)
        val metrics = activity.resources.displayMetrics
        val defX = (metrics.widthPixels - side) / 2
        val defY = (metrics.heightPixels - side) / 2
        val px = RustOverlaySettings.getInt("crosshair", "position_x", defX)
        val py = RustOverlaySettings.getInt("crosshair", "position_y", defY)
        if (view.parent == null) {
            val params = WindowManager.LayoutParams(
                side, side, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = px
                y = py
                token = activity.window.decorView.windowToken
            }
            safeAdd(view, params)
        } else {
            (view.layoutParams as? WindowManager.LayoutParams)?.let { lp ->
                if (lp.x != px || lp.y != py) {
                    lp.x = px
                    lp.y = py
                    safeUpdate(view, lp)
                }
            }
        }
    }

    private fun updateKeystrokes(enabled: Boolean) {
        if (!enabled) {
            keystrokesView?.let { safeRemove(it) }
            keystrokesView = null
            keystrokesSettings = null
            pressedKeys.clear()
            return
        }
        val view = keystrokesView ?: KeystrokesView(activity).also { keystrokesView = it }
        val settings = readOverlaySettings("keystrokes")
        keystrokesSettings = settings
        view.configure(settings, pressedKeys)
        val width = dp(224f)
        val height = dp(280f)
        val metrics = activity.resources.displayMetrics
        val defX = dp(18f)
        val defY = (metrics.heightPixels - height - dp(28f)).coerceAtLeast(dp(24f))
        val px = RustOverlaySettings.getInt("keystrokes", "position_x", defX)
        val py = RustOverlaySettings.getInt("keystrokes", "position_y", defY)
        if (view.parent == null) {
            val params = WindowManager.LayoutParams(
                width, height, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = px
                y = py
                token = activity.window.decorView.windowToken
            }
            safeAdd(view, params)
        } else {
            (view.layoutParams as? WindowManager.LayoutParams)?.let { lp ->
                if (lp.x != px || lp.y != py) {
                    lp.x = px
                    lp.y = py
                    safeUpdate(view, lp)
                }
            }
        }
    }

    private fun readOverlaySettings(moduleId: String): OverlaySettings {
        fun int(key: String, fallback: Int): Int = RustOverlaySettings.getInt(moduleId, key, fallback)
        fun bool(key: String, fallback: Boolean): Boolean = RustOverlaySettings.getBool(moduleId, key, fallback)
        fun text(key: String, fallback: String): String = RustOverlaySettings.getString(moduleId, key, fallback)
        fun color(key: String, fallback: Int): Int = RustOverlaySettings.getColor(moduleId, key, fallback)
        val crosshair = moduleId == "crosshair"
        return OverlaySettings(
            size = int("size", if (crosshair) 6 else 24),
            thickness = int("thickness", 2),
            gap = int("gap", 2),
            color = color("color", if (crosshair) Color.WHITE else Color.parseColor("#B6A2E3")),
            shape = text("shape", "plus"),
            outline = bool("outline", true),
            mouseButtons = bool("mouse_buttons", false),
            opacity = int("opacity", 100).coerceIn(10, 100),
            backgroundOpacity = int("background_opacity", 40).coerceIn(0, 100),
            textOpacity = int("text_opacity", 100).coerceIn(10, 100),
            highlightColor = color("highlight_color", if (crosshair) Color.WHITE else Color.parseColor("#4CAF50")),
            showTouch = bool("show_touch", true)
        )
    }

    private fun rebuildHud() {
        hudViews.values.forEach { safeRemove(it) }
        hudViews.clear()
        hiddenHudIds.clear()
        hudOpacityCache.clear()
        reachDecimals = RustOverlaySettings.getInt("reach", "decimals", 1).coerceIn(0, 3)
        coordsAxisLabels = RustOverlaySettings.getBool("coords", "show_axis_labels", true)
        RustCore.hudSnapshot().forEach { value ->
            hudOpacityCache[value.id] =
                RustOverlaySettings.getInt(value.id, "opacity", 100).coerceIn(10, 100)
            // v1.8.63: the MODULE toggle is authoritative. The native HUD-config
            // `enabled` flag defaults to fps-only and is never synced to modules,
            // so relying on it hid ping/reach/coords even when enabled.
            val enabled = RustCore.isModuleEnabled(value.id)
            // Editor exposes every HUD item; gameplay renders every enabled module
            // even before live data arrives (native supplies a "--" placeholder).
            if (!hudEditMode && !enabled) return@forEach
            if (!hudEditMode && isJavaCardActive(value.id)) return@forEach
            val live = value.available
            val text = TextView(activity).apply {
                text = when {
                    !enabled -> "✦ ${value.label}  •  OFF  •  tap to enable"
                    live -> formatHudText(value.id, value.value)
                    else -> displayHudText(value)
                }
                setTextColor(Color.parseColor("#F5F3FF"))
                setTypeface(Typeface.create("monospace", Typeface.NORMAL))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * value.scale)
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                background = hudBackground(value.style, value.id)
                alpha = moduleOpacity(value.id, enabled) * (if (enabled && !live) 0.6f else 1f)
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
                        val moved = Math.abs(params.x - startX) > dp(6f) ||
                            Math.abs(params.y - startY) > dp(6f)
                        if (!moved) {
                            showHudItemEditor(value.id, value.label, true)
                        } else {
                            RustCore.setHudElement(
                                value.id, params.x, params.y,
                                (value.scale * 100).toInt(), value.style
                            )
                            RustCore.setModuleSetting(value.id, "position_x", params.x)
                            RustCore.setModuleSetting(value.id, "position_y", params.y)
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
            addHudEditorMarker("crosshair", "Crosshair", dp(24f), dp(260f))
            addHudEditorMarker("keystrokes", "Keystrokes", dp(24f), dp(318f))
            var markerY = dp(376f)
            RustCore.modules().forEach { def ->
                val id = def.id
                if (id == "crosshair" || id == "keystrokes") return@forEach
                if (hudViews.containsKey(id) || hudViews.containsKey("editor:$id")) return@forEach
                addHudEditorMarker(id, def.name, dp(24f), markerY)
                markerY += dp(44f)
            }
        }
        applyRuntimeVisibility()
    }

    private fun addHudEditorMarker(id: String, label: String, x: Int, y: Int) {
        val px = RustOverlaySettings.getInt(id, "position_x", x)
        val py = RustOverlaySettings.getInt(id, "position_y", y)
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
            this.x = px
            this.y = py
            token = activity.window.decorView.windowToken
        }
        var downX = 0f
        var downY = 0f
        var startX = px
        var startY = py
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
                    val moved = Math.abs(markerParams.x - startX) > dp(6f) ||
                        Math.abs(markerParams.y - startY) > dp(6f)
                    if (moved) {
                        // BUG 2: dragging a marker persists the module position.
                        RustCore.setModuleSetting(id, "position_x", markerParams.x)
                        RustCore.setModuleSetting(id, "position_y", markerParams.y)
                        RustCore.setHudElement(id, markerParams.x, markerParams.y, 100, "glass")
                        RustCore.save()
                    } else {
                        showHudItemEditor(id, label, false)
                    }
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
        val inGame = isInGame()
        hudViews.forEach { (id, view) ->
            val visible = hudEditMode || (inGame && id !in hiddenHudIds)
            val target = if (visible) View.VISIBLE else View.GONE
            if (view.visibility != target) view.visibility = target
        }
        val visibility = if (hudEditMode || inGame) View.VISIBLE else View.GONE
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
        handler.post(autosaveTick)
    }

    private fun refreshHudValues() {
        if (fpsReady) {
            val fps = runCatching { FpsMod.nativeGetFps() }.getOrDefault(0)
            RustCore.setFps(fps)
        }
        RustCore.sampleCps(SystemClock.elapsedRealtime())
        var needsRebuild = false
        RustCore.hudSnapshot().forEach { value ->
            val enabled = RustCore.isModuleEnabled(value.id)
            val javaActive = isJavaCardActive(value.id)
            // v1.8.63: only disabled modules / active Java cards are suppressed.
            // An enabled module stays visible even without live data (placeholder).
            val suppress = !enabled || javaActive
            if (suppress) hiddenHudIds.add(value.id) else hiddenHudIds.remove(value.id)
            val v = hudViews[value.id]
            if (v == null) {
                if (!hudEditMode && enabled && !javaActive) needsRebuild = true
                return@forEach
            }
            when {
                !enabled && hudEditMode -> {
                    v.text = "✦ ${value.label}  •  OFF  •  tap to enable"
                    v.alpha = moduleOpacity(value.id, false)
                }
                enabled -> {
                    v.text = displayHudText(value)
                    v.alpha = moduleOpacity(value.id, true) * (if (value.available) 1f else 0.6f)
                }
            }
        }
        if (needsRebuild) rebuildHud()
    }

    /** BUG 5: the Java FPS/CPS overlay cards own the screen when active. */
    private fun isJavaCardActive(rustId: String): Boolean {
        val javaId = when (rustId) {
            "fps" -> ModIds.FPS_DISPLAY
            "cps" -> ModIds.CPS_DISPLAY
            else -> return false
        }
        return try {
            overlayManager?.isModActive(javaId)
                ?: InbuiltModManager.getInstance(activity).resolveInbuiltModEnabled(javaId, false)
        } catch (e: Exception) {
            false
        }
    }

    private fun moduleOpacity(moduleId: String, enabled: Boolean): Float {
        val percent = hudOpacityCache[moduleId] ?: 100
        val base = percent / 100f
        return if (enabled) base else base * 0.72f
    }

    /** v1.8.65: honest placeholder text when a HUD element has no live data. */
    private fun displayHudText(value: RustCore.HudValue): String {
        if (value.available) return formatHudText(value.id, value.value)
        return when (value.id) {
            "ping" -> when {
                HudDataBridge.isLocalWorld() -> "${value.label}  ·  Yerel"
                HudDataBridge.hasAddress() -> "${value.label}  ·  ${value.value}"
                else -> "${value.label}  ·  adres yok"
            }
            "coords", "reach" -> "${value.label}  ·  veri kaynağı yok"
            else -> "${value.label}  ·  ${value.value}"
        }
    }

    /** BUG 6: Java-side formatting for reach decimals / coords axis labels. */
    private fun formatHudText(id: String, raw: String): String {
        if (!RustCore.isAvailable()) return raw
        return when (id) {
            "reach" -> Regex("\\d+\\.\\d+").replace(raw) { m ->
                runCatching { String.format(java.util.Locale.US, "%.${reachDecimals}f", m.value.toDouble()) }
                    .getOrDefault(m.value)
            }
            "coords" -> if (coordsAxisLabels) raw
                else raw.replace(Regex("(?i)\\b[xyz]\\s+"), "")
            else -> raw
        }
    }

    /** v1.8.65: calibration-based touch tracking. The user calibrates jump/sneak/
     *  joystick centers; each touch maps to the nearest center within a radius.
     *  Replaces the old horizontal-line heuristic that misfired across devices. */
    fun onGameTouchEvent(event: MotionEvent) {
        if (!RustCore.isAvailable() || keystrokesView == null) return
        val settings = keystrokesSettings ?: return
        if (!settings.showTouch || !RustCore.isModuleEnabled("keystrokes")) return
        val metrics = activity.resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val touchKeys = mutableSetOf<Int>()
        val lifting = event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        if (!lifting && TouchCalibration.isCalibrated()) {
            for (i in 0 until event.pointerCount) {
                if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && i == event.actionIndex) continue
                val x = event.getX(i)
                val y = event.getY(i)
                when (TouchCalibration.nearest(x, y, w, h)) {
                    TouchCalibration.JUMP -> touchKeys.add(KeyEvent.KEYCODE_SPACE)
                    TouchCalibration.SNEAK -> touchKeys.add(KeyEvent.KEYCODE_SHIFT_LEFT)
                    TouchCalibration.JOY -> touchKeys.addAll(TouchCalibration.joyKeys(x, y, w, h))
                }
            }
        }
        val merged = pressedKeys.filter { it !in TOUCH_KEYS }.toMutableSet()
        merged.addAll(touchKeys)
        if (merged != pressedKeys) {
            pressedKeys.clear()
            pressedKeys.addAll(merged)
            keystrokesView?.configure(settings, pressedKeys)
        }
    }

    /** v1.8.64: per-item HUD editor. Tap an item to enable/disable it and set
     *  its size (scale) and style; drag it to move. */
    private fun showHudItemEditor(id: String, label: String, isHudElement: Boolean) {
        val pad = dp(16f)
        val box = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val enabledCheck = android.widget.CheckBox(activity).apply {
            text = label
            isChecked = RustCore.isModuleEnabled(id)
        }
        box.addView(enabledCheck)
        var scale = 100
        var style = "glass"
        if (isHudElement) {
            val current = RustCore.hudSnapshot().firstOrNull { it.id == id }
            if (current != null) {
                scale = (current.scale * 100).toInt().coerceIn(50, 200)
                style = current.style
            }
            val scaleLabel = TextView(activity).apply {
                text = activity.getString(org.levimc.launcher.R.string.rust_gui_hud_scale, scale)
            }
            box.addView(scaleLabel)
            box.addView(android.widget.SeekBar(activity).apply {
                max = 150
                progress = scale - 50
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                        scale = p + 50
                        scaleLabel.text = activity.getString(org.levimc.launcher.R.string.rust_gui_hud_scale, scale)
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
                })
            })
            val row = android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
            }
            listOf(
                "glass" to org.levimc.launcher.R.string.rust_gui_style_glass,
                "outline" to org.levimc.launcher.R.string.rust_gui_style_outline,
                "minimal" to org.levimc.launcher.R.string.rust_gui_style_minimal
            ).forEach { pair ->
                row.addView(android.widget.Button(activity).apply {
                    text = activity.getString(pair.second)
                    setOnClickListener { style = pair.first }
                })
            }
            box.addView(row)
        }
        var dialog: android.app.AlertDialog? = null
        if (id == "keystrokes") {
            box.addView(TextView(activity).apply { text = "Dokunmatik kalibrasyonu" })
            val radiusLabel = TextView(activity).apply {
                text = "Yarıçap: ${(TouchCalibration.radius() * 100).toInt()}%"
            }
            box.addView(radiusLabel)
            box.addView(android.widget.SeekBar(activity).apply {
                max = 16
                progress = ((TouchCalibration.radius() - 0.04f) * 100).toInt().coerceIn(0, 16)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                        val r = 0.04f + p / 100f
                        TouchCalibration.setRadius(r)
                        radiusLabel.text = "Yarıçap: ${(r * 100).toInt()}%"
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
                })
            })
            box.addView(android.widget.Button(activity).apply {
                text = "Kalibrasyonu başlat (Zıplama → Eğilme → Joystick)"
                setOnClickListener {
                    dialog?.dismiss()
                    TouchCalibration.CalibrationSession(activity) { refreshModuleOverlays() }.start()
                }
            })
        }
        val builder = android.app.AlertDialog.Builder(activity)
            .setTitle(label)
            .setView(android.widget.ScrollView(activity).apply { addView(box) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                RustCore.setModuleEnabled(id, enabledCheck.isChecked)
                if (isHudElement) {
                    val v = RustCore.hudSnapshot().firstOrNull { it.id == id }
                    RustCore.setHudElement(id, v?.x ?: dp(24f), v?.y ?: dp(24f), scale, style)
                }
                RustCore.save()
                refreshModuleOverlays()
                onHudConfigChanged()
            }
            .setNegativeButton(android.R.string.cancel, null)
        val created = builder.create()
        dialog = created
        created.show()
    }

    private fun hudBackground(style: String, moduleId: String): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        val bgPercent = RustOverlaySettings.getInt(moduleId, "background_opacity", 40).coerceIn(0, 100)
        val bgAlpha = bgPercent * 255 / 100
        when (style) {
            "minimal" -> {
                setColor(Color.TRANSPARENT)
            }
            "outline" -> {
                setColor(Color.argb(bgAlpha, 9, 9, 15))
                setStroke(dp(1f), Color.parseColor("#8B5CF6"))
            }
            else -> {
                setColor(Color.argb(bgAlpha, 21, 20, 31))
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
        val mouseButtons: Boolean,
        val opacity: Int,
        val backgroundOpacity: Int,
        val textOpacity: Int,
        val highlightColor: Int,
        val showTouch: Boolean
    )

    private inner class ReticleView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.SQUARE }
        private var settings = readOverlaySettings("crosshair")

        fun configure(value: OverlaySettings) {
            settings = value
            alpha = settings.opacity / 100f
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
            alpha = settings.opacity / 100f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val key = dp(settings.size.toFloat()).toFloat()
            val spacing = dp(5f).toFloat()
            val left = (width - (key * 3f + spacing * 2f)) / 2f
            // BUG 3: touch mode relabels the cells and adds a SNEAK cell.
            val touch = settings.showTouch
            drawKey(canvas, left + key + spacing, 0f, key, key, if (touch) "▲" else "W", KeyEvent.KEYCODE_W)
            drawKey(canvas, left, key + spacing, key, key, if (touch) "◀" else "A", KeyEvent.KEYCODE_A)
            drawKey(canvas, left + key + spacing, key + spacing, key, key, if (touch) "▼" else "S", KeyEvent.KEYCODE_S)
            drawKey(canvas, left + (key + spacing) * 2f, key + spacing, key, key, if (touch) "▶" else "D", KeyEvent.KEYCODE_D)
            drawKey(canvas, left, (key + spacing) * 2f, key * 3f + spacing * 2f, key,
                if (touch) "JUMP" else "SPACE", KeyEvent.KEYCODE_SPACE)
            if (touch) {
                drawKey(canvas, left, (key + spacing) * 3f, key * 3f + spacing * 2f, key,
                    "SNEAK", KeyEvent.KEYCODE_SHIFT_LEFT)
            } else if (settings.mouseButtons) {
                val buttonWidth = (key * 3f + spacing) / 2f
                drawKey(canvas, left, (key + spacing) * 3f, buttonWidth, key, "LMB", KeyEvent.KEYCODE_BUTTON_1)
                drawKey(canvas, left + buttonWidth + spacing, (key + spacing) * 3f,
                    buttonWidth, key, "RMB", KeyEvent.KEYCODE_BUTTON_2)
            }
        }

        private fun drawKey(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, text: String, code: Int) {
            val active = code in down
            val rect = RectF(x, y, x + w, y + h)
            val bgAlpha = settings.backgroundOpacity * 255 / 100
            val textAlpha = settings.textOpacity * 255 / 100
            paint.style = Paint.Style.FILL
            paint.color = if (active) settings.highlightColor else Color.argb(bgAlpha, 18, 17, 26)
            canvas.drawRoundRect(rect, dp(7f).toFloat(), dp(7f).toFloat(), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f).toFloat()
            paint.color = if (active) Color.WHITE else Color.argb(170, 139, 92, 246)
            canvas.drawRoundRect(rect, dp(7f).toFloat(), dp(7f).toFloat(), paint)
            paint.style = Paint.Style.FILL
            paint.color = if (active && settings.highlightColor == Color.WHITE) Color.argb(textAlpha, 0, 0, 0)
                else Color.argb(textAlpha, 255, 255, 255)
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(if (text == "SPACE" || text == "JUMP" || text == "SNEAK") 10f else 12f).toFloat()
            canvas.drawText(text, rect.centerX(), rect.centerY() - (paint.ascent() + paint.descent()) / 2f, paint)
        }
    }

    private fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)

    fun setHudEditorMode(active: Boolean) {
        hudEditMode = active
        rebuildHud()
        if (active) {
            // Editörde tüm HUD öğeleri ve katalog marker'ları koşulsuz görünür.
            hudViews.values.forEach { it.visibility = View.VISIBLE }
        }
    }

    companion object {
        @JvmStatic var current: RustClientOverlay? = null
            private set
        private val KEYSTROKE_KEYS = setOf(
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_BUTTON_2
        )
        private val TOUCH_KEYS = setOf(
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SHIFT_LEFT
        )
    }

    fun dp(value: Number): Int = dp(value.toFloat())
}
