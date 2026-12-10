package com.example.myapplication;

import android.app.Application;
import android.content.SharedPreferences;

import com.example.myapplication.config.AppThemeManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.SessionManager;

import java.util.concurrent.Executors;

/**
 * Clase Application personalizada de la app.
 *
 * Se inicializa UNA SOLA VEZ al arrancar el proceso de la aplicación,
 * antes de que se cree cualquier Activity o Service.
 *
 * Responsabilidad principal:
 * - Pre-calentar el Singleton del InventoryRepository con el ApplicationContext
 *   para que la primera llamada desde cualquier ViewModel sea instantánea.
 *
 * IMPORTANTE: Debe registrarse en AndroidManifest.xml con:
 *   android:name=".InventoryApplication"
 */
public class InventoryApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();

        AppThemeManager.apply(this);

        // Pre-inicializar el repositorio con el contexto de aplicación.
        // Esto garantiza que AppDatabase y RetrofitClient estén listos
        // antes de que cualquier ViewModel los solicite.
        SessionManager session = SessionManager.getInstance(this);
        InventoryRepository.getInstance(this, session.getUserId(), session.getFirebaseUid());
    }
}
