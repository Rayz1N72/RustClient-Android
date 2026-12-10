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

    data class HudValue(
        val id: String,
        val label: String,
        val value: String,
        val available: Boolean,
        val enabled: Boolean,
        val x: Int,
        val y: Int,
        val scale: Float,
        val style: String
    )

    data class Profile(val name: String, val active: Boolean)

    data class ArmorSlotValue(val slot: Int, val itemId: Int, val damage: Int, val maxDamage: Int)

    data class ArmorSnapshot(val status: String, val sequence: Long, val slots: List<ArmorSlotValue>)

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
                    style = item.optString("style", "glass")
                )
            }
        }.getOrElse {
            Log.e(TAG, "Failed to parse HUD snapshot", it)
            emptyList()
        }
    }

    /** Installs the real armor reader inside the running game process. */
    fun armorInstall(): String {
        if (!available) return "unavailable"
        return runCatching { nativeArmorInstall() }.getOrDefault("unavailable")
    }

    /** Real equipped-armor snapshot; null when the core is unavailable. */
    fun armorSnapshot(): ArmorSnapshot? {
        if (!available) return null
        return runCatching {
            val item = JSONObject(nativeArmorSnapshot())
            val slotsArray = item.optJSONArray("slots") ?: JSONArray()
            val slots = (0 until slotsArray.length()).map { index ->
                val slot = slotsArray.getJSONObject(index)
                ArmorSlotValue(
                    slot = slot.optInt("slot"),
                    itemId = slot.optInt("item_id"),
                    damage = slot.optInt("damage"),
                    maxDamage = slot.optInt("max_damage")
                )
            }
            ArmorSnapshot(
                status = item.optString("status", "unavailable"),
                sequence = item.optLong("sequence"),
                slots = slots
            )
        }.getOrElse {
            Log.e(TAG, "Failed to parse armor snapshot", it)
            null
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
    private external fun nativeHudSnapshot(): String
    private external fun nativeArmorInstall(): String
    private external fun nativeArmorSnapshot(): String
    private external fun nativeSetGui(open: Boolean, category: String, query: String): String
    private external fun nativeSaveProfile(name: String): String
    private external fun nativeActivateProfile(name: String): Boolean
    private external fun nativeDeleteProfile(name: String): Boolean
    private external fun nativeProfiles(): String
    private external fun nativeReset()
    private external fun nativeSave(): Boolean
}
