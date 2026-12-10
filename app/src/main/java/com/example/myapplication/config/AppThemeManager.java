package com.example.myapplication.config;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

public final class AppThemeManager {

    public static final int THEME_SYSTEM = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_DARK = 2;

    private static final String PREFERENCES_NAME = "app_preferences";
    private static final String KEY_THEME = "theme";

    private AppThemeManager() {
    }

    public static int getTheme(Context context) {
        int theme = preferences(context).getInt(KEY_THEME, THEME_SYSTEM);
        return isValidTheme(theme) ? theme : THEME_SYSTEM;
    }

    public static void apply(Context context) {
        AppCompatDelegate.setDefaultNightMode(toNightMode(getTheme(context)));
    }

    public static void setTheme(Context context, int theme) {
        if (!isValidTheme(theme)) {
            throw new IllegalArgumentException("Tema no válido: " + theme);
        }
        preferences(context).edit().putInt(KEY_THEME, theme).apply();
        AppCompatDelegate.setDefaultNightMode(toNightMode(theme));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    private static int toNightMode(int theme) {
        switch (theme) {
            case THEME_LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case THEME_DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            case THEME_SYSTEM:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            default:
                throw new IllegalArgumentException("Tema no válido: " + theme);
        }
    }

    private static boolean isValidTheme(int theme) {
        return theme == THEME_SYSTEM || theme == THEME_LIGHT || theme == THEME_DARK;
    }
}
