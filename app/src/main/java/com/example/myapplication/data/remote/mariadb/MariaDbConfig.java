package com.example.myapplication.data.remote.mariadb;

import com.example.myapplication.BuildConfig;

/**
 * Configuración de conexión a la base de datos MariaDB remota.
 *
 * Centraliza todos los parámetros de conexión en un único lugar
 * usando BuildConfig (definido en app/build.gradle desde local.properties).
 */
public final class MariaDbConfig {

    // ─── Datos de Conexión ────────────────────────────────────────────────────────
    public static final String HOST     = BuildConfig.MARIADB_HOST;
    public static final int    PORT     = BuildConfig.MARIADB_PORT;
    public static final String DATABASE = BuildConfig.MARIADB_DATABASE;
    public static final String USERNAME = BuildConfig.MARIADB_USERNAME;
    public static final String PASSWORD = BuildConfig.MARIADB_PASSWORD;

    // ─── Timeouts (en milisegundos) ───────────────────────────────────────────────
    /** Tiempo máximo para establecer la conexión TCP. */
    public static final int CONNECT_TIMEOUT_MS = 5000;

    /** Tiempo máximo de espera para leer datos del servidor. */
    public static final int SOCKET_TIMEOUT_MS  = 10000;

    // ─── URL JDBC ────────────────────────────────────────────────────────────────
    /**
     * Construye la URL de conexión JDBC con parámetros de timeout.
     */
    public static String buildJdbcUrl() {
        return "jdbc:mariadb://" + HOST + ":" + PORT + "/" + DATABASE
                + "?connectTimeout=" + CONNECT_TIMEOUT_MS
                + "&socketTimeout=" + SOCKET_TIMEOUT_MS
                + "&useSSL=false"
                + "&allowPublicKeyRetrieval=true";
    }

    // Constructor privado — clase de utilidad, no instanciable
    private MariaDbConfig() {}
}
