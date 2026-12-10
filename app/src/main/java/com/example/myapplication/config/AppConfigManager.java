package com.example.myapplication.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.URI;
import java.net.URISyntaxException;

public final class AppConfigManager {

    public static final String DEFAULT_BACKEND_BASE_URL = "https://ferrestcok-backend.onrender.com/";

    private static final String PREFERENCES_NAME = "app_config";
    private static final String KEY_BACKEND_BASE_URL = "backendBaseUrl";
    private static final String LEGACY_KHIPU_API_KEY = "khipuApiKey";

    private final SharedPreferences preferences;

    public AppConfigManager(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        preferences.edit().remove(LEGACY_KHIPU_API_KEY).apply();
    }

    public boolean isUsingServerBackend() {
        return !getBackendBaseUrl().isEmpty();
    }

    public String getBackendBaseUrl() {
        String configured = preferences.getString(KEY_BACKEND_BASE_URL, DEFAULT_BACKEND_BASE_URL);
        String normalized = normalizeBackendBaseUrl(configured);
        return normalized == null ? "" : normalized;
    }

    public boolean setBackendBaseUrl(String value) {
        if (value == null || value.trim().isEmpty()) {
            preferences.edit().remove(KEY_BACKEND_BASE_URL).apply();
            return true;
        }
        String normalized = normalizeBackendBaseUrl(value);
        if (normalized == null) return false;
        preferences.edit().putString(KEY_BACKEND_BASE_URL, normalized).apply();
        return true;
    }

    public static String normalizeBackendBaseUrl(String value) {
        if (value == null || value.trim().isEmpty()) return null;

        try {
            URI uri = new URI(value.trim());
            String host = uri.getHost();
            if (host == null || isLocalHost(host) || uri.getUserInfo() != null
                    || !"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return null;
            }
            String normalized = uri.toASCIIString();
            return normalized.endsWith("/") ? normalized : normalized + "/";
        } catch (URISyntaxException error) {
            return null;
        }
    }

    private static boolean isLocalHost(String host) {
        String normalized = host.toLowerCase(java.util.Locale.ROOT)
                .replace("[", "")
                .replace("]", "");
        if ("localhost".equals(normalized) || normalized.endsWith(".localhost")
                || "0.0.0.0".equals(normalized) || "::1".equals(normalized)
                || normalized.startsWith("127.") || normalized.startsWith("10.")
                || normalized.startsWith("192.168.") || normalized.startsWith("169.254.")) {
            return true;
        }
        return normalized.matches("172\\.(1[6-9]|2[0-9]|3[01])\\.[0-9]{1,3}\\.[0-9]{1,3}");
    }
}
