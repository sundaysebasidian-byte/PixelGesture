package com.pixelgesture;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;

import java.util.Locale;

/** Android 13's per-app choice wins; older releases use the same stored preference. */
public final class LanguageManager {
    private LanguageManager() {}
    private static final String MIGRATED = "platform_locale_initialized";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(AppConfig.PREFS, Context.MODE_PRIVATE);
    }

    static String current(Context base) {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = base.getSystemService(LocaleManager.class);
            if (manager != null) {
                LocaleList selected = manager.getApplicationLocales();
                if (!selected.isEmpty()) return supported(selected.get(0));
                // After migration an empty platform selection explicitly means system default.
                if (prefs(base).getBoolean(MIGRATED, false))
                    return supported(manager.getSystemLocales().get(0));
            }
        }
        return prefs(base).getString(AppConfig.LANGUAGE, AppConfig.LANGUAGE_ENGLISH);
    }

    private static String supported(Locale locale) {
        return locale != null && "zh".equals(locale.getLanguage())
                ? AppConfig.LANGUAGE_CHINESE : AppConfig.LANGUAGE_ENGLISH;
    }

    public static Context wrap(Context base) {
        Locale locale = localeFor(current(base));
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        if (locale.equals(configuration.getLocales().get(0))) return base;
        configuration.setLocale(locale);
        return base.createConfigurationContext(configuration);
    }

    public static String getString(Context base, int resourceId) { return wrap(base).getString(resourceId); }

    public static void setLanguage(Context base, String language) {
        prefs(base).edit().putString(AppConfig.LANGUAGE, language).apply();
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = base.getSystemService(LocaleManager.class);
            if (manager != null) manager.setApplicationLocales(LocaleList.forLanguageTags(localeFor(language).toLanguageTag()));
        }
    }

    public static void syncPlatformLocale(Context base) {
        if (Build.VERSION.SDK_INT < 33 || prefs(base).getBoolean(MIGRATED, false)) return;
        LocaleManager manager = base.getSystemService(LocaleManager.class);
        if (manager == null) return;
        String stored = prefs(base).getString(AppConfig.LANGUAGE, AppConfig.LANGUAGE_ENGLISH);
        prefs(base).edit().putBoolean(MIGRATED, true).apply();
        if (manager.getApplicationLocales().isEmpty())
            manager.setApplicationLocales(LocaleList.forLanguageTags(localeFor(stored).toLanguageTag()));
    }

    private static Locale localeFor(String language) {
        return AppConfig.LANGUAGE_CHINESE.equals(language) ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
    }
}
