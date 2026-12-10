package org.levimc.launcher.core.rustclient

import android.content.Context
import org.levimc.launcher.R

/** Resource mappings and locale-aware search helpers for the in-game ClickGUI. */
internal object RustClickGuiText {
    private val moduleNameResources = mapOf(
        "fps" to R.string.rust_gui_module_fps_name,
        "cps" to R.string.rust_gui_module_cps_name,
        "crosshair" to R.string.rust_gui_module_crosshair_name,
        "keystrokes" to R.string.rust_gui_module_keystrokes_name,
        "ping" to R.string.rust_gui_module_ping_name,
        "coords" to R.string.rust_gui_module_coords_name,
        "auto_sprint" to R.string.rust_gui_module_auto_sprint_name,
        "zoom" to R.string.rust_gui_module_zoom_name,
        "snaplook" to R.string.rust_gui_module_snaplook_name,
        "camera_perspective" to R.string.rust_gui_module_camera_perspective_name,
        "quick_drop" to R.string.rust_gui_module_quick_drop_name,
        "fps_unlocker" to R.string.rust_gui_module_fps_unlocker_name,
        "config_autosave" to R.string.rust_gui_module_config_autosave_name
    )

    private val moduleDescriptionResources = mapOf(
        "fps" to R.string.rust_gui_module_fps_description,
        "cps" to R.string.rust_gui_module_cps_description,
        "crosshair" to R.string.rust_gui_module_crosshair_description,
        "keystrokes" to R.string.rust_gui_module_keystrokes_description,
        "ping" to R.string.rust_gui_module_ping_description,
        "coords" to R.string.rust_gui_module_coords_description,
        "auto_sprint" to R.string.rust_gui_module_auto_sprint_description,
        "zoom" to R.string.rust_gui_module_zoom_description,
        "snaplook" to R.string.rust_gui_module_snaplook_description,
        "camera_perspective" to R.string.rust_gui_module_camera_perspective_description,
        "quick_drop" to R.string.rust_gui_module_quick_drop_description,
        "fps_unlocker" to R.string.rust_gui_module_fps_unlocker_description,
        "config_autosave" to R.string.rust_gui_module_config_autosave_description
    )

    fun moduleNameResource(moduleId: String): Int = moduleNameResources[moduleId] ?: 0

    fun moduleDescriptionResource(moduleId: String): Int = moduleDescriptionResources[moduleId] ?: 0

    fun moduleName(context: Context, moduleId: String, fallback: String): String =
        localizedString(context, moduleNameResource(moduleId), fallback)

    fun moduleDescription(context: Context, moduleId: String, fallback: String): String =
        localizedString(context, moduleDescriptionResource(moduleId), fallback)

    fun matches(
        query: String,
        moduleId: String,
        localizedName: String,
        localizedDescription: String,
        originalName: String,
        originalDescription: String
    ): Boolean {
        val term = query.trim()
        if (term.isEmpty()) return true
        return listOf(moduleId, localizedName, localizedDescription, originalName, originalDescription)
            .any { it.contains(term, ignoreCase = true) }
    }

    private fun localizedString(context: Context, resourceId: Int, fallback: String): String =
        if (resourceId == 0) fallback else context.getString(resourceId)
}
