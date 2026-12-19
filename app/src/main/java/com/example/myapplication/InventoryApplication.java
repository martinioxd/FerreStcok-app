package com.example.myapplication;

import android.app.Application;

import com.example.myapplication.config.AppThemeManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.SessionManager;

import com.google.firebase.database.FirebaseDatabase;

/**
 * Clase Application personalizada de la app.
 *
 * Se inicializa UNA SOLA VEZ al arrancar el proceso de la aplicación,
 * antes de que se cree cualquier Activity o Service.
 *
 * Responsabilidad principal:
 * - Pre-calentar el Singleton del InventoryRepository con el ApplicationContext
 *   para que la primera llamada desde cualquier ViewModel sea instantánea.
 * - Asegurar que Firebase Realtime Database tenga persistence activada para modo offline.
 *
 * IMPORTANTE: Debe registrarse en AndroidManifest.xml con:
 *   android:name=".InventoryApplication"
 * */
public class InventoryApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();

        AppThemeManager.apply(this);

        // Asegurar que Firebase Realtime Database tenga persistence activada
        // para soportar modo offline cuando no hay conexión a internet.
        FirebaseDatabase.getInstance().setPersistenceEnabled(true);

        // Pre-inicializar el repositorio con el contexto de aplicación.
        // Esto garantiza que AppDatabase y InventoryRepository estén listos
        // antes de que cualquier ViewModel los solicite.
        SessionManager session = SessionManager.getInstance(this);
        InventoryRepository.getInstance(this, session.getUserId(), session.getFirebaseUid());
    }
}