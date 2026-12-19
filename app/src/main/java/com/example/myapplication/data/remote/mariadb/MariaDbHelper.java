package com.example.myapplication.data.remote.mariadb;

/**
 * Helper simplificado para modo Offline-First.
 * <p>
 * Ya no hay conexiones JDBC a MariaDB remoto. Todos los métodos son
 * no-operativos (no-op) y la persistencia se gestiona exclusivamente
 * mediante Room local y Firebase Realtime Database.
 * </p>
 */
public final class MariaDbHelper {

    private static final String TAG = "MariaDbHelper-NoOp";

    // Constructor privado para evitar instanciación
    private MariaDbHelper() {}

    /**
     * No-op: en modo offline-first no se abren conexiones JDBC.
     */
    public static void openConnection() {
        Log.i(TAG, "Modo Offline-First: Conexión JDBC omitida (usando Room + Firebase local)");
    }

    /**
     * No-op: en modo offline-first no se descubre esquema de BD remoto.
     */
    public static void discoverAndLoad(Object conn) {
        Log.i(TAG, "Modo Offline-First: Descubrimiento de esquema omitido");
    }

    /**
     * No-op: en modo offline-first no se cierran conexiones JDBC.
     */
    public static void closeQuietly(Object conn) {
        Log.i(TAG, "Modo Offline-First: Cierre de conexión omitido");
    }

    // Métodos de dete de esquema (versiones simplificadas)
    public static Set<String> getColumnNames(Object conn, String tableName) {
        return java.util.Collections.emptySet();
    }

    public static boolean looksLikeProducts(Set<String> columns) {
        return false;
    }

    public static boolean looksLikeMovements(Set<String> columns) {
        return false;
    }

    public static boolean hasAny(Set<String> columns, String... terms) {
        return false;
    }

    // Métodos de carga (versiones simplificadas)
    public static List<ProductEntity> loadProducts(Object conn, String tableName, Set<String> cols) {
        return java.util.Collections.emptyList();
    }

    public static List<MovementEntity> loadMovements(Object conn, String tableName, Set<String> cols) {
        return java.util.Collections.emptyList();
    }
}