package com.example.myapplication.data.remote.mariadb;

/**
 * Gestor de sincronización simplificado para modo Offline-First.
 * <p>
 * Ya no hay sincronización con MariaDB remoto. Los datos se gestionan
 * exclusivamente mediante Room local y Firebase Realtime Database con
 * persistence activada para modo offline.
 * </p>
 */
public final class MariaDbSyncManager {

    private MariaDbSyncManager() {}

    // Instancia singleton - siempre lista pero sin operación remota
    public static MariaDbSyncManager getInstance() {
        return new MariaDbSyncManager();
    }

    public LiveData<SyncResult> getSyncResult() {
        // Retornar un resultado idle permanente en modo offline-first
        return new MutableLiveData<>(SyncResult.idle());
    }

    public void syncFromMariaDb(ProductDao productDao, MovementDao movementDao) {
        Log.i("MariaDbSync", "Modo Offline-First: Sincronización MariaDB omitida - usando Room local y Firebase");
        // No realizar sincronización remota - los datos son locales
    }

    // Clases internas simplificadas

    public static class SyncResult {
        public final Status status;
        public final int productsImported;
        public final int movementsImported;
        public final String errorMessage;

        private SyncResult(Status status, int products, int movements, String error) {
            this.status = status;
            this.productsImported = products;
            this.movementsImported = movements;
            this.errorMessage = error;
        }

        public static SyncResult idle() { return new SyncResult(Status.IDLE, 0, 0, null); }
        public static SyncResult connecting() { return new SyncResult(Status.CONNECTING, 0, 0, null); }
        public static SyncResult loading() { return new SyncResult(Status.LOADING, 0, 0, null); }
        public static SyncResult importing(int products, int movements) {
            return new SyncResult(Status.IMPORTING, products, movements, null);
        }
        public static SyncResult success(int products, int movements) {
            return new SyncResult(Status.SUCCESS, products, movements, null);
        }
        public static SyncResult noData() { return new SyncResult(Status.NO_DATA, 0, 0, null); }
        public static SyncResult error(String msg) { return new SyncResult(Status.ERROR, 0, 0, msg); }

        public enum Status { IDLE, CONNECTING, LOADING, IMPORTING, SUCCESS, NO_DATA, ERROR }
    }
}