package org.levimc.launcher.rust

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Kotlin facade over the Rust client core (`librust_client_core.so`).
 *
 * Module state, HUD layout, profiles and JSON configuration live in Rust; this
 * class only marshals data for the Android UI. All calls are cheap enough for
 * the main thread except [initialize], which touches the filesystem once.
 */
object RustCore {
    private const val TAG = "RustCore"
    private const val LIBRARY = "rust_client_core"

    private var available = false

    data class ModuleDef(
        val id: String,
        val name: String,
        val description: String,
        val category: String,
        val defaultEnabled: Boolean,
        val hudElement: String?,
        val nativeMod: String?
    )

    data class ArmorSlotState(
        val slot: String,
        val label: String,
        val name: String,
        val present: Boolean,
        val durability: Int,
        val maxDurability: Int,
        val percent: Int,
        val protection: Int,
        val tint: Int
    )

    data class ArmorSettings(
        val layout: String,
        val showNames: Boolean,
        val showBar: Boolean,
        val showPercent: Boolean,
        val showPoints: Boolean,
        val showEmpty: Boolean,
        val showBackground: Boolean,
        val showBorder: Boolean,
        val reverse: Boolean,
        val preview: Boolean,
        val spacing: Int,
        val iconSize: Int,
        val barHeight: Int,
        val textScale: Int,
        val opacity: Int,
        val accent: Int,
        val low: Int,
        val mid: Int,
        val empty: Int
    )

    /** Structured armor HUD data produced by the Rust core. */
    data class ArmorState(
        val source: String,
        val slots: List<ArmorSlotState>,
        val points: Int,
        val durability: Int,
        val settings: ArmorSettings
    ) {
        val isPreview: Boolean get() = source == "preview"
        val hasData: Boolean get() = source != "none" && slots.any { it.present }
    }

    data class HudValue(
        val id: String,
        val label: String,
        val value: String,
        val available: Boolean,
        val enabled: Boolean,
        val x: Int,
        val y: Int,
        val scale: Float,
        val style: String,
        val armor: ArmorState? = null
    )

    data class Profile(val name: String, val active: Boolean)

    @Synchronized
    fun initialize(context: Context): Boolean {
        if (available) return true
        return try {
            System.loadLibrary(LIBRARY)
            val configFile = File(context.filesDir, "rust_client/client.json")
            configFile.parentFile?.mkdirs()
            available = nativeInit(configFile.absolutePath)
            if (!available) Log.e(TAG, "nativeInit returned false")
            available
        } catch (error: Throwable) {
            Log.e(TAG, "Rust core unavailable", error)
            false
        }
    }

    fun isAvailable(): Boolean = available

    fun modules(): List<ModuleDef> {
        if (!available) return emptyList()
        return runCatching {
            val array = JSONArray(nativeModuleCatalog())
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                ModuleDef(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    description = item.optString("description"),
                    category = item.optString("category", "client"),
                    defaultEnabled = item.optBoolean("default_enabled", false),
                    hudElement = item.optString("hud_element").takeIf { it.isNotEmpty() && it != "null" },
                    nativeMod = item.optString("native_mod").takeIf { it.isNotEmpty() && it != "null" }
                )
            }
        }.getOrElse {
            Log.e(TAG, "Failed to parse module catalog", it)
            emptyList()
        }
    }

    fun config(): JSONObject? {
        if (!available) return null
        return runCatching { JSONObject(nativeGetConfig()) }.getOrNull()
    }

    fun setModuleEnabled(id: String, enabled: Boolean): Boolean {
        if (!available) return false
        return nativeSetModuleEnabled(id, enabled)
    }

    fun moduleSetting(id: String, key: String, fallback: Any): Any {
        val settings = config()?.optJSONObject("modules")?.optJSONObject(id)?.optJSONObject("settings")
        return settings?.opt(key)?.takeUnless { it == JSONObject.NULL } ?: fallback
    }

    fun setModuleSetting(id: String, key: String, value: Any): Boolean {
        if (!available) return false
        val encoded = runCatching { JSONObject().put("value", value).get("value").toString() }
            .getOrElse { return false }
        return nativeSetModuleSetting(id, key, encoded)
    }

    fun isModuleEnabled(id: String): Boolean = available && nativeIsModuleEnabled(id)

    /** [scalePercent] is 60..200 to keep the JNI surface integer-only. */
    fun setHudElement(id: String, x: Int, y: Int, scalePercent: Int, style: String): Boolean {
        if (!available) return false
        return nativeSetHudElement(id, x, y, scalePercent, style)
    }

    fun setHudOpacity(opacity: Int) {
        if (available) nativeSetHudOpacity(opacity)
    }

    fun setIngameButton(visible: Boolean, x: Int, y: Int, sizeDp: Int) {
        if (available) nativeSetIngameButton(visible, x, y, sizeDp)
    }

    fun setAccentColor(color: Int) {
        if (available) nativeSetAccentColor(color)
    }

    fun frameTick(nowNanos: Long): Int = if (available) nativeFrameTick(nowNanos) else 0

    /** Real frame rate reported by the game process (native FPS counter). */
    fun setFps(fps: Int) {
        if (available) nativeSetFps(fps)
    }

    fun registerClick(nowMillis: Long): Int = if (available) nativeRegisterClick(nowMillis) else 0

    fun sampleCps(nowMillis: Long): Int = if (available) nativeSampleCps(nowMillis) else 0

    fun pushPing(millis: Int) {
        if (available) nativePushPing(millis)
    }

    fun setCoordinates(x: Double, y: Double, z: Double) {
        if (available) nativeSetCoordinates(x, y, z)
    }

    /**
     * Pushes live armor data into the Rust HUD runtime.
     *
     * `json` follows the documented schema:
     * `{"slots":[{"slot":"helmet","name":"Netherite Helmet","durability":407,
     * "max_durability":481,"protection":3}]}`
     */
    fun setArmorState(json: String): Boolean {
        if (!available) return false
        return nativeSetArmorState(json)
    }

    fun clearArmorState() {
        if (available) nativeClearArmorState()
    }

    fun clearCoordinates() {
        if (available) nativeClearCoordinates()
    }

    fun hudSnapshot(): List<HudValue> {
        if (!available) return emptyList()
        return runCatching {
            val array = JSONArray(nativeHudSnapshot())
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                HudValue(
                    id = item.getString("id"),
                    label = item.getString("label"),
                    value = item.getString("value"),
                    available = item.optBoolean("available", false),
                    enabled = item.optBoolean("enabled", false),
                    x = item.optInt("x"),
                    y = item.optInt("y"),
                    scale = item.optDouble("scale", 1.0).toFloat(),
                    style = item.optString("style", "glass"),
                    armor = item.optJSONObject("armor")?.let(::parseArmorState)
                )
            }
        }.getOrElse {
            Log.e(TAG, "Failed to parse HUD snapshot", it)
            emptyList()
        }
    }

    fun setGui(open: Boolean, category: String, query: String): List<ModuleDef> {
        if (!available) return emptyList()
        return runCatching {
            val array = JSONArray(nativeSetGui(open, category, query))
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                ModuleDef(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    description = item.optString("description"),
                    category = item.optString("category", "client"),
                    defaultEnabled = item.optBoolean("default_enabled", false),
                    hudElement = item.optString("hud_element").takeIf { it.isNotEmpty() && it != "null" },
                    nativeMod = item.optString("native_mod").takeIf { it.isNotEmpty() && it != "null" }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveProfile(name: String): String? {
        if (!available) return null
        return nativeSaveProfile(name).takeIf { it.isNotEmpty() }
    }

    fun activateProfile(name: String): Boolean = available && nativeActivateProfile(name)

    fun deleteProfile(name: String): Boolean = available && nativeDeleteProfile(name)

    fun profiles(): List<Profile> {
        if (!available) return emptyList()
        return runCatching {
            val array = JSONArray(nativeProfiles())
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                Profile(item.getString("name"), item.optBoolean("active", false))
            }
        }.getOrDefault(emptyList())
    }

    fun reset() {
        if (available) nativeReset()
    }

    fun save() {
        if (available) nativeSave()
    }

    private fun parseArmorState(item: JSONObject): ArmorState {
        val settingsJson = item.optJSONObject("settings") ?: JSONObject()
        val settings = ArmorSettings(
            layout = settingsJson.optString("layout", "vertical"),
            showNames = settingsJson.optBoolean("show_names", true),
            showBar = settingsJson.optBoolean("show_bar", true),
            showPercent = settingsJson.optBoolean("show_percent", true),
            showPoints = settingsJson.optBoolean("show_points", true),
            showEmpty = settingsJson.optBoolean("show_empty", true),
            showBackground = settingsJson.optBoolean("show_background", true),
            showBorder = settingsJson.optBoolean("show_border", true),
            reverse = settingsJson.optBoolean("reverse", false),
            preview = settingsJson.optBoolean("preview", true),
            spacing = settingsJson.optInt("spacing", 6),
            iconSize = settingsJson.optInt("icon_size", 22),
            barHeight = settingsJson.optInt("bar_height", 4),
            textScale = settingsJson.optInt("text_scale", 100),
            opacity = settingsJson.optInt("opacity", 85),
            accent = settingsJson.optLong("accent", 0xFF8B5CF6L).toInt(),
            low = settingsJson.optLong("low", 0xFFFF5A5AL).toInt(),
            mid = settingsJson.optLong("mid", 0xFFFFC857L).toInt(),
            empty = settingsJson.optLong("empty", 0xFF3A3350L).toInt()
        )
        val array = item.optJSONArray("slots") ?: JSONArray()
        val slots = (0 until array.length()).mapNotNull { index ->
            val slot = array.optJSONObject(index) ?: return@mapNotNull null
            ArmorSlotState(
                slot = slot.optString("slot", ""),
                label = slot.optString("label", ""),
                name = slot.optString("name", ""),
                present = slot.optBoolean("present", false),
                durability = slot.optInt("durability", 0),
                maxDurability = slot.optInt("max_durability", 0),
                percent = slot.optInt("percent", 0),
                protection = slot.optInt("protection", 0),
                tint = slot.optLong("tint", 0xFFFFFFFFL).toInt()
            )
        }
        return ArmorState(
            source = item.optString("source", "none"),
            slots = slots,
            points = item.optInt("points", 0),
            durability = item.optInt("durability", 0),
            settings = settings
        )
    }

    private external fun nativeInit(configPath: String): Boolean
    private external fun nativeModuleCatalog(): String
    private external fun nativeGetConfig(): String
    private external fun nativeSetModuleEnabled(id: String, enabled: Boolean): Boolean
    private external fun nativeSetModuleSetting(id: String, key: String, valueJson: String): Boolean
    private external fun nativeIsModuleEnabled(id: String): Boolean
    private external fun nativeSetHudElement(id: String, x: Int, y: Int, scalePercent: Int, style: String): Boolean
    private external fun nativeSetHudOpacity(opacity: Int)
    private external fun nativeSetIngameButton(visible: Boolean, x: Int, y: Int, sizeDp: Int)
    private external fun nativeSetAccentColor(color: Int)
    private external fun nativeFrameTick(nowNanos: Long): Int
    private external fun nativeSetFps(fps: Int)
    private external fun nativeRegisterClick(nowMillis: Long): Int
    private external fun nativeSampleCps(nowMillis: Long): Int
    private external fun nativePushPing(millis: Int)
    private external fun nativeSetCoordinates(x: Double, y: Double, z: Double)
    private external fun nativeClearCoordinates()
    private external fun nativeSetArmorState(json: String): Boolean
    private external fun nativeClearArmorState()
    private external fun nativeHudSnapshot(): String
    private external fun nativeSetGui(open: Boolean, category: String, query: String): String
    private external fun nativeSaveProfile(name: String): String
    private external fun nativeActivateProfile(name: String): Boolean
    private external fun nativeDeleteProfile(name: String): Boolean
    private external fun nativeProfiles(): String
    private external fun nativeReset()
    private external fun nativeSave(): Boolean
}
