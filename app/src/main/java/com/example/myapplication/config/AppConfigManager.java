package com.example.myapplication.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.URI;
import java.net.URISyntaxException;

public final class AppConfigManager {

    public static final String DEFAULT_KHIPU_API_KEY = "";

    private static final String PREFERENCES_NAME = "app_config";
    private static final String KEY_KHIPU_API_KEY = "khipuApiKey";

    private final SharedPreferences preferences;

    public AppConfigManager(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        // Removemos cualquier clave legacy al inicializar
        preferences.edit().remove(KEY_KHIPU_API_KEY).apply();
    }

    /**
     * Devuelve la Khipu API Key configurada, o la vacía si no hay.
     * Se lee desde variables de entorno o propiedades de Gradle al build time.
     */
    public String getKhipuApiKey() {
        String configured = preferences.getString(KEY_KHIPU_API_KEY, "");
        // Priorizar variable de entorno/gradle property sobre la guardada en prefs
        String envKey = System.getenv().get("KHIPU_API_KEY");
        if (envKey != null && !envKey.trim().isEmpty()) {
            return envKey.trim();
        }
        String gradleKey = System.getProperty("khipuApiKey");
        if (gradleKey != null && !gradleKey.trim().isEmpty()) {
            return gradleKey.trim();
        }
        return configured.isEmpty() ? "" : configured;
    }

    public boolean setKhipuApiKey(String value) {
        if (value == null || value.trim().isEmpty()) {
            preferences.edit().remove(KEY_KHIPU_API_KEY).apply();
            return true;
        }
        preferences.edit().putString(KEY_KHIPU_API_KEY, value.trim()).apply();
        return true;
    }
}