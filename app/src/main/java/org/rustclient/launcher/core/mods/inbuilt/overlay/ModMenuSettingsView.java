package org.rustclient.launcher.core.mods.inbuilt.overlay;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.rustclient.launcher.R;
import org.rustclient.launcher.core.mods.inbuilt.manager.InbuiltModManager;
import org.rustclient.launcher.core.mods.inbuilt.model.ModIds;

import java.util.Locale;
import java.util.function.Consumer;

final class ModMenuSettingsView {
    private final Context context;
    private final ModMenuTheme theme;
    private final ModMenuPreferences prefs;
    private final Runnable changed;
    private final Consumer<String> live;
    private final LinearLayout page;

    ModMenuSettingsView(Context context, LinearLayout host, Runnable changed,
                        Consumer<String> live) {
        this.context = context;
        this.theme = new ModMenuTheme(context);
        this.prefs = new ModMenuPreferences(context);
        this.changed = changed;
        this.live = live;
        this.page = new LinearLayout(context);
        this.page.setOrientation(LinearLayout.VERTICAL);
        host.addView(page, new LinearLayout.LayoutParams(-1, -2));

        floatingButton();
        unlimitedFps();
        panelBlur();
        controls();
    }

    private void floatingButton() {
        slider(R.string.mm_button_size, "button_size", prefs.buttonSize(), 32, 76, " dp");
        boundSlider(R.string.mod_menu_button_opacity, R.id.seekbar_mod_menu_button_opacity,
                R.id.text_mod_menu_button_opacity, 0, 100);
        toggle(R.string.mm_pause_only, R.string.mm_pause_only_hint, R.id.switch_pause_menu_only);
    }

    private void unlimitedFps() {
        CompoundButton control = toggle(R.string.mm_unlimited_fps,
                R.string.mm_unlimited_fps_hint, R.id.switch_fps_unlocker);
        InbuiltModManager manager = InbuiltModManager.getInstance(context);
        control.setChecked(manager.resolveInbuiltModEnabled(ModIds.FPS_UNLOCKER, false));
        control.setOnCheckedChangeListener((button, enabled) -> {
            if (enabled) manager.setFpsUnlockerTarget(0);
            manager.setInbuiltModEnabled(ModIds.FPS_UNLOCKER, enabled);
            InbuiltOverlayManager overlayManager = InbuiltOverlayManager.getInstance();
            if (overlayManager != null) {
                overlayManager.handleModToggle(ModIds.FPS_UNLOCKER, enabled);
                boolean applied = overlayManager.isModActive(ModIds.FPS_UNLOCKER);
                if (applied != enabled) button.setChecked(applied);
            }
        });
    }

    private void panelBlur() {
        slider(R.string.mm_panel_blur, "blur_strength", prefs.blurStrength(), 0, 100, "%");
    }

    private void controls() {
        LinearLayout keybind = row(R.string.mod_menu_keybind, R.string.mm_keybind_hint);
        keybind.setId(R.id.setting_mod_menu_keybind);
        TextView value = control(keybind, context.getString(R.string.mod_menu_keybind_unbound));
        value.setId(R.id.mod_menu_keybind_value);
        value.setClickable(false);

        LinearLayout resetRow = row(R.string.mm_reset_appearance, R.string.mm_reset_hint);
        TextView reset = control(resetRow, context.getString(R.string.reset));
        reset.setOnClickListener(v -> {
            prefs.reset();
            InbuiltModManager manager = InbuiltModManager.getInstance(context);
            manager.setModMenuOpacity(100);
            manager.setModMenuButtonOpacity(100);
            changed.run();
        });
    }

    private LinearLayout row(int title, int description) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(theme.dp(10), theme.dp(7), theme.dp(9), theme.dp(7));
        row.setMinimumHeight(theme.dp(48));
        row.setBackground(theme.shape(theme.raised, theme.corner, false));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, theme.dp(3), 0, theme.dp(3));
        page.addView(row, params);
        row.addView(labels(title, description), new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private LinearLayout labels(int title, int description) {
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(0, 0, theme.dp(8), 0);
        labels.addView(theme.label(context.getString(title), 12, true));
        if (description != 0) {
            TextView desc = theme.label(context.getString(description), 10, false);
            desc.setPadding(0, theme.dp(3), 0, 0);
            labels.addView(desc);
        }
        return labels;
    }

    private CompoundButton toggle(int title, int description, int id) {
        LinearLayout row = row(title, description);
        ModMenuToggle control = new ModMenuToggle(context);
        control.setId(id);
        control.setContentDescription(context.getString(title));
        theme.toggle(control);
        row.addView(control, new LinearLayout.LayoutParams(theme.dp(44), theme.dp(40)));
        row.setOnClickListener(v -> control.setChecked(!control.isChecked()));
        return control;
    }

    private void slider(int title, String key, int value, int min, int max, String unit) {
        LinearLayout box = sliderBox(title);
        LinearLayout heading = (LinearLayout) box.getChildAt(0);
        TextView amount = theme.label(value(value, unit), 10, false);
        heading.addView(amount);
        SeekBar seek = new SeekBar(context);
        seek.setMin(min);
        seek.setMax(max);
        seek.setProgress(value);
        seek.setContentDescription(context.getString(title));
        theme.seek(seek);
        box.addView(seek, new LinearLayout.LayoutParams(-1, theme.dp(36)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                amount.setText(value(progress, unit));
                prefs.put(key, progress);
                live.accept(key);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private LinearLayout sliderBox(int title) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(theme.dp(3), theme.dp(8), theme.dp(3), 0);
        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(labels(title, 0), new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        page.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private void boundSlider(int title, int seekId, int textId, int min, int max) {
        LinearLayout box = sliderBox(title);
        TextView amount = theme.label("", 10, false);
        amount.setId(textId);
        ((LinearLayout) box.getChildAt(0)).addView(amount);
        SeekBar seek = new SeekBar(context);
        seek.setId(seekId);
        seek.setMin(min);
        seek.setMax(max);
        seek.setContentDescription(context.getString(title));
        theme.seek(seek);
        box.addView(seek, new LinearLayout.LayoutParams(-1, theme.dp(36)));
    }

    private TextView control(LinearLayout row, CharSequence text) {
        TextView value = theme.label(text, 11, false);
        theme.button(value, false);
        value.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(theme.dp(140), -2);
        params.setMarginStart(theme.dp(8));
        row.addView(value, params);
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.min(theme.dp(168), Math.max(theme.dp(96), Math.round((r - l) * 0.42f)));
            LinearLayout.LayoutParams current = (LinearLayout.LayoutParams) value.getLayoutParams();
            if (current.width != width) {
                current.width = width;
                value.setLayoutParams(current);
            }
        });
        return value;
    }

    private String value(int number, String unit) {
        return "ms".equals(unit) ? String.format(Locale.ROOT, "%.1f s", number / 1000f) : number + unit;
    }
}
