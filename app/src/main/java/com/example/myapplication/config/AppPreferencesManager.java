package com.example.myapplication.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class AppPreferencesManager {

    public static final String SHORTCUT_PRODUCTS = "products";
    public static final String SHORTCUT_DOCUMENTS = "documents";
    public static final String SHORTCUT_REPORTS = "reports";
    public static final String SHORTCUT_WASTE = "waste";
    public static final String SHORTCUT_INCOMING = "incoming";
    public static final String SHORTCUT_OUTGOING = "outgoing";
    public static final String SHORTCUT_SETTINGS = "settings";
    public static final String SHORTCUT_HELP = "help";
    public static final String SHORTCUT_PRICE_LOOKUP = "price_lookup";

    private static final String PREFERENCES_NAME = "app_preferences";
    private static final String KEY_BRANCH_NAME = "branchName";
    private static final String KEY_VISIBLE_SHORTCUTS = "visibleShortcuts";
    private static final String DEFAULT_BRANCH_NAME = "Sucursal Principal";
    private static final Set<String> DEFAULT_SHORTCUTS = new HashSet<>(Arrays.asList(
            SHORTCUT_PRODUCTS,
            SHORTCUT_DOCUMENTS,
            SHORTCUT_REPORTS,
            SHORTCUT_WASTE,
            SHORTCUT_INCOMING,
            SHORTCUT_OUTGOING,
            SHORTCUT_SETTINGS,
            SHORTCUT_HELP,
            SHORTCUT_PRICE_LOOKUP
    ));

    private AppPreferencesManager() {
    }

    public static String getBranchName(Context context) {
        return preferences(context).getString(KEY_BRANCH_NAME, DEFAULT_BRANCH_NAME);
    }

    public static void setBranchName(Context context, String branchName) {
        preferences(context).edit().putString(KEY_BRANCH_NAME, branchName.trim()).apply();
    }

    public static Set<String> getVisibleShortcuts(Context context) {
        Set<String> stored = preferences(context).getStringSet(KEY_VISIBLE_SHORTCUTS, null);
        return new HashSet<>(stored == null ? DEFAULT_SHORTCUTS : stored);
    }

    public static void setVisibleShortcuts(Context context, Set<String> shortcuts) {
        preferences(context).edit()
                .putStringSet(KEY_VISIBLE_SHORTCUTS, new HashSet<>(shortcuts))
                .apply();
    }

    public static void reset(Context context) {
        preferences(context).edit()
                .remove(KEY_BRANCH_NAME)
                .remove(KEY_VISIBLE_SHORTCUTS)
                .apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }
}
