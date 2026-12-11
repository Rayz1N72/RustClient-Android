package org.rustclient.launcher.util;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.PopupMenu;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.LocaleManagerCompat;
import androidx.core.os.LocaleListCompat;

import org.rustclient.launcher.R;

import java.util.Locale;

public class LanguageManager {

    private static final String PREFS_NAME = "settings";
    private static final String LANGUAGE_KEY = "language";
    private final Activity activity;

    public LanguageManager(Activity activity) {
        this.activity = activity;
    }

    public void applySavedLanguage() {
        String tag = getSavedLanguage(activity);
        Locale.setDefault(Locale.forLanguageTag(tag));
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
    }

    public static String getSavedLanguage(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedTag = prefs.getString(LANGUAGE_KEY, null);
        if (savedTag != null && !savedTag.isEmpty()) {
            String tag = normalizeLanguageTag(savedTag);
            if (!tag.equals(savedTag)) {
                prefs.edit().putString(LANGUAGE_KEY, tag).apply();
            }
            return tag;
        }
        return resolveLanguageTag(context);
    }

    /**
     * Resolves the language that is actually in use without ever falling back to a
     * stale {@link Locale#getDefault()}. AppCompat keeps its stored locales in a
     * separate file and only loads them lazily, so on the very first call in a
     * process {@link AppCompatDelegate#getApplicationLocales()} can still be empty.
     * The context configuration is the most reliable source at that point, otherwise
     * overlays opened early (for example the in-game mod menu) would render in the
     * device language instead of the language picked in the launcher.
     */
    public static String resolveLanguageTag(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(LANGUAGE_KEY, null);
        if (saved != null && !saved.isEmpty()) return normalizeLanguageTag(saved);

        // AppCompat keeps the per-app locale in its own record file and only loads it
        // lazily. Reading that file directly works in a brand new process where
        // AppCompatDelegate.getApplicationLocales() still returns an empty list.
        String recorded = readAppCompatRecord(context);
        if (recorded != null) return remember(context, recorded);

        LocaleListCompat locales = LocaleManagerCompat.getApplicationLocales(context);
        if (locales.isEmpty()) locales = AppCompatDelegate.getApplicationLocales();
        if (!locales.isEmpty()) {
            return remember(context, locales.get(0).toLanguageTag());
        }

        android.content.res.Configuration configuration = context.getResources().getConfiguration();
        android.os.LocaleList configured = configuration.getLocales();
        if (configured != null && !configured.isEmpty()) {
            // The context configuration can simply mirror the device locale, so it is
            // only used as a hint and never persisted.
            return normalizeLanguageTag(configured.get(0).toLanguageTag());
        }
        return normalizeLanguageTag(Locale.getDefault().toLanguageTag());
    }

    /** Reads the locale AppCompat persisted for the app without initialising it. */
    private static String readAppCompatRecord(Context context) {
        try {
            SharedPreferences record = context.getSharedPreferences(
                    "androidx.appcompat.app.AppCompatDelegate.application_locales_record_file",
                    Context.MODE_PRIVATE);
            String raw = record.getString("application_locales", null);
            if (raw == null || raw.trim().isEmpty()) return null;
            LocaleListCompat list = LocaleListCompat.forLanguageTags(raw);
            if (list.isEmpty()) return null;
            return normalizeLanguageTag(list.get(0).toLanguageTag());
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Caches a language that came from AppCompat or the framework so later reads are
     * stable even if those APIs are not ready yet. The device locale is never cached
     * here, that is what used to poison the panel with the system language.
     */
    private static String remember(Context context, String tag) {
        String normalized = normalizeLanguageTag(tag);
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                    .putString(LANGUAGE_KEY, normalized).apply();
        } catch (Exception ignored) {
        }
        return normalized;
    }

    /** Creates a resource context using the saved app language, including for non-AppCompat screens. */
    public static Context createLocalizedContext(Context base) {
        Locale locale = Locale.forLanguageTag(getSavedLanguage(base));
        android.content.res.Configuration configuration =
                new android.content.res.Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        return base.createConfigurationContext(configuration);
    }

    private static String currentApplicationLanguageTag() {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        return locales.isEmpty() ? Locale.getDefault().toLanguageTag() : locales.get(0).toLanguageTag();
    }

    private static String normalizeLanguageTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return Locale.getDefault().toLanguageTag();
        }
        int separator = tag.indexOf('-');
        String language = separator < 0 ? tag : tag.substring(0, separator);
        if ("idn".equalsIgnoreCase(language) || "in".equalsIgnoreCase(language)) {
            return "id" + (separator < 0 ? "" : tag.substring(separator));
        }
        return tag;
    }

    public void setAppLanguage(String languageCode) {
        languageCode = normalizeLanguageTag(languageCode);
        SharedPreferences.Editor editor = activity.getSharedPreferences(PREFS_NAME, Activity.MODE_PRIVATE).edit();
        editor.putString(LANGUAGE_KEY, languageCode);
        editor.commit();
        setLocale(languageCode, true);
    }

    private void setLocale(String languageCode, boolean recreateActivity) {
        Locale locale = Locale.forLanguageTag(languageCode);
        Locale.setDefault(locale);
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageCode));
        if (recreateActivity) {
            activity.recreate();
        }
    }

    public void showLanguageMenu(View anchor) {
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenuInflater().inflate(R.menu.language_menu, popup.getMenu());

        popup.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();

            // Keep English at the top (default language).
            // Sort all other languages alphabetically by their display name.
            if (itemId == R.id.action_english) {
                setAppLanguage("en");
                return true;
            } else if (itemId == R.id.action_arabic) {
                setAppLanguage("ar");
                return true;
            } else if (itemId == R.id.action_bangla) {
                setAppLanguage("bn");
                return true;
            } else if (itemId == R.id.action_chinese) {
                setAppLanguage("zh-CN");
                return true;
            } else if (itemId == R.id.action_french) {
                setAppLanguage("fr");
                return true;
            } else if (itemId == R.id.action_hindi) {
                setAppLanguage("hi");
                return true;
            } else if (itemId == R.id.action_indonesian) {
                setAppLanguage("id");
                return true;
            } else if (itemId == R.id.action_japanese) {
                setAppLanguage("ja");
                return true;
            } else if (itemId == R.id.action_korean) {
                setAppLanguage("ko");
                return true;
            } else if (itemId == R.id.action_portuguese) {
                setAppLanguage("pt");
                return true;
            } else if (itemId == R.id.action_russian) {
                setAppLanguage("ru");
                return true;
            } else if (itemId == R.id.action_spanish) {
                setAppLanguage("es");
                return true;
            } else if (itemId == R.id.action_thai) {
                setAppLanguage("th");
                return true;
            } else if (itemId == R.id.action_turkish) {
                setAppLanguage("tr");
                return true;
            } else if (itemId == R.id.action_vietnamese) {
                setAppLanguage("vi");
                return true;
            }
            return false;
        });

        popup.show();
    }

    public String getCurrentLanguage() {
        LocaleListCompat list = AppCompatDelegate.getApplicationLocales();
        if (list.isEmpty()) {
            return getSavedLanguage(activity);
        }
        return normalizeLanguageTag(list.get(0).toLanguageTag());
    }
}
