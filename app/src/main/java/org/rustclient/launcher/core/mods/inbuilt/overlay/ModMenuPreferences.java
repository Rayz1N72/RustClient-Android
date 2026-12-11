package org.rustclient.launcher.core.mods.inbuilt.overlay;

import android.content.Context;
import android.content.SharedPreferences;

final class ModMenuPreferences {
    private final SharedPreferences prefs;

    ModMenuPreferences(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("mod_menu_wind_appearance", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("wide_glass_layout_migrated", false)) {
            SharedPreferences.Editor editor = prefs.edit();
            if (prefs.getInt("width", 55) <= 60) editor.putInt("width", 84);
            if (prefs.getInt("list_width", 52) <= 60) editor.putInt("list_width", 84);
            editor.putBoolean("wide_glass_layout_migrated", true).apply();
        }
    }

    int number(String key, int fallback, int min, int max) {
        return ModMenuGeometry.clamp(prefs.getInt(key, fallback), min, max);
    }

    boolean flag(String key, boolean fallback) { return prefs.getBoolean(key, fallback); }
    void put(String key, int value) { prefs.edit().putInt(key, value).apply(); }
    void put(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
    int mode() { return number("theme", 1, 0, 2); }
    int accentSource() { return number("accent_source", 0, 0, 1); }
    int customAccent() { return prefs.getInt("accent", 0xFF737380) | 0xFF000000; }
    int palette() {
        String id = prefs.getString("palette_id", null);
        if (id != null) {
            for (int i = 0; i < ModMenuTheme.PRESET_IDS.length; i++) {
                if (id.equals(ModMenuTheme.PRESET_IDS[i])) return i;
            }
            return 0;
        }
        if (!prefs.contains("palette")) return 0;
        int[] legacy = {0, 0, 5, 3, 6, 1, 2, 4, 7, 3, 1, 5, 8, 5, 7, 0};
        int previous = prefs.getInt("palette", 0);
        int migrated = previous >= 0 && previous < legacy.length ? legacy[previous] : 0;
        setPalette(migrated);
        return migrated;
    }

    void setPalette(int index) {
        int selected = ModMenuGeometry.clamp(index, 0, ModMenuTheme.PRESET_IDS.length - 1);
        prefs.edit().putString("palette_id", ModMenuTheme.PRESET_IDS[selected]).remove("palette").apply();
    }
    int elementRadius() { return number("element_radius", 12, 4, 18); }
    int radius() { return number("radius", 20, 8, 28); }
    int textScale() { return number("text_scale", 100, 85, 135); }
    /** Wide default keeps two-column module labels readable without filling the display. */
    int width(boolean compact) { return number(compact ? "list_width" : "width", 84, 35, 100); }
    int height() { return number("height", 100, 55, 100); }
    int positionX() { return number("position_x", 500, 0, 1000); }
    int positionY() { return number("position_y", 500, 0, 1000); }
    int dim() { return number("dim", 10, 0, 60); }
    int blurStrength() { return number("blur_strength", 50, 0, 100); }
    int buttonSize() { return number("button_size", 53, 32, 76); }
    int buttonShape() { return number("button_shape", 1, 0, 2); }
    int notificationPosition() { return number("notification_position", 5, 0, 5); }
    int notificationDuration() { return number("notification_duration", 2500, 1000, 6000); }
    int notificationLimit() { return number("notification_limit", 3, 1, 4); }
    boolean notificationProgress() { return flag("notification_progress", true); }
    boolean notificationCompact() { return flag("notification_compact", false); }
    boolean notifyDisabled() { return flag("notification_disabled", false); }

    void saveGeometry(int width, int height, int x, int y, boolean compact) {
        prefs.edit().putInt(compact ? "list_width" : "width", width).putInt("height", height)
                .putInt("position_x", x).putInt("position_y", y).apply();
    }

    void resetPosition() {
        prefs.edit().remove("width").remove("list_width").remove("height")
                .remove("position_x").remove("position_y").apply();
    }

    void reset() { prefs.edit().clear().apply(); }
}
