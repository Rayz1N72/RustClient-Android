package org.levimc.launcher.core.rustclient

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.levimc.launcher.rust.RustCore
import java.util.concurrent.CopyOnWriteArrayList

/**
 * v1.8.65: Single source of truth for Rust module settings.
 *
 * The Rust core only accepts a hard allow-list of settings (crosshair
 * size/thickness/gap/color/shape/outline, keystrokes color/size/mouse_buttons).
 * Every other key is rejected, which made panel changes silently disappear.
 * This SharedPreferences store always persists; the Rust core is mirrored
 * best-effort and is never depended on.
 */
object RustOverlaySettings {
    private const val PREFS = "rust_overlay_settings"
    private const val MIGRATED = "migrated_from_rust_v1"

    private lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Runnable>()
    private var registered = false

    @JvmStatic
    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
        if (!registered) {
            registered = true
            prefs.registerOnSharedPreferenceChangeListener { _, _ ->
                main.post { listeners.forEach { runCatching { it.run() } } }
            }
        }
        migrateFromRustOnce()
    }

    /** One-time import so existing users keep their Rust-side settings. */
    private fun migrateFromRustOnce() {
        if (prefs.getBoolean(MIGRATED, false)) return
        if (!RustCore.isAvailable()) return
        val config = RustCore.config() ?: return
        val modules = config.optJSONObject("modules") ?: JSONObject()
        val editor = prefs.edit()
        for (id in modules.keys()) {
            val settings = modules.optJSONObject(id)?.optJSONObject("settings") ?: continue
            for (key in settings.keys()) {
                val v = settings.opt(key)
                if (v != null && v != JSONObject.NULL) {
                    editor.putString(k(id, key), v.toString())
                }
            }
        }
        editor.putBoolean(MIGRATED, true).apply()
    }

    @JvmStatic fun addListener(r: Runnable) { listeners.add(r) }
    @JvmStatic fun removeListener(r: Runnable) { listeners.remove(r) }

    private fun k(module: String, key: String) = "m.$module.$key"

    @JvmStatic
    fun getInt(module: String, key: String, fallback: Int): Int {
        val raw = prefs.getString(k(module, key), null) ?: return fallback
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: fallback
    }

    @JvmStatic
    fun getBool(module: String, key: String, fallback: Boolean): Boolean {
        val raw = prefs.getString(k(module, key), null) ?: return fallback
        return raw.equals("true", ignoreCase = true) || raw == "1"
    }

    @JvmStatic
    fun getString(module: String, key: String, fallback: String): String =
        prefs.getString(k(module, key), null) ?: fallback

    @JvmStatic
    fun getFloat(module: String, key: String, fallback: Float): Float {
        val raw = prefs.getString(k(module, key), null) ?: return fallback
        return raw.toFloatOrNull() ?: fallback
    }

    @JvmStatic
    fun getColor(module: String, key: String, fallback: Int): Int {
        val raw = prefs.getString(k(module, key), null) ?: return fallback
        runCatching { return Color.parseColor(raw) }
        return raw.toLongOrNull()?.toInt() ?: fallback
    }

    /** Persist + notify + best-effort native mirror. Never fails on native rejection. */
    @JvmStatic
    fun set(module: String, key: String, value: Any?) {
        val str = value?.toString()
        val editor = prefs.edit()
        if (str == null) editor.remove(k(module, key)) else editor.putString(k(module, key), str)
        editor.apply()
        if (value != null) {
            runCatching { RustCore.setModuleSetting(module, key, value) }
        }
    }
}
