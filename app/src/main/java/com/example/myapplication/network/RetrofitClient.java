package com.example.myapplication.network;

import android.content.Context;
import android.util.Log;

import androidx.room.Room;

import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.data.local.AppDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cliente retirado: ya no hay conexión HTTP al backend de Render.
 * La aplicación es 100% Offline-First usando Room para persistencia local.
 * Mantemos la clase con mínimo cambio para no romper imports, pero sin URL de backend.
 */
public final class RetrofitClient {

    private RetrofitClient() { /*Singleton unused*/ }

    /**
     * Ya no existe BASE_URL de backend. La aplicación gestiona pagos Khipu
     * mediante deep links y guarda el estado en Room + Firebase persistence.
     */
    public static void verifyKhipuConfiguration(Context context) {
        // Verificar que la Khipu API Key esté configurada
        AppConfigManager config = new AppConfigManager(context);
        String apiKey = config.getKhipuApiKey();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            Log.w(TAG, "KHIPU_API_KEY no configurada - la app funcionará en modo demo limitado");
        } else {
            Log.i(TAG, "KHIPU_API_KEY configurada correctamente");
        }
    }

    private static final String TAG = "RetrofitClient";
}