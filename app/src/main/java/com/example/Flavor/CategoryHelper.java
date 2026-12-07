package com.example.Flavor;

import android.content.Context;

import java.util.Locale;

/**
 * Normalizes legacy Russian/English category names to canonical IDs and resolves localized titles.
 */
public final class CategoryHelper {

    public static final String CAT_ALL = "all";
    public static final String CAT_BREAKFAST = "breakfast";
    public static final String CAT_LUNCH = "lunch";
    public static final String CAT_DINNER = "dinner";
    public static final String CAT_SNACK = "snack";
    public static final String CAT_DESSERT = "dessert";
    public static final String CAT_DRINKS = "drinks";
    public static final String CAT_OTHER = "other";

    private static final String[] FILTER_IDS = {
            CAT_ALL, CAT_BREAKFAST, CAT_LUNCH, CAT_DINNER, CAT_SNACK, CAT_DESSERT, CAT_DRINKS, CAT_OTHER
    };

    private static final String[] SELECTABLE_IDS = {
            CAT_BREAKFAST, CAT_LUNCH, CAT_DINNER, CAT_SNACK, CAT_DESSERT, CAT_DRINKS, CAT_OTHER
    };

    private CategoryHelper() {}

    public static String[] getFilterCategoryIds() {
        return FILTER_IDS.clone();
    }

    public static String[] getSelectableCategoryIds() {
        return SELECTABLE_IDS.clone();
    }

    public static String normalize(String raw) {
        if (raw == null) return CAT_OTHER;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) return CAT_OTHER;

        switch (value) {
            case "all":
            case "все":
                return CAT_ALL;
            case "breakfast":
            case "завтрак":
                return CAT_BREAKFAST;
            case "lunch":
            case "обед":
                return CAT_LUNCH;
            case "dinner":
            case "supper":
            case "ужин":
                return CAT_DINNER;
            case "snack":
            case "snacks":
            case "перекус":
                return CAT_SNACK;
            case "dessert":
            case "desserts":
            case "десерт":
            case "десерты":
                return CAT_DESSERT;
            case "drink":
            case "drinks":
            case "beverage":
            case "beverages":
            case "напиток":
            case "напитки":
                return CAT_DRINKS;
            case "other":
            case "другое":
            default:
                return CAT_OTHER;
        }
    }

    public static String getDisplayName(Context context, String raw) {
        String normalized = normalize(raw);
        switch (normalized) {
            case CAT_ALL:
                return context.getString(R.string.cat_all);
            case CAT_BREAKFAST:
                return context.getString(R.string.cat_breakfast);
            case CAT_LUNCH:
                return context.getString(R.string.cat_lunch);
            case CAT_DINNER:
                return context.getString(R.string.cat_dinner);
            case CAT_SNACK:
                return context.getString(R.string.cat_snack);
            case CAT_DESSERT:
                return context.getString(R.string.cat_dessert);
            case CAT_DRINKS:
                return context.getString(R.string.cat_drinks);
            case CAT_OTHER:
            default:
                return context.getString(R.string.cat_other);
        }
    }

    public static String normalizeDifficulty(String raw) {
        if (raw == null) return "";
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.equals("easy") || value.equals("легко") || value.equals("просто")) {
            return "easy";
        }
        if (value.equals("medium") || value.equals("средне")) {
            return "medium";
        }
        if (value.equals("hard") || value.equals("сложно")) {
            return "hard";
        }
        return "";
    }

    public static String getDifficultyDisplayName(Context context, String raw) {
        String norm = normalizeDifficulty(raw);
        switch (norm) {
            case "easy":
                return context.getString(R.string.difficulty_easy);
            case "medium":
                return context.getString(R.string.difficulty_medium);
            case "hard":
                return context.getString(R.string.difficulty_hard);
            default:
                return "";
        }
    }
}
