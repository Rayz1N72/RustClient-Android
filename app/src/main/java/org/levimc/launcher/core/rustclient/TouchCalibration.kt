package org.levimc.launcher.core.rustclient

import android.app.Activity
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.hypot

/**
 * v1.8.65: calibration-based touch mapping for Keystrokes.
 *
 * The old horizontal-line heuristic (y > 80% -> SNEAK) misfired because Bedrock
 * button positions vary per device / UI scale. Instead the user calibrates three
 * centers (jump, sneak, joystick); each touch maps to the nearest center within
 * an adjustable radius. Centers are stored normalized (0..1) in RustOverlaySettings.
 */
object TouchCalibration {
    const val JUMP = "jump"
    const val SNEAK = "sneak"
    const val JOY = "joy"
    private const val M = "keystrokes"

    fun radius(): Float =
        RustOverlaySettings.getFloat(M, "touch_radius", 0.12f).coerceIn(0.04f, 0.20f)

    fun setRadius(r: Float) {
        RustOverlaySettings.set(M, "touch_radius", r.coerceIn(0.04f, 0.20f))
    }

    // v1.8.67: orientasyon-bazlı merkezler (portrait/landscape)
    private val DEFAULTS_PORTRAIT = mapOf(
        JUMP to floatArrayOf(0.88f, 0.68f),
        SNEAK to floatArrayOf(0.88f, 0.88f),
        JOY to floatArrayOf(0.18f, 0.78f)
    )
    private val DEFAULTS_LANDSCAPE = mapOf(
        JUMP to floatArrayOf(0.92f, 0.72f),
        SNEAK to floatArrayOf(0.92f, 0.88f),
        JOY to floatArrayOf(0.12f, 0.82f)
    )

    private fun isLandscape(): Boolean {
        val ctx = android.app.ActivityThread.currentApplication() ?: return false
        return ctx.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    }

    private fun center(key: String): FloatArray {
        val defaults = if (isLandscape()) DEFAULTS_LANDSCAPE else DEFAULTS_PORTRAIT
        val d = defaults[key] ?: floatArrayOf(0.5f, 0.5f)
        val orient = if (isLandscape()) "_landscape" else "_portrait"
        val x = RustOverlaySettings.getFloat(M, "${key}_x${orient}", d[0])
        val y = RustOverlaySettings.getFloat(M, "${key}_y${orient}", d[1])
        return floatArrayOf(x, y)
    }

    fun isCalibrated(): Boolean = true

    private fun save(key: String, nx: Float, ny: Float) {
        val orient = if (isLandscape()) "_landscape" else "_portrait"
        RustOverlaySettings.set(M, "${key}_x${orient}", nx.coerceIn(0f, 1f))
        RustOverlaySettings.set(M, "${key}_y${orient}", ny.coerceIn(0f, 1f))
    }

    /** Nearest center within radius wins; null when outside every radius. */
    fun nearest(px: Float, py: Float, w: Float, h: Float): String? {
        val r = radius() * minOf(w, h)
        var best: String? = null
        var bestDist = Float.MAX_VALUE
        for (key in listOf(JUMP, SNEAK, JOY)) {
            val c = center(key)
            val d = hypot(px - c[0] * w, py - c[1] * h)
            if (d <= r && d < bestDist) { bestDist = d; best = key }
        }
        return best
    }

    /** WASD from the joystick vector, with 8-direction support and radial deadzone.
     *  v1.8.67: diagonal movement when angle is within 45° of corner directions. */
    fun joyKeys(px: Float, py: Float, w: Float, h: Float): Set<Int> {
        val c = center(JOY)
        val r = radius() * minOf(w, h)
        val dead = r * 0.35f
        val dx = px - c[0] * w
        val dy = py - c[1] * h
        val dist = hypot(dx, dy)
        if (dist < dead) return emptySet()
        
        // 8-direction angle detection (45° sectors)
        val angle = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble()))
        val normalized = ((angle + 360) % 360).toInt()
        val sector = (normalized + 22) / 45  // 0-7 sectors
        
        val out = mutableSetOf<Int>()
        when (sector) {
            0 -> out.add(KeyEvent.KEYCODE_D)           // Right
            1 -> { out.add(KeyEvent.KEYCODE_D); out.add(KeyEvent.KEYCODE_S) }  // Down-Right
            2 -> out.add(KeyEvent.KEYCODE_S)           // Down
            3 -> { out.add(KeyEvent.KEYCODE_S); out.add(KeyEvent.KEYCODE_A) }  // Down-Left
            4 -> out.add(KeyEvent.KEYCODE_A)           // Left
            5 -> { out.add(KeyEvent.KEYCODE_A); out.add(KeyEvent.KEYCODE_W) }  // Up-Left
            6 -> out.add(KeyEvent.KEYCODE_W)           // Up
            7 -> { out.add(KeyEvent.KEYCODE_W); out.add(KeyEvent.KEYCODE_D) }  // Up-Right
        }
        return out
    }

    /** Three-step capture: jump -> sneak -> joystick center. */
    class CalibrationSession(private val activity: Activity, private val onDone: () -> Unit) {
        private val steps = listOf(
            JUMP to "1/3  Zıplama tuşuna bas",
            SNEAK to "2/3  Eğilme tuşuna bas",
            JOY to "3/3  Joystick merkezine bas"
        )
        private var index = 0
        private val wm = activity.getSystemService(Activity.WINDOW_SERVICE) as WindowManager
        private var root: FrameLayout? = null

        fun start() {
            if (root != null) return
            val label = TextView(activity).apply {
                text = steps[0].second
                setTextColor(Color.WHITE)
                textSize = 18f
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#CC15141F"))
                setPadding(24, 24, 24, 24)
            }
            val cancel = TextView(activity).apply {
                text = "İptal"
                setTextColor(Color.parseColor("#A78BFA"))
                textSize = 14f
                setPadding(24, 16, 24, 16)
                setOnClickListener { finish(false) }
            }
            val container = FrameLayout(activity).apply {
                setBackgroundColor(Color.parseColor("#66000000"))
                addView(label, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                addView(cancel, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
                setOnTouchListener { v, e ->
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                        val w = v.width.toFloat().coerceAtLeast(1f)
                        val h = v.height.toFloat().coerceAtLeast(1f)
                        save(steps[index].first, e.x / w, e.y / h)
                        index++
                        if (index >= steps.size) finish(true) else label.text = steps[index].second
                    }
                    true
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply { token = activity.window.decorView.windowToken }
            runCatching { wm.addView(container, params) }
            root = container
        }

        private fun finish(completed: Boolean) {
            root?.let { runCatching { wm.removeView(it) } }
            root = null
            if (completed) onDone()
        }
    }
}
