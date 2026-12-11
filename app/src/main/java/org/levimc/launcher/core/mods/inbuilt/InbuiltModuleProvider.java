package org.levimc.launcher.core.mods.inbuilt;

import android.app.Activity;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.levimc.launcher.R;
import org.levimc.launcher.core.mods.inbuilt.manager.InbuiltModManager;
import org.levimc.launcher.core.mods.inbuilt.model.ModIds;
import org.levimc.launcher.core.mods.inbuilt.overlay.InbuiltOverlayManager;
import org.levimc.launcher.core.mods.inbuilt.overlay.MoreButtonsEditor;

import org.levimc.launcher.core.rustclient.RustClientOverlay;
import org.levimc.launcher.rust.RustCore;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import java.util.ArrayList;
import java.util.List;

public final class InbuiltModuleProvider {
    private static final String GROUP_ID = "inbuilt";
    private static final String MOD_ID = "inbuilt";

    private static final Set<String> RUST_NATIVE_BACKED = new HashSet<>(Arrays.asList(
            ModIds.FPS_UNLOCKER, ModIds.VIRTUAL_CURSOR, ModIds.POJAV_CONTROLS,
            ModIds.CHICK_PET, ModIds.MORE_BUTTONS));
    private static final Set<String> RUST_COVERED_BY_NATIVE = new HashSet<>(Arrays.asList(
            "fps", "cps", ModIds.AUTO_SPRINT, ModIds.ZOOM, ModIds.SNAPLOOK, ModIds.GYRO,
            ModIds.CAMERA_PERSPECTIVE, ModIds.QUICK_DROP, ModIds.TOGGLE_HUD, ModIds.HOTBAR_SLOT));

    private static final String CFG_OVERLAY_SIZE = "overlay_size";
    private static final String CFG_OVERLAY_OPACITY = "overlay_opacity";
    private static final String CFG_OVERLAY_LOCK = "overlay_lock";
    private static final String CFG_OVERLAY_SHOW_EVERYWHERE = "overlay_show_everywhere";
    private static final String CFG_HIDE_LAUNCHER_HUD = "hide_launcher_hud";
    private static final String CFG_ACTIVATION_KEYBIND = "activation_keybind";
    private static final String CFG_EDIT_CONTROLS = "edit_controls";
    private static final String CFG_AUTO_SPRINT_KEYBIND = "auto_sprint_keybind";
    private static final String CFG_CURSOR_SENSITIVITY = "cursor_sensitivity";
    private static final String CFG_TARGET_FPS = "target_fps";
    private static final String CFG_ZOOM_LEVEL = "zoom_level";
    private static final String CFG_ZOOM_TRANSITION = "zoom_transition";
    private static final String CFG_ZOOM_KEYBIND = "zoom_keybind";
    private static final String CFG_GYRO_SENSITIVITY_MULTIPLIER = "gyro_sensitivity_multiplier";
    private static final String CFG_GYRO_SENSITIVITY_X = "gyro_sensitivity_x";
    private static final String CFG_GYRO_SENSITIVITY_Y = "gyro_sensitivity_y";
    private static final String CFG_GYRO_INVERT_X = "gyro_invert_x";
    private static final String CFG_GYRO_INVERT_Y = "gyro_invert_y";
    private static final String CFG_GYRO_DEADZONE = "gyro_deadzone";
    private static final String CFG_HOTBAR_ITEM_ICONS = "hotbar_item_icons";
    private static final String CFG_HOTBAR_ITEM_COUNTS = "hotbar_item_counts";
    private static final String CFG_HOTBAR_SLOT_PREFIX = "hotbar_slot_";
    private static final String CFG_HOTBAR_SLOT_ENABLED = "enabled";
    private static final String CFG_HOTBAR_SLOT_SIZE = "size";
    private static final String CFG_HOTBAR_SLOT_OPACITY = "opacity";

    private InbuiltModuleProvider() {
    }

    public static List<UnifiedMod> load(Activity activity) {
        return load(activity, activity);
    }

    public static List<UnifiedMod> load(Activity activity, Context stringsContext) {
        InbuiltModManager manager = InbuiltModManager.getInstance(activity);
        InbuiltOverlayManager overlayManager = InbuiltOverlayManager.getInstance();
        String groupName = stringsContext.getString(R.string.mod_menu_group_inbuilt);
        List<UnifiedMod> mods = new ArrayList<>();

        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.QUICK_DROP,
                R.string.inbuilt_mod_quick_drop, R.string.inbuilt_mod_quick_drop_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.CAMERA_PERSPECTIVE,
                R.string.inbuilt_mod_camera, R.string.inbuilt_mod_camera_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.TOGGLE_HUD,
                R.string.inbuilt_mod_hud, R.string.inbuilt_mod_hud_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.AUTO_SPRINT,
                R.string.inbuilt_mod_autosprint, R.string.inbuilt_mod_autosprint_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.ZOOM,
                R.string.inbuilt_mod_zoom, R.string.inbuilt_mod_zoom_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.FPS_DISPLAY,
                R.string.inbuilt_mod_fps_display, R.string.inbuilt_mod_fps_display_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.CPS_DISPLAY,
                R.string.inbuilt_mod_cps_display, R.string.inbuilt_mod_cps_display_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.SNAPLOOK,
                R.string.inbuilt_mod_snaplook, R.string.inbuilt_mod_snaplook_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.GYRO,
                R.string.inbuilt_mod_gyro, R.string.inbuilt_mod_gyro_desc,
                groupName));
        mods.add(create(activity, stringsContext, manager, overlayManager, ModIds.HOTBAR_SLOT,
                R.string.inbuilt_mod_hotbar_slot, R.string.inbuilt_mod_hotbar_slot_desc,
                groupName));

        mods.addAll(loadRustCatalogMods(activity, stringsContext, manager, overlayManager, groupName, mods));
        for (UnifiedMod m : mods) {
            String r = rustHudAlias(m.getId());
            if (r != null) RustCore.INSTANCE.setModuleEnabled(r, m.isEnabled());
        }
        return mods;
    }

    private static UnifiedMod create(Activity activity, Context stringsContext,
                                     InbuiltModManager manager,
                                     InbuiltOverlayManager overlayManager, String id,
                                     int nameRes, int descRes, String groupName) {
        boolean active = overlayManager != null
                ? overlayManager.isModActive(id)
                : manager.resolveInbuiltModEnabled(id, false);
        boolean customConfig = ModIds.MORE_BUTTONS.equals(id);
        UnifiedMod result = new UnifiedMod(
                id,
                stringsContext.getString(nameRes),
                stringsContext.getString(descRes),
                MOD_ID,
                UnifiedMod.Source.INBUILT,
                active,
                createConfigs(stringsContext, manager, id),
                customConfig,
                GROUP_ID,
                groupName,
                (mod, enabled) -> {
                    setEnabled(manager, mod, enabled);
                    RustCore.INSTANCE.setModuleEnabled(mod.getId(), enabled);
                    String rustId = rustHudAlias(mod.getId());
                    if (rustId != null) {
                        RustCore.INSTANCE.setModuleEnabled(rustId, enabled);
                        RustClientOverlay o = RustClientOverlay.getCurrent();
                        if (o != null) o.onHudConfigChanged();
                    }
                },
                (mod, config, value) -> setConfig(manager, mod, config, value),
                ModIds.MORE_BUTTONS.equals(id) ? mod -> MoreButtonsEditor.show(activity, stringsContext) : null
        );
        result.setLocalConfigSchema(createLocalConfigSchema(stringsContext, result));
        return result;
    }

    private static RuntimeConfigSchema createLocalConfigSchema(Context context, UnifiedMod mod) {
        String modId = mod.getId();
        if (ModIds.CHICK_PET.equals(modId) || ModIds.MORE_BUTTONS.equals(modId)) return null;
        boolean hotbar = ModIds.HOTBAR_SLOT.equals(modId);
        boolean gyro = ModIds.GYRO.equals(modId);
        boolean zoom = ModIds.ZOOM.equals(modId);
        boolean cursor = ModIds.VIRTUAL_CURSOR.equals(modId);
        boolean pojav = ModIds.POJAV_CONTROLS.equals(modId);
        try {
            JSONArray categories = new JSONArray();
            JSONArray nodes = new JSONArray();
            String defaultCategory = "behavior";
            if (hotbar) {
                defaultCategory = "slots";
                categories.put(configCategory(context, "slots", R.string.mod_config_category_slots));
                categories.put(configCategory(context, "appearance", R.string.mod_config_category_appearance));
                nodes.put(configNode(mod, CFG_HOTBAR_ITEM_ICONS, "slots"));
                nodes.put(configNode(mod, CFG_HOTBAR_ITEM_COUNTS, "slots"));
                JSONArray slots = new JSONArray();
                for (int slot = 1; slot <= 9; slot++) {
                    String key = hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_ENABLED);
                    slots.put(new JSONObject().put("key", key).put("value", key)
                            .put("label", mod.findConfigEntry(key).displayName));
                    String section = "slot_" + slot;
                    nodes.put(new JSONObject().put("id", section).put("type", "section")
                            .put("category", "appearance").put("collapsible", true)
                            .put("title", context.getString(R.string.mod_config_hotbar_slot_section, slot)));
                    nodes.put(configNode(mod, hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_SIZE), "appearance")
                            .put("section", section));
                    nodes.put(configNode(mod, hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_OPACITY), "appearance")
                            .put("section", section));
                }
                nodes.put(new JSONObject().put("id", "visible_slots").put("type", "toggle_group")
                        .put("category", "slots").put("title", context.getString(R.string.mod_config_visible_slots))
                        .put("options", slots));
            } else if (!pojav && !ModIds.FPS_UNLOCKER.equals(modId)) {
                if (gyro || cursor || zoom) {
                    defaultCategory = gyro || cursor ? "motion" : "zoom";
                    categories.put(configCategory(context, defaultCategory,
                            zoom ? R.string.inbuilt_mod_zoom : R.string.mod_config_category_motion));
                } else {
                    defaultCategory = "appearance";
                }
                categories.put(configCategory(context, "appearance", R.string.mod_config_category_appearance));
            }
            categories.put(configCategory(context, "behavior", R.string.mod_config_category_behavior));
            for (UnifiedMod.ConfigEntry config : mod.getConfigEntries()) {
                if (hotbar && (config.key.startsWith(CFG_HOTBAR_SLOT_PREFIX)
                        || CFG_HOTBAR_ITEM_ICONS.equals(config.key) || CFG_HOTBAR_ITEM_COUNTS.equals(config.key))) {
                    continue;
                }
                String category = "behavior";
                if (CFG_OVERLAY_SIZE.equals(config.key) || CFG_OVERLAY_OPACITY.equals(config.key)) {
                    category = "appearance";
                } else if (config.key.startsWith("gyro_") || CFG_CURSOR_SENSITIVITY.equals(config.key)) {
                    category = "motion";
                } else if (CFG_ZOOM_LEVEL.equals(config.key) || CFG_ZOOM_TRANSITION.equals(config.key)) {
                    category = "zoom";
                }
                nodes.put(configNode(mod, config.key, category));
            }
            return RuntimeConfigSchema.parse(new JSONObject().put("version", 2)
                    .put("default_category", defaultCategory)
                    .put("categories", categories).put("nodes", nodes).toString());
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to build inbuilt config schema", e);
        }
    }

    private static JSONObject configCategory(Context context, String id, int titleRes) throws JSONException {
        return new JSONObject().put("id", id).put("title", context.getString(titleRes));
    }

    private static JSONObject configNode(UnifiedMod mod, String key, String category) throws JSONException {
        UnifiedMod.ConfigEntry config = mod.findConfigEntry(key);
        String type;
        switch (config.type) {
            case TOGGLE: type = "toggle"; break;
            case KEYBIND: type = "keybind"; break;
            case BUTTON: type = "button"; break;
            case COLOR: type = "color"; break;
            case RADIO: type = "radio"; break;
            default: type = "slider_int"; break;
        }
        JSONObject node = new JSONObject().put("id", key).put("key", key)
                .put("category", category).put("title", config.displayName)
                .put("type", type)
                .put("default_value", config.defaultValue)
                .put("min_value", config.minValue).put("max_value", config.maxValue);
        if (!config.dependsOn.isEmpty()) {
            node.put("enabled_when", new JSONArray().put(new JSONObject()
                    .put("key", config.dependsOn).put("op", "truthy")));
        }
        return node;
    }

    private static List<UnifiedMod.ConfigEntry> createConfigs(Context context,
                                                              InbuiltModManager manager,
                                                              String modId) {
        List<UnifiedMod.ConfigEntry> configs = new ArrayList<>();
        if (ModIds.FPS_UNLOCKER.equals(modId)) {
            configs.add(config(CFG_TARGET_FPS, context.getString(R.string.mod_config_target_fps),
                    UnifiedMod.ConfigType.SLIDER_INT, "0", "0", String.valueOf(InbuiltModManager.MAX_TARGET_FPS),
                    String.valueOf(manager.getFpsUnlockerTarget())));
            return configs;
        }
        if (ModIds.MORE_BUTTONS.equals(modId)) return configs;
        if (ModIds.POJAV_CONTROLS.equals(modId)) {
            configs.add(activationKeybind(context, manager, modId));
            configs.add(config(CFG_EDIT_CONTROLS,
                    context.getString(R.string.mod_config_edit_controls),
                    UnifiedMod.ConfigType.BUTTON, "", "", "", ""));
            return configs;
        }
        if (!ModIds.CHICK_PET.equals(modId)) {
            if (!ModIds.HOTBAR_SLOT.equals(modId)) {
                configs.add(config(CFG_OVERLAY_SIZE,
                        context.getString(ModIds.FPS_DISPLAY.equals(modId) || ModIds.CPS_DISPLAY.equals(modId)
                                ? R.string.mod_config_display_size_dp : R.string.mod_config_overlay_button_size_dp),
                        UnifiedMod.ConfigType.SLIDER_INT,
                        "56", "20", "100",
                        String.valueOf(manager.getOverlayButtonSize(modId))));
                configs.add(config(CFG_OVERLAY_OPACITY,
                        context.getString(R.string.mod_config_overlay_opacity_percent),
                        UnifiedMod.ConfigType.SLIDER_INT,
                        "100", "0", "100",
                        String.valueOf(manager.getOverlayOpacity(modId))));
            }
            configs.add(config(CFG_OVERLAY_LOCK,
                    context.getString(R.string.overlay_button_lock),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isOverlayLocked(modId))));
            configs.add(config(CFG_OVERLAY_SHOW_EVERYWHERE,
                    context.getString(R.string.mod_config_overlay_show_everywhere),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isOverlayShowEverywhere(modId))));
        }

        if (ModIds.TOGGLE_HUD.equals(modId)) {
            configs.add(config(CFG_HIDE_LAUNCHER_HUD,
                    context.getString(R.string.mod_config_hide_launcher_hud),
                    UnifiedMod.ConfigType.TOGGLE,
                    "true", "", "",
                    String.valueOf(manager.isLauncherHudHideEnabled())));
        }

        if (ModIds.HOTBAR_SLOT.equals(modId)) {
            configs.add(config(CFG_HOTBAR_ITEM_ICONS,
                    context.getString(R.string.mod_config_hotbar_item_icons),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isHotbarItemIconsEnabled())));
            configs.add(config(CFG_HOTBAR_ITEM_COUNTS,
                    context.getString(R.string.mod_config_hotbar_item_counts),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isHotbarItemCountsEnabled())));
            for (int slot = 1; slot <= 9; slot++) {
                String enabledKey = hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_ENABLED);
                String overlayKey = ModIds.HOTBAR_SLOT + ":" + slot;
                configs.add(config(enabledKey,
                        context.getString(R.string.mod_config_hotbar_slot_enabled, slot),
                        UnifiedMod.ConfigType.TOGGLE,
                        "true", "", "",
                        String.valueOf(manager.isHotbarSlotEnabled(slot))));
                configs.add(config(hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_SIZE),
                        context.getString(R.string.mod_config_hotbar_slot_size, slot),
                        UnifiedMod.ConfigType.SLIDER_INT,
                        "56", "20", "100",
                        String.valueOf(manager.getOverlayButtonSize(overlayKey)), enabledKey));
                configs.add(config(hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_OPACITY),
                        context.getString(R.string.mod_config_hotbar_slot_opacity, slot),
                        UnifiedMod.ConfigType.SLIDER_INT,
                        "100", "0", "100",
                        String.valueOf(manager.getOverlayOpacity(overlayKey)), enabledKey));
            }
        }

        if (ModIds.AUTO_SPRINT.equals(modId)) {
            configs.add(config(CFG_AUTO_SPRINT_KEYBIND,
                    context.getString(R.string.mod_config_auto_sprint_keybind),
                    UnifiedMod.ConfigType.KEYBIND,
                    String.valueOf(manager.getDefaultInbuiltModKeybind(modId)), "", "",
                    String.valueOf(manager.getAutoSprintKeybind())));
        } else if (ModIds.VIRTUAL_CURSOR.equals(modId)) {
            configs.add(config(CFG_CURSOR_SENSITIVITY,
                    context.getString(R.string.mod_config_cursor_sensitivity_percent),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "120", "10", "200",
                    String.valueOf(manager.getCursorSensitivity())));
        } else if (ModIds.ZOOM.equals(modId)) {
            configs.add(config(CFG_ZOOM_LEVEL,
                    context.getString(R.string.mod_config_zoom_level_percent),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "10", "-20", "100",
                    String.valueOf(manager.getZoomLevel())));
            configs.add(config(CFG_ZOOM_TRANSITION,
                    context.getString(R.string.mod_config_zoom_transition),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "150", "0", "1000",
                    String.valueOf(manager.getZoomTransitionDuration())));
            configs.add(config(CFG_ZOOM_KEYBIND,
                    context.getString(R.string.mod_config_zoom_keybind),
                    UnifiedMod.ConfigType.KEYBIND,
                    String.valueOf(manager.getDefaultInbuiltModKeybind(modId)), "", "",
                    String.valueOf(manager.getZoomKeybind())));
        } else if (ModIds.GYRO.equals(modId)) {
            configs.add(config(CFG_GYRO_SENSITIVITY_MULTIPLIER,
                    context.getString(R.string.mod_config_gyro_sensitivity_multiplier),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "100", "25", "5000",
                    String.valueOf(manager.getGyroSensitivityMultiplier())));
            configs.add(config(CFG_GYRO_SENSITIVITY_X,
                    context.getString(R.string.mod_config_gyro_horizontal_speed),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "100", "10", "300",
                    String.valueOf(manager.getGyroSensitivityX())));
            configs.add(config(CFG_GYRO_SENSITIVITY_Y,
                    context.getString(R.string.mod_config_gyro_vertical_speed),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "100", "10", "300",
                    String.valueOf(manager.getGyroSensitivityY())));
            configs.add(config(CFG_GYRO_INVERT_X,
                    context.getString(R.string.mod_config_gyro_invert_x),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isGyroInvertX())));
            configs.add(config(CFG_GYRO_INVERT_Y,
                    context.getString(R.string.mod_config_gyro_invert_y),
                    UnifiedMod.ConfigType.TOGGLE,
                    "false", "", "",
                    String.valueOf(manager.isGyroInvertY())));
            configs.add(config(CFG_GYRO_DEADZONE,
                    context.getString(R.string.mod_config_gyro_small_movement_filter),
                    UnifiedMod.ConfigType.SLIDER_INT,
                    "5", "0", "100",
                    String.valueOf(manager.getGyroDeadzone())));
        }
        if (!ModIds.CHICK_PET.equals(modId) && !ModIds.AUTO_SPRINT.equals(modId) && !ModIds.ZOOM.equals(modId)) {
            configs.add(activationKeybind(context, manager, modId));
        }
        return configs;
    }

    private static UnifiedMod.ConfigEntry activationKeybind(Context context, InbuiltModManager manager, String modId) {
        return config(CFG_ACTIVATION_KEYBIND,
                context.getString(R.string.mod_config_activation_keybind),
                UnifiedMod.ConfigType.KEYBIND,
                String.valueOf(manager.getDefaultInbuiltModKeybind(modId)), "", "",
                String.valueOf(manager.getInbuiltModKeybind(modId)));
    }

    private static UnifiedMod.ConfigEntry config(String key, String displayName,
                                                 UnifiedMod.ConfigType type,
                                                 String defaultValue, String minValue,
                                                 String maxValue, String currentValue) {
        return config(key, displayName, type, defaultValue, minValue, maxValue, currentValue, "");
    }

    private static UnifiedMod.ConfigEntry config(String key, String displayName,
                                                 UnifiedMod.ConfigType type,
                                                 String defaultValue, String minValue,
                                                 String maxValue, String currentValue,
                                                 String dependsOn) {
        return new UnifiedMod.ConfigEntry(
                key, displayName, type, defaultValue, minValue, maxValue,
                currentValue, dependsOn
        );
    }

    private static String hotbarSlotConfigKey(int slot, String setting) {
        return CFG_HOTBAR_SLOT_PREFIX + slot + "_" + setting;
    }

    private static void setEnabled(InbuiltModManager manager, UnifiedMod mod, boolean enabled) {
        manager.setInbuiltModEnabled(mod.getId(), enabled);
        InbuiltOverlayManager overlayManager = InbuiltOverlayManager.getInstance();
        if (overlayManager != null) {
            overlayManager.handleModToggle(mod.getId(), enabled);
            if (enabled && ModIds.FPS_UNLOCKER.equals(mod.getId()) && !overlayManager.isModActive(mod.getId())) {
                mod.applyEnabled(false);
            }
        }
    }

    private static void setConfig(InbuiltModManager manager, UnifiedMod mod, UnifiedMod.ConfigEntry config,
                                  String value) {
        if (ModIds.HOTBAR_SLOT.equals(mod.getId()) && setHotbarSlotConfig(manager, config.key, value)) return;
        switch (config.key) {
            case CFG_ACTIVATION_KEYBIND:
                manager.setInbuiltModKeybind(mod.getId(), parseInt(value, manager.getInbuiltModKeybind(mod.getId())));
                break;
            case CFG_EDIT_CONTROLS:
                InbuiltOverlayManager overlayManager = InbuiltOverlayManager.getInstance();
                if (overlayManager != null) overlayManager.openPojavControlsEditor();
                break;
            case CFG_OVERLAY_SIZE:
                manager.setOverlayButtonSize(mod.getId(), parseInt(value, manager.getOverlayButtonSize(mod.getId())));
                break;
            case CFG_OVERLAY_OPACITY:
                manager.setOverlayOpacity(mod.getId(), parseInt(value, manager.getOverlayOpacity(mod.getId())));
                break;
            case CFG_OVERLAY_LOCK:
                manager.setOverlayLocked(mod.getId(), parseBoolean(value));
                break;
            case CFG_OVERLAY_SHOW_EVERYWHERE:
                manager.setOverlayShowEverywhere(mod.getId(), parseBoolean(value));
                break;
            case CFG_HIDE_LAUNCHER_HUD:
                manager.setLauncherHudHideEnabled(parseBoolean(value));
                InbuiltOverlayManager hudManager = InbuiltOverlayManager.getInstance();
                if (hudManager != null) hudManager.refreshRuntimeVisibility();
                break;
            case CFG_AUTO_SPRINT_KEYBIND:
                manager.setAutoSprintKeybind(parseInt(value, manager.getAutoSprintKeybind()));
                break;
            case CFG_CURSOR_SENSITIVITY:
                manager.setCursorSensitivity(parseInt(value, manager.getCursorSensitivity()));
                break;
            case CFG_TARGET_FPS:
                manager.setFpsUnlockerTarget(parseInt(value, manager.getFpsUnlockerTarget()));
                InbuiltOverlayManager fpsManager = InbuiltOverlayManager.getInstance();
                if (fpsManager != null) fpsManager.applyConfigurationChanges(mod.getId());
                break;
            case CFG_ZOOM_LEVEL:
                manager.setZoomLevel(parseInt(value, manager.getZoomLevel()));
                break;
            case CFG_ZOOM_TRANSITION:
                manager.setZoomTransitionDuration(parseInt(value, manager.getZoomTransitionDuration()));
                break;
            case CFG_ZOOM_KEYBIND:
                manager.setZoomKeybind(parseInt(value, manager.getZoomKeybind()));
                break;
            case CFG_GYRO_SENSITIVITY_MULTIPLIER:
                manager.setGyroSensitivityMultiplier(parseInt(value, manager.getGyroSensitivityMultiplier()));
                break;
            case CFG_GYRO_SENSITIVITY_X:
                manager.setGyroSensitivityX(parseInt(value, manager.getGyroSensitivityX()));
                break;
            case CFG_GYRO_SENSITIVITY_Y:
                manager.setGyroSensitivityY(parseInt(value, manager.getGyroSensitivityY()));
                break;
            case CFG_GYRO_INVERT_X:
                manager.setGyroInvertX(parseBoolean(value));
                break;
            case CFG_GYRO_INVERT_Y:
                manager.setGyroInvertY(parseBoolean(value));
                break;
            case CFG_GYRO_DEADZONE:
                manager.setGyroDeadzone(parseInt(value, manager.getGyroDeadzone()));
                break;
            case CFG_HOTBAR_ITEM_ICONS:
                manager.setHotbarItemIconsEnabled(parseBoolean(value));
                break;
            case CFG_HOTBAR_ITEM_COUNTS:
                manager.setHotbarItemCountsEnabled(parseBoolean(value));
                break;
            default:
                break;
        }
    }

    private static boolean setHotbarSlotConfig(InbuiltModManager manager, String key, String value) {
        for (int slot = 1; slot <= 9; slot++) {
            String overlayKey = ModIds.HOTBAR_SLOT + ":" + slot;
            if (hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_ENABLED).equals(key)) {
                manager.setHotbarSlotEnabled(slot, parseBoolean(value));
                return true;
            }
            if (hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_SIZE).equals(key)) {
                manager.setOverlayButtonSize(overlayKey, parseInt(value, manager.getOverlayButtonSize(overlayKey)));
                return true;
            }
            if (hotbarSlotConfigKey(slot, CFG_HOTBAR_SLOT_OPACITY).equals(key)) {
                manager.setOverlayOpacity(overlayKey, parseInt(value, manager.getOverlayOpacity(overlayKey)));
                return true;
            }
        }
        return false;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static boolean parseBoolean(String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    private static List<UnifiedMod> loadRustCatalogMods(Activity activity, Context stringsContext,
            InbuiltModManager manager, InbuiltOverlayManager overlayManager,
            String groupName, List<UnifiedMod> existing) {
        Set<String> present = new HashSet<>();
        for (UnifiedMod mod : existing) present.add(mod.getId());
        List<RustCore.ModuleDef> catalog = RustCore.INSTANCE.modules();
        if (catalog.isEmpty()) catalog = fallbackRustCatalog();
        List<UnifiedMod> extra = new ArrayList<>();
        for (RustCore.ModuleDef def : catalog) {
            String id = def.getId();
            if (present.contains(id) || RUST_COVERED_BY_NATIVE.contains(id)) continue;
            present.add(id);
            int nameRes = rustNameRes(id), descRes = rustDescriptionRes(id);
            if (nameRes == 0 || descRes == 0) continue;
            if (RUST_NATIVE_BACKED.contains(id))
                extra.add(create(activity, stringsContext, manager, overlayManager, id, nameRes, descRes, groupName));
            else extra.add(createRustBacked(stringsContext, def, groupName, nameRes, descRes));
        }
        return extra;
    }
    private static String rustHudAlias(String id) {
        if (ModIds.FPS_DISPLAY.equals(id)) return "fps";
        if (ModIds.CPS_DISPLAY.equals(id)) return "cps";
        return null;
    }
    private static UnifiedMod createRustBacked(Context ctx, RustCore.ModuleDef def,
            String groupName, int nameRes, int descRes) {
        String id = def.getId();
        List<UnifiedMod.ConfigEntry> configs = new ArrayList<>();
        boolean overlayType = "crosshair".equals(id) || "keystrokes".equals(id);
        boolean hudType = "reach".equals(id) || "ping".equals(id) || "coords".equals(id);

        // BUG 4: every panel open reads the live value from the Rust core so
        // settings never appear reset; BUG 6: detailed per-module settings.
        if ("crosshair".equals(id)) {
            configs.add(config("size", ctx.getString(R.string.rust_gui_setting_size, rustInt(id, "size", 6)),
                    UnifiedMod.ConfigType.SLIDER_INT, "6", "1", "30", rustSettingString(id, "size", 6)));
            configs.add(config("thickness", ctx.getString(R.string.rust_gui_setting_thickness, rustInt(id, "thickness", 2)),
                    UnifiedMod.ConfigType.SLIDER_INT, "2", "1", "8", rustSettingString(id, "thickness", 2)));
            configs.add(config("gap", ctx.getString(R.string.rust_gui_setting_gap, rustInt(id, "gap", 2)),
                    UnifiedMod.ConfigType.SLIDER_INT, "2", "0", "15", rustSettingString(id, "gap", 2)));
            configs.add(config("outline", ctx.getString(R.string.rust_gui_setting_outline),
                    UnifiedMod.ConfigType.TOGGLE, "true", "", "", rustSettingString(id, "outline", true)));
            configs.add(config("color", ctx.getString(R.string.rust_gui_setting_color),
                    UnifiedMod.ConfigType.COLOR, "#FFFFFFFF", "", "", rustColorString(id, "color", 0xFFFFFFFF)));
            configs.add(config("shape", ctx.getString(R.string.rust_gui_setting_shape),
                    UnifiedMod.ConfigType.RADIO, "plus", "", "", rustSettingString(id, "shape", "plus")));
        } else if ("keystrokes".equals(id)) {
            configs.add(config("size", ctx.getString(R.string.rust_gui_setting_size, rustInt(id, "size", 24)),
                    UnifiedMod.ConfigType.SLIDER_INT, "24", "12", "48", rustSettingString(id, "size", 24)));
            configs.add(config("mouse_buttons", ctx.getString(R.string.rust_gui_setting_mouse_buttons),
                    UnifiedMod.ConfigType.TOGGLE, "false", "", "", rustSettingString(id, "mouse_buttons", false)));
            configs.add(config("background_opacity", ctx.getString(R.string.rust_gui_setting_background_opacity, rustInt(id, "background_opacity", 40)),
                    UnifiedMod.ConfigType.SLIDER_INT, "40", "0", "100", rustSettingString(id, "background_opacity", 40)));
            configs.add(config("text_opacity", ctx.getString(R.string.rust_gui_setting_text_opacity, rustInt(id, "text_opacity", 100)),
                    UnifiedMod.ConfigType.SLIDER_INT, "100", "10", "100", rustSettingString(id, "text_opacity", 100)));
            configs.add(config("highlight_color", ctx.getString(R.string.rust_gui_setting_highlight_color),
                    UnifiedMod.ConfigType.COLOR, "#FF4CAF50", "", "", rustColorString(id, "highlight_color", 0xFF4CAF50)));
            configs.add(config("show_touch", ctx.getString(R.string.rust_gui_setting_show_touch),
                    UnifiedMod.ConfigType.TOGGLE, "false", "", "", rustSettingString(id, "show_touch", false)));
        } else if ("reach".equals(id)) {
            configs.add(config("decimals", ctx.getString(R.string.rust_gui_setting_decimals, rustInt(id, "decimals", 1)),
                    UnifiedMod.ConfigType.SLIDER_INT, "1", "0", "3", rustSettingString(id, "decimals", 1)));
        } else if ("coords".equals(id)) {
            configs.add(config("show_axis_labels", ctx.getString(R.string.rust_gui_setting_show_axis_labels),
                    UnifiedMod.ConfigType.TOGGLE, "true", "", "", rustSettingString(id, "show_axis_labels", true)));
        } else if ("config_autosave".equals(id)) {
            configs.add(config("interval_seconds", ctx.getString(R.string.rust_gui_setting_interval, rustInt(id, "interval_seconds", 30)),
                    UnifiedMod.ConfigType.SLIDER_INT, "30", "5", "60", rustSettingString(id, "interval_seconds", 30)));
        }

        if (hudType) {
            int scale = rustHudScale(id);
            configs.add(config("scale_percent", ctx.getString(R.string.rust_gui_hud_scale, scale),
                    UnifiedMod.ConfigType.SLIDER_INT, "100", "50", "200", String.valueOf(scale)));
        }
        if (overlayType || hudType) {
            configs.add(config("opacity", ctx.getString(R.string.rust_gui_setting_opacity, rustInt(id, "opacity", 100)),
                    UnifiedMod.ConfigType.SLIDER_INT, "100", "10", "100", rustSettingString(id, "opacity", 100)));
        }
        if ("ping".equals(id) || "coords".equals(id)) {
            configs.add(config("background_opacity", ctx.getString(R.string.rust_gui_setting_background_opacity, rustInt(id, "background_opacity", 40)),
                    UnifiedMod.ConfigType.SLIDER_INT, "40", "0", "100", rustSettingString(id, "background_opacity", 40)));
        }
        if (overlayType || hudType) {
            int[] pos = overlayType ? rustOverlayDefaultPosition(ctx, id) : rustHudPosition(id);
            int px = rustInt(id, "position_x", pos[0]);
            int py = rustInt(id, "position_y", pos[1]);
            configs.add(config("position_x", ctx.getString(R.string.rust_gui_setting_position_x, px),
                    UnifiedMod.ConfigType.SLIDER_INT, String.valueOf(pos[0]), "0", "4096", String.valueOf(px)));
            configs.add(config("position_y", ctx.getString(R.string.rust_gui_setting_position_y, py),
                    UnifiedMod.ConfigType.SLIDER_INT, String.valueOf(pos[1]), "0", "4096", String.valueOf(py)));
        }

        UnifiedMod result = new UnifiedMod(id, ctx.getString(nameRes), ctx.getString(descRes), MOD_ID,
                UnifiedMod.Source.INBUILT, RustCore.INSTANCE.isModuleEnabled(id),
                configs, true, GROUP_ID, groupName,
                (mod, enabled) -> {
                    RustCore.INSTANCE.setModuleEnabled(mod.getId(), enabled);
                    RustCore.INSTANCE.save();
                    RustClientOverlay o = RustClientOverlay.getCurrent();
                    if (o != null) o.onModuleToggle(mod.getId(), enabled);
                },
                (mod, entry, value) -> {
                    applyRustSetting(mod.getId(), entry, value);
                    RustClientOverlay o = RustClientOverlay.getCurrent();
                    if (o != null) o.onModuleSettingChanged(mod.getId());
                });
        result.setLocalConfigSchema(createRustConfigSchema(ctx, result));
        return result;
    }

    private static int rustInt(String modId, String key, int fallback) {
        Object v = RustCore.INSTANCE.moduleSetting(modId, key, fallback);
        return v instanceof Number ? ((Number) v).intValue() : fallback;
    }

    private static String rustSettingString(String modId, String key, Object fallback) {
        return String.valueOf(RustCore.INSTANCE.moduleSetting(modId, key, fallback));
    }

    private static String rustColorString(String modId, String key, int fallback) {
        Object v = RustCore.INSTANCE.moduleSetting(modId, key, fallback);
        int color = v instanceof Number ? ((Number) v).intValue() : parseColor(String.valueOf(v), fallback);
        return String.format(java.util.Locale.ROOT, "#%08X", color);
    }

    private static int parseColor(String value, int fallback) {
        if (value == null || value.isEmpty()) return fallback;
        try { return android.graphics.Color.parseColor(value.trim()); } catch (Exception ignored) { }
        try { return (int) Long.parseLong(value.trim()); } catch (Exception ignored) { }
        return fallback;
    }

    private static RustCore.HudValue rustHudValue(String id) {
        for (RustCore.HudValue v : RustCore.INSTANCE.hudSnapshot()) {
            if (v.getId().equals(id)) return v;
        }
        return null;
    }

    private static int rustHudScale(String id) {
        RustCore.HudValue v = rustHudValue(id);
        return v != null ? Math.round(v.getScale() * 100f) : 100;
    }

    private static int[] rustHudPosition(String id) {
        RustCore.HudValue v = rustHudValue(id);
        return new int[]{v != null ? v.getX() : 24, v != null ? v.getY() : 24};
    }

    private static int[] rustOverlayDefaultPosition(Context ctx, String id) {
        android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
        int d = Math.max(1, Math.round(m.density));
        if ("crosshair".equals(id)) {
            int side = 144 * d;
            return new int[]{Math.max(0, (m.widthPixels - side) / 2), Math.max(0, (m.heightPixels - side) / 2)};
        }
        int height = 280 * d;
        return new int[]{18 * d, Math.max(m.heightPixels - height - 28 * d, 24 * d)};
    }

    /** BUG 4: persist with the correct JSON type, mirror HUD layout keys, flush. */
    private static void applyRustSetting(String modId, UnifiedMod.ConfigEntry entry, String value) {
        Object typed;
        switch (entry.type) {
            case TOGGLE: typed = parseBoolean(value); break;
            case COLOR: typed = parseColor(value, parseColor(entry.defaultValue, 0xFFFFFFFF)); break;
            case SLIDER_INT: typed = parseInt(value, parseInt(entry.defaultValue, 0)); break;
            default: typed = value; break;
        }
        RustCore.INSTANCE.setModuleSetting(modId, entry.key, typed);
        if ("scale_percent".equals(entry.key) || "position_x".equals(entry.key) || "position_y".equals(entry.key)) {
            RustCore.HudValue v = rustHudValue(modId);
            if (v != null) {
                int x = v.getX();
                int y = v.getY();
                int scale = Math.round(v.getScale() * 100f);
                if ("position_x".equals(entry.key)) x = parseInt(value, x);
                if ("position_y".equals(entry.key)) y = parseInt(value, y);
                if ("scale_percent".equals(entry.key)) scale = parseInt(value, scale);
                RustCore.INSTANCE.setHudElement(modId, x, y, scale, v.getStyle());
            }
        }
        RustCore.INSTANCE.save();
    }

    private static RuntimeConfigSchema createRustConfigSchema(Context context, UnifiedMod mod) {
        try {
            JSONArray categories = new JSONArray();
            categories.put(configCategory(context, "appearance", R.string.mod_config_category_appearance));
            categories.put(configCategory(context, "behavior", R.string.mod_config_category_behavior));
            JSONArray nodes = new JSONArray();
            for (UnifiedMod.ConfigEntry entry : mod.getConfigEntries()) {
                JSONObject node = configNode(mod, entry.key, rustSettingCategory(entry.key));
                node.put("current_value", entry.currentValue);
                if ("shape".equals(entry.key)) {
                    JSONArray options = new JSONArray();
                    options.put(new JSONObject().put("value", "plus").put("label", context.getString(R.string.rust_gui_shape_plus)));
                    options.put(new JSONObject().put("value", "cross").put("label", context.getString(R.string.rust_gui_shape_cross)));
                    options.put(new JSONObject().put("value", "dot").put("label", context.getString(R.string.rust_gui_shape_dot)));
                    options.put(new JSONObject().put("value", "circle").put("label", context.getString(R.string.rust_gui_shape_circle)));
                    node.put("options", options);
                }
                nodes.put(node);
            }
            return RuntimeConfigSchema.parse(new JSONObject().put("version", 2)
                    .put("default_category", "appearance")
                    .put("categories", categories).put("nodes", nodes).toString());
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to build rust config schema", e);
        }
    }

    private static String rustSettingCategory(String key) {
        switch (key) {
            case "mouse_buttons":
            case "show_touch":
            case "show_axis_labels":
            case "interval_seconds":
            case "decimals":
                return "behavior";
            default:
                return "appearance";
        }
    }
    private static List<RustCore.ModuleDef> fallbackRustCatalog() {
        List<RustCore.ModuleDef> c = new ArrayList<>();
        for (String id : new String[]{"reach","crosshair","keystrokes","ping","coords","config_autosave",
                ModIds.FPS_UNLOCKER, ModIds.VIRTUAL_CURSOR, ModIds.POJAV_CONTROLS,
                ModIds.CHICK_PET, ModIds.MORE_BUTTONS})
            c.add(new RustCore.ModuleDef(id, id, "", "client", false, null, null));
        return c;
    }
    private static int rustNameRes(String id) {
        switch (id) {
            case "reach": return R.string.rust_gui_module_reach_name;
            case "crosshair": return R.string.rust_gui_module_crosshair_name;
            case "keystrokes": return R.string.rust_gui_module_keystrokes_name;
            case "ping": return R.string.rust_gui_module_ping_name;
            case "coords": return R.string.rust_gui_module_coords_name;
            case "config_autosave": return R.string.rust_gui_module_config_autosave_name;
            case ModIds.FPS_UNLOCKER: return R.string.rust_gui_module_fps_unlocker_name;
            case ModIds.VIRTUAL_CURSOR: return R.string.rust_gui_module_virtual_cursor_name;
            case ModIds.POJAV_CONTROLS: return R.string.rust_gui_module_pojav_controls_name;
            case ModIds.CHICK_PET: return R.string.rust_gui_module_chick_pet_name;
            case ModIds.MORE_BUTTONS: return R.string.rust_gui_module_more_buttons_name;
            default: return 0;
        }
    }
    private static int rustDescriptionRes(String id) {
        switch (id) {
            case "reach": return R.string.rust_gui_module_reach_description;
            case "crosshair": return R.string.rust_gui_module_crosshair_description;
            case "keystrokes": return R.string.rust_gui_module_keystrokes_description;
            case "ping": return R.string.rust_gui_module_ping_description;
            case "coords": return R.string.rust_gui_module_coords_description;
            case "config_autosave": return R.string.rust_gui_module_config_autosave_description;
            case ModIds.FPS_UNLOCKER: return R.string.rust_gui_module_fps_unlocker_description;
            case ModIds.VIRTUAL_CURSOR: return R.string.rust_gui_module_virtual_cursor_description;
            case ModIds.POJAV_CONTROLS: return R.string.rust_gui_module_pojav_controls_description;
            case ModIds.CHICK_PET: return R.string.rust_gui_module_chick_pet_description;
            case ModIds.MORE_BUTTONS: return R.string.rust_gui_module_more_buttons_description;
            default: return 0;
        }
    }
}