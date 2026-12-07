package com.example.Flavor;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

/**
 * Central wrapper around SharedPreferences for theme, language, UI behavior, and AI provider config.
 */
public final class AppPreferences {

    private static final String PREFS_NAME = "flavor_prefs";
    private static final String AI_CACHE_PREFS = "flavor_ai_cache";

    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_LANGUAGE_TAG = "language_tag";
    private static final String KEY_ANIMATIONS_ENABLED = "animations_enabled";
    private static final String KEY_COMPACT_CARDS = "compact_cards";

    private static final String KEY_AI_PROVIDER = "ai_provider";
    private static final String KEY_AI_API_KEY = "ai_api_key";
    private static final String KEY_AI_MODEL = "ai_model";
    private static final String KEY_AI_CUSTOM_URL = "ai_custom_url";
    private static final String KEY_FREE_AI_COOLDOWN_UNTIL = "free_ai_cooldown_until";

    public static final int THEME_SYSTEM = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_DARK = 2;

    public static final String LANG_SYSTEM = "";
    public static final String LANG_EN = "en";
    public static final String LANG_RU = "ru";

    public static final String PROVIDER_FREE = "FREE";
    public static final String PROVIDER_GEMINI = "GEMINI";
    public static final String PROVIDER_GROQ = "GROQ";
    public static final String PROVIDER_OPENAI = "OPENAI";

    public static final String DEFAULT_OPENAI_URL = "https://api.openai.com/v1/chat/completions";

    private AppPreferences() {}

    private static SharedPreferences getPrefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getThemeMode(Context context) {
        return getPrefs(context).getInt(KEY_THEME_MODE, THEME_SYSTEM);
    }

    public static void setThemeMode(Context context, int mode) {
        getPrefs(context).edit().putInt(KEY_THEME_MODE, mode).apply();
        applyTheme(context);
    }

    public static void applyTheme(Context context) {
        int mode = getThemeMode(context);
        switch (mode) {
            case THEME_LIGHT:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;
            case THEME_DARK:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;
            case THEME_SYSTEM:
            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }
    }

    public static String getLanguageTag(Context context) {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        if (!locales.isEmpty()) {
            String tags = locales.toLanguageTags();
            if (tags.startsWith("ru")) return LANG_RU;
            if (tags.startsWith("en")) return LANG_EN;
        }
        return getPrefs(context).getString(KEY_LANGUAGE_TAG, LANG_SYSTEM);
    }

    public static void setLanguageTag(Context context, String tag) {
        String safeTag = tag == null ? LANG_SYSTEM : tag;
        getPrefs(context).edit().putString(KEY_LANGUAGE_TAG, safeTag).apply();
        applyLanguage(safeTag);
    }

    public static void applyLanguage(String tag) {
        if (tag == null || tag.trim().isEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
        }
    }

    public static boolean isAnimationsEnabled(Context context) {
        return getPrefs(context).getBoolean(KEY_ANIMATIONS_ENABLED, true);
    }

    public static void setAnimationsEnabled(Context context, boolean enabled) {
        getPrefs(context).edit().putBoolean(KEY_ANIMATIONS_ENABLED, enabled).apply();
    }

    public static boolean isCompactCards(Context context) {
        return getPrefs(context).getBoolean(KEY_COMPACT_CARDS, false);
    }

    public static void setCompactCards(Context context, boolean compact) {
        getPrefs(context).edit().putBoolean(KEY_COMPACT_CARDS, compact).apply();
    }

    public static String getAiProvider(Context context) {
        return getPrefs(context).getString(KEY_AI_PROVIDER, PROVIDER_FREE);
    }

    public static void setAiProvider(Context context, String provider) {
        getPrefs(context).edit().putString(KEY_AI_PROVIDER, provider).apply();
    }

    public static String getAiApiKey(Context context) {
        return getPrefs(context).getString(KEY_AI_API_KEY, "");
    }

    public static void setAiApiKey(Context context, String apiKey) {
        getPrefs(context).edit().putString(KEY_AI_API_KEY, apiKey == null ? "" : apiKey.trim()).apply();
    }

    public static String getAiModel(Context context) {
        String saved = getPrefs(context).getString(KEY_AI_MODEL, "");
        if (saved == null || saved.trim().isEmpty()) {
            return getDefaultModelForProvider(getAiProvider(context));
        }
        return saved.trim();
    }

    public static void setAiModel(Context context, String model) {
        getPrefs(context).edit().putString(KEY_AI_MODEL, model == null ? "" : model.trim()).apply();
    }

    public static String getDefaultModelForProvider(String provider) {
        if (PROVIDER_GEMINI.equals(provider)) {
            return "gemini-2.5-flash";
        } else if (PROVIDER_GROQ.equals(provider)) {
            return "llama-3.3-70b-versatile";
        } else if (PROVIDER_OPENAI.equals(provider)) {
            return "gpt-4o-mini";
        }
        return "openai";
    }

    public static String getAiCustomUrl(Context context) {
        String url = getPrefs(context).getString(KEY_AI_CUSTOM_URL, DEFAULT_OPENAI_URL);
        return (url == null || url.trim().isEmpty()) ? DEFAULT_OPENAI_URL : url.trim();
    }

    public static void setAiCustomUrl(Context context, String url) {
        String cleaned = (url == null || url.trim().isEmpty()) ? DEFAULT_OPENAI_URL : url.trim();
        getPrefs(context).edit().putString(KEY_AI_CUSTOM_URL, cleaned).apply();
    }

    public static String getCachedAiCollection(Context context, String key) {
        SharedPreferences cache = context.getApplicationContext()
                .getSharedPreferences(AI_CACHE_PREFS, Context.MODE_PRIVATE);
        return cache.getString(key, null);
    }

    public static void saveCachedAiCollection(Context context, String key, String json) {
        SharedPreferences cache = context.getApplicationContext()
                .getSharedPreferences(AI_CACHE_PREFS, Context.MODE_PRIVATE);
        cache.edit().putString(key, json).apply();
    }

    public static void clearAiCache(Context context) {
        SharedPreferences cache = context.getApplicationContext()
                .getSharedPreferences(AI_CACHE_PREFS, Context.MODE_PRIVATE);
        cache.edit().clear().apply();
    }

    public static long getFreeAiCooldownUntilMs(Context context) {
        return getPrefs(context).getLong(KEY_FREE_AI_COOLDOWN_UNTIL, 0L);
    }

    public static void setFreeAiCooldownUntilMs(Context context, long untilMs) {
        getPrefs(context).edit().putLong(KEY_FREE_AI_COOLDOWN_UNTIL, untilMs).apply();
    }
}
